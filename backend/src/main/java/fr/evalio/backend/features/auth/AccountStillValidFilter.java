package fr.evalio.backend.features.auth;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

import fr.evalio.backend.features.user.AppUser;
import fr.evalio.backend.features.user.AppUserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Vérifie, à chaque requête authentifiée, que le compte rangé en session existe toujours et est toujours lié au même
 * étudiant. Sinon (compte supprimé par la purge annuelle, lien retiré par un admin…) : session invalidée et 401
 * {@code UNAUTHENTICATED}, le front renvoie vers le login qui recréera un principal à jour.
 *
 * <p>
 * Sans ce contrôle, une session ouverte avant la purge garderait un {@code studentId} qui ne correspond plus à rien
 * (ou, après une re-synchronisation, à une fiche recréée avec un autre identifiant).
 *
 * <p>
 * Placé après le chargement du contexte de sécurité et avant l'autorisation ; une lecture par clé primaire par
 * requête. Pas un {@code @Component} : il est construit par {@code SecurityConfig} (sinon les tranches
 * {@code @WebMvcTest} l'enregistreraient sans dépôt JPA).
 */
public class AccountStillValidFilter extends OncePerRequestFilter {

	private static final Logger log = LoggerFactory.getLogger(AccountStillValidFilter.class);

	private final AppUserRepository users;

	private final AuthenticationEntryPoint entryPoint;

	private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

	public AccountStillValidFilter(AppUserRepository users, AuthenticationEntryPoint entryPoint) {
		this.users = users;
		this.entryPoint = entryPoint;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication authentication = contextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.getPrincipal() instanceof EvalioPrincipal principal
				&& !stillValid(principal)) {
			log.info("Session fermée : compte supprimé ou lien étudiant modifié depuis le login casUidHash={}",
					principal.casUidHash());
			contextHolder.clearContext();
			HttpSession session = request.getSession(false);
			if (session != null) {
				session.invalidate();
			}
			entryPoint.commence(request, response,
					new InsufficientAuthenticationException("Compte supprimé ou modifié depuis la connexion"));
			return;
		}
		chain.doFilter(request, response);
	}

	private boolean stillValid(EvalioPrincipal principal) {
		Optional<AppUser> user = users.findById(principal.userId());
		return user.isPresent() && Objects.equals(user.get().getStudentId(), principal.studentId());
	}

}
