package fr.evalio.backend.common.web;

import java.time.Duration;

import org.jspecify.annotations.Nullable;

/**
 * Règles de limitation de débit : un chemin (préfixe), une capacité de seau et la période sur laquelle elle se
 * reconstitue. Les valeurs sont les valeurs par défaut, surchargeables par {@code evalio.rate-limit.limits.<règle>}
 * ({@link RateLimitProperties}).
 *
 * <p>
 * Un chemin est limité par la règle <strong>la plus précise</strong> qui le couvre ({@link #forPath}) : l'export est
 * compté par {@link #EXPORT} et non par {@link #DEFAULT}, qui ne voit que les routes sans règle propre.
 */
public enum RateLimitRule {

	/** Départ de la connexion ENT : par IP, jamais par utilisateur (l'appelant n'est pas encore connecté). */
	CAS_LOGIN("/api/auth/cas/login", 20, Duration.ofMinutes(1), true),

	SEARCH("/api/me/search", 60, Duration.ofMinutes(1), false),

	/** Export RGPD : lourd (toutes les données du compte), peu utile plus d'une fois. */
	EXPORT("/api/me/export", 3, Duration.ofHours(1), false),

	/** Tout le reste de l'API. */
	DEFAULT("/api/", 300, Duration.ofMinutes(1), false);

	private final String path;

	private final long capacity;

	private final Duration period;

	private final boolean perIp;

	RateLimitRule(String path, long capacity, Duration period, boolean perIp) {
		this.path = path;
		this.capacity = capacity;
		this.period = period;
		this.perIp = perIp;
	}

	/** Préfixe de chemin couvert par la règle. */
	public String path() {
		return path;
	}

	/** Nombre de requêtes autorisées par {@link #period()} (capacité du seau, reconstituée au fil de l'eau). */
	public long capacity() {
		return capacity;
	}

	public Duration period() {
		return period;
	}

	/** Vrai si la clé est toujours l'adresse IP, même pour un utilisateur connecté. */
	public boolean perIp() {
		return perIp;
	}

	/**
	 * La règle la plus précise qui correspond au chemin (le préfixe le plus long, sur une frontière de segment :
	 * {@code /api/me/searchx} n'est pas couvert par {@code /api/me/search}), ou {@code null} hors {@code /api}.
	 */
	public static @Nullable RateLimitRule forPath(@Nullable String path) {
		if (path == null) {
			return null;
		}
		RateLimitRule best = null;
		for (RateLimitRule rule : values()) {
			if (rule.covers(path) && (best == null || rule.path.length() > best.path.length())) {
				best = rule;
			}
		}
		return best;
	}

	private boolean covers(String requestPath) {
		String base = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
		return requestPath.equals(base) || requestPath.startsWith(base + "/");
	}

}
