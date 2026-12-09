package fr.evalio.backend.features.auth.dev;

import java.util.List;

import fr.evalio.backend.config.SecurityConfig;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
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
 * par le CAS.
 *
 * <p>
 * N'existe qu'en profil {@code dev} (et jamais si {@code prod} est aussi actif) : en production, il permettrait à
 * n'importe qui de se connecter sous l'identité de n'importe quel étudiant et de lire ses notes.
 */
@RestController
@Profile(SecurityConfig.DEV_LOGIN_PROFILES)
public class DevLoginController {

	static final String ROLE_STUDENT = "ROLE_STUDENT";

	private static final Logger log = LoggerFactory.getLogger(DevLoginController.class);

	private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
	private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();
	private final SecurityContextHolderStrategy securityContextHolderStrategy = SecurityContextHolder
		.getContextHolderStrategy();

	public DevLoginController(SessionAuthenticationStrategy sessionAuthenticationStrategy) {
		this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
	}

	@PostConstruct
	void warn() {
		log.warn("Faux login de développement actif sur GET /api/dev/login : ne jamais activer le profil dev en production.");
	}

	@GetMapping("/api/dev/login")
	public DevLoginResponse login(
			@RequestParam("as") @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9._-]+") String casUid,
			HttpServletRequest request,
			HttpServletResponse response) {
		List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(ROLE_STUDENT));
		Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(casUid, null, authorities);

		// Même traitement qu'une authentification par filtre : limite de sessions et nouvel identifiant de session.
		sessionAuthenticationStrategy.onAuthentication(authentication, request, response);

		SecurityContext context = securityContextHolderStrategy.createEmptyContext();
		context.setAuthentication(authentication);
		securityContextHolderStrategy.setContext(context);
		// Depuis Spring Security 6, le contexte n'est plus sauvé implicitement en session.
		securityContextRepository.saveContext(context, request, response);

		log.info("Faux login de développement pour casUid={}", casUid);
		return new DevLoginResponse(casUid, List.of(ROLE_STUDENT));
	}

	public record DevLoginResponse(String casUid, List<String> roles) {
	}

}
