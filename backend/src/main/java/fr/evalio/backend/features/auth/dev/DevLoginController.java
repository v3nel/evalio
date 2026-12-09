package fr.evalio.backend.features.auth.dev;

import java.util.List;
import java.util.UUID;

import fr.evalio.backend.config.SecurityConfig;
import fr.evalio.backend.features.auth.AccountProvisioner;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Faux login de développement : {@code GET /api/dev/login?as=<casUid>} ouvre une session authentifiée sans passer
 * par le CAS, avec <strong>la même logique</strong> que le vrai login ({@link AccountProvisioner} : compte, lien
 * étudiant, rôles) et le même {@link EvalioPrincipal}.
 *
 * <p>
 * Attributs CAS simulés :
 * <ul>
 * <li>{@code nip} : paramètre {@code nip} s'il est fourni, sinon {@code as} lui-même s'il n'est fait que de chiffres
 * (un NIP). Ex. {@code ?as=22408751} se connecte comme Camille Martin des données factices
 * ({@code mock/grades-source.json}, après une synchronisation) ;</li>
 * <li>{@code email} : paramètre {@code email}, utilisé seulement sans NIP (même règle que {@code StudentLinker}).</li>
 * </ul>
 * {@code ?as=dev-admin} donne {@code ROLE_ADMIN} ({@code evalio.security.admin-cas-uids} du profil dev) ; un
 * {@code as} non numérique sans {@code nip} ni {@code email} donne un compte sans étudiant (403
 * {@code STUDENT_NOT_FOUND} sur {@code /api/me/**}).
 *
 * <p>
 * N'existe qu'en profil {@code dev} (et jamais si {@code prod} est aussi actif) : en production, il permettrait à
 * n'importe qui de se connecter sous l'identité de n'importe quel étudiant et de lire ses notes.
 */
@RestController
@Tag(name = "Développement", description = "Faux login, profil dev uniquement")
@Profile(SecurityConfig.DEV_LOGIN_PROFILES)
public class DevLoginController {

	private static final Logger log = LoggerFactory.getLogger(DevLoginController.class);

	private final AccountProvisioner provisioner;

	private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
	private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();
	private final SecurityContextHolderStrategy securityContextHolderStrategy = SecurityContextHolder
		.getContextHolderStrategy();

	public DevLoginController(AccountProvisioner provisioner,
			SessionAuthenticationStrategy sessionAuthenticationStrategy) {
		this.provisioner = provisioner;
		this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
	}

	@PostConstruct
	void warn() {
		log.warn("Faux login de développement actif sur GET /api/dev/login : ne jamais activer le profil dev en production.");
	}

	@GetMapping("/api/dev/login")
	@Operation(operationId = "devLogin", summary = "Faux login de développement",
			description = "Ouvre une session sans CAS (`as=dev-admin` : administrateur ; `as=<NIP>` : étudiant factice). Profil dev uniquement, jamais exporté dans `docs/openapi.json`.")
	@SecurityRequirements
	public DevLoginResponse login(
			@RequestParam("as") @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9._-]+") String casUid,
			@RequestParam(name = "nip", required = false) @Size(max = 32) @Pattern(regexp = "[A-Za-z0-9]+")
			String nip,
			@RequestParam(name = "email", required = false) @Size(max = 254) @Email String email,
			HttpServletRequest request,
			HttpServletResponse response) {
		String simulatedNip = (nip != null) ? nip : (casUid.chars().allMatch(Character::isDigit) ? casUid : null);
		EvalioPrincipal principal = provisioner.login(casUid, simulatedNip, email);
		Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null,
				principal.getAuthorities());

		// Même traitement qu'une authentification par filtre : limite de sessions et nouvel identifiant de session.
		sessionAuthenticationStrategy.onAuthentication(authentication, request, response);

		SecurityContext context = securityContextHolderStrategy.createEmptyContext();
		context.setAuthentication(authentication);
		securityContextHolderStrategy.setContext(context);
		// Depuis Spring Security 6, le contexte n'est plus sauvé implicitement en session.
		securityContextRepository.saveContext(context, request, response);

		log.info("Faux login de développement casUidHash={}", principal.casUidHash());
		List<String> roles = principal.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
		return new DevLoginResponse(casUid, principal.userId(), principal.studentId(), roles);
	}

	/** Réponse de dev uniquement : {@code casUid} est la valeur fournie par l'appelant. */
	public record DevLoginResponse(String casUid, UUID userId, UUID studentId, List<String> roles) {
	}

}
