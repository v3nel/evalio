package fr.evalio.backend.common.web;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import fr.evalio.backend.common.error.ErrorCode;
import fr.evalio.backend.common.error.ProblemDetails;
import fr.evalio.backend.common.logging.LogHashes;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Limitation de débit par seau à jetons (Bucket4j) : un seau par couple (règle, clé), une requête consomme un jeton,
 * seau vide : 429 {@code RATE_LIMITED} avec {@code Retry-After}.
 *
 * <p>
 * <strong>Pas de {@code @Component}</strong> : sinon Spring Boot l'enregistrerait aussi comme filtre du conteneur,
 * hors Spring Security. Il est ajouté par {@code SecurityConfig} dans la chaîne de l'API, <em>après</em>
 * l'{@code AuthorizationFilter} : à ce stade le {@code SecurityContext} est rempli, donc on connaît l'utilisateur
 * (clé = {@code userId}, qui ne change pas d'un appareil ou d'un réseau à l'autre). Avant, tout le monde serait « anonyme » et
 * on ne pourrait limiter que par IP, ce qui pénalise toute une salle derrière la même passerelle NAT. Contrepartie : les
 * requêtes refusées par l'{@code AuthorizationFilter} (401, 403) ne sont pas comptées.
 *
 * <p>
 * Clé : {@code userId} du {@link EvalioPrincipal} si connecté, sinon {@link HttpServletRequest#getRemoteAddr()} (la
 * vraie IP du client seulement si le proxy est de confiance, voir {@code server.forward-headers-strategy} et
 * {@code docs/securite/revue-securite.md}). Les règles dont {@link RateLimitRule#perIp()} est vrai utilisent toujours
 * l'IP.
 *
 * <p>
 * Les seaux vivent en mémoire de l'instance, expirés après {@value #IDLE_HOURS} h sans usage (Caffeine) : une
 * deuxième instance de l'API aurait ses propres compteurs.
 *
 * <p>
 * Le temps vient de l'{@link Clock} injectée, pour des tests déterministes. Aucune IP ni aucun identifiant n'est
 * journalisé en clair : seulement une empreinte courte et salée ({@link LogHashes}).
 */
public class RateLimitFilter extends OncePerRequestFilter {

	/** Nom du compteur Micrometer des requêtes refusées (tag {@code rule}). */
	public static final String REJECTED_METRIC = "evalio.ratelimit.rejected";

	static final long IDLE_HOURS = 2;

	private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

	/** Un seau par (règle, clé), expiré après {@value #IDLE_HOURS} h sans usage et borné en nombre. */
	private final Cache<String, Bucket> buckets;

	private final RateLimitProperties properties;

	private final TimeMeter timeMeter;

	private final MeterRegistry meterRegistry;

	private final JsonMapper jsonMapper;

	/**
	 * Sel tiré au démarrage et propre à l'instance : l'empreinte écrite dans les logs ne se retrouve pas en hachant les
	 * 2^32 adresses IPv4 possibles (un SHA-256 tronqué sans sel serait réversible), mais permet de repérer une même
	 * clé répétée dans les logs tant que l'application tourne.
	 */
	private final String logSalt = UUID.randomUUID().toString();

	public RateLimitFilter(RateLimitProperties properties, Clock clock, MeterRegistry meterRegistry,
			JsonMapper jsonMapper) {
		this.properties = properties;
		this.timeMeter = new ClockTimeMeter(clock);
		this.meterRegistry = meterRegistry;
		this.jsonMapper = jsonMapper;
		this.buckets = Caffeine.newBuilder()
			.expireAfterAccess(Duration.ofHours(IDLE_HOURS))
			.maximumSize(properties.maxBuckets())
			.build();
		// Un compteur par règle dès le démarrage : la série existe (à 0) avant le premier abus.
		for (RateLimitRule rule : RateLimitRule.values()) {
			rejectedCounter(rule);
		}
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		RateLimitRule rule = properties.enabled() ? RateLimitRule.forPath(request.getRequestURI()) : null;
		if (rule == null) {
			chain.doFilter(request, response);
			return;
		}
		String key = keyOf(rule, request);
		Bucket bucket = buckets.get(rule + ":" + key, k -> newBucket(rule));
		ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
		if (probe.isConsumed()) {
			chain.doFilter(request, response);
			return;
		}
		reject(rule, key, probe, request, response);
	}

	private String keyOf(RateLimitRule rule, HttpServletRequest request) {
		if (!rule.perIp()) {
			Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
			if (authentication != null && authentication.isAuthenticated()
					&& authentication.getPrincipal() instanceof EvalioPrincipal principal) {
				return "user:" + principal.userId();
			}
		}
		return "ip:" + request.getRemoteAddr();
	}

	private Bucket newBucket(RateLimitRule rule) {
		long capacity = properties.capacityOf(rule);
		Bandwidth limit = Bandwidth.builder()
			.capacity(capacity)
			.refillGreedy(capacity, properties.periodOf(rule))
			.build();
		return Bucket.builder().addLimit(limit).withCustomTimePrecision(timeMeter).build();
	}

	private void reject(RateLimitRule rule, String key, ConsumptionProbe probe, HttpServletRequest request,
			HttpServletResponse response) throws IOException {
		long nanosToWait = probe.getNanosToWaitForRefill();
		long retryAfterSeconds = Math.max(1, (nanosToWait + TimeUnit.SECONDS.toNanos(1) - 1) / TimeUnit.SECONDS.toNanos(1));
		rejectedCounter(rule).increment();
		// Ni IP ni identifiant en clair dans les logs.
		log.info("Requête refusée par la limitation de débit : règle={} clé={} réessayer dans {} s", rule,
				LogHashes.shortSha256(logSalt + key), retryAfterSeconds);
		ProblemDetail problem = ProblemDetails.of(ErrorCode.RATE_LIMITED, null, ProblemDetails.instanceOf(request));
		response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
		ProblemDetails.write(response, problem, jsonMapper);
	}

	private Counter rejectedCounter(RateLimitRule rule) {
		return Counter.builder(REJECTED_METRIC)
			.description("Requêtes refusées (429) par la limitation de débit")
			.tag("rule", rule.name())
			.register(meterRegistry);
	}

	/** Source de temps de Bucket4j adossée à l'{@link Clock} de l'application. */
	private record ClockTimeMeter(Clock clock) implements TimeMeter {

		@Override
		public long currentTimeNanos() {
			Instant now = clock.instant();
			return TimeUnit.SECONDS.toNanos(now.getEpochSecond()) + now.getNano();
		}

		@Override
		public boolean isWallClockBased() {
			return true;
		}

	}

}
