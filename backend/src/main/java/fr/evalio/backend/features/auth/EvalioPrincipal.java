package fr.evalio.backend.features.auth;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import fr.evalio.backend.common.error.ApiException;
import fr.evalio.backend.common.error.ErrorCode;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * Qui est connecté. Aucun nom, e-mail, NIP ni {@code cas_uid} en clair : seulement des identifiants techniques.
 *
 * <p>
 * Rangé dans la session HTTP (d'où {@link Serializable}) : il reste léger et ne référence aucune entité JPA. Il est
 * construit une fois au login par {@link AccountProvisioner} et n'est jamais modifié ensuite : un lien
 * {@code student_id} créé ou retiré après le login n'est pris en compte qu'à la connexion suivante
 * ({@link AccountStillValidFilter} ferme la session si le compte a changé entre-temps).
 *
 * <p>
 * Dans un contrôleur : {@code @AuthenticationPrincipal EvalioPrincipal me}, puis {@link #requireStudentId()}. Le
 * {@code studentId} vient <strong>toujours</strong> d'ici, jamais de l'URL ni du corps de la requête.
 *
 * @param userId identifiant du compte Evalio ({@code app_user.id})
 * @param studentId étudiant ScoDoc lié ({@code app_user.student_id}), {@code null} si aucun étudiant n'est lié
 * @param casUidHash empreinte courte du {@code cas_uid} ({@link fr.evalio.backend.common.logging.LogHashes}), pour
 * corréler les logs uniquement
 * @param authorities {@code ROLE_STUDENT} si un étudiant est lié, {@code ROLE_ADMIN} si administrateur
 */
public record EvalioPrincipal(
		UUID userId,
		@Nullable UUID studentId,
		String casUidHash,
		Collection<? extends GrantedAuthority> authorities) implements UserDetails, Serializable {

	@Serial
	private static final long serialVersionUID = 1L;

	public static final String ROLE_STUDENT = "ROLE_STUDENT";

	public static final String ROLE_ADMIN = "ROLE_ADMIN";

	public EvalioPrincipal {
		Objects.requireNonNull(userId, "userId");
		Objects.requireNonNull(casUidHash, "casUidHash");
		// Copie immuable et sérialisable (pas de collection fournie par l'appelant dans la session).
		authorities = List.copyOf(authorities);
	}

	/**
	 * Construit le principal et ses rôles : {@code ROLE_STUDENT} si et seulement si un étudiant est lié,
	 * {@code ROLE_ADMIN} si {@code admin}.
	 */
	public static EvalioPrincipal of(UUID userId, @Nullable UUID studentId, String casUidHash, boolean admin) {
		List<GrantedAuthority> authorities = new ArrayList<>(2);
		if (studentId != null) {
			authorities.add(new SimpleGrantedAuthority(ROLE_STUDENT));
		}
		if (admin) {
			authorities.add(new SimpleGrantedAuthority(ROLE_ADMIN));
		}
		return new EvalioPrincipal(userId, studentId, casUidHash, authorities);
	}

	public boolean hasStudent() {
		return studentId != null;
	}

	public boolean isAdmin() {
		return authorities.stream().anyMatch(a -> ROLE_ADMIN.equals(a.getAuthority()));
	}

	/**
	 * L'étudiant lié à l'utilisateur connecté, à utiliser pour tout filtrage {@code /api/me/**}.
	 *
	 * @throws ApiException 403 {@code STUDENT_NOT_FOUND} si aucun étudiant n'est lié (normalement déjà refusé par la
	 * règle {@code hasRole("STUDENT")} de {@code /api/me/**})
	 */
	public UUID requireStudentId() {
		if (studentId == null) {
			throw new ApiException(ErrorCode.STUDENT_NOT_FOUND, HttpStatus.FORBIDDEN,
					ErrorCode.STUDENT_NOT_FOUND.defaultMessage(), null);
		}
		return studentId;
	}

	/** L'id technique du compte, jamais le {@code cas_uid} : c'est ce que renvoie {@code Authentication#getName()}. */
	@Override
	public String getUsername() {
		return userId.toString();
	}

	@Override
	public String getPassword() {
		return "";
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return authorities;
	}

	/**
	 * Égalité sur le seul compte : le {@code SessionRegistry} (limite d'une session par utilisateur) range les sessions
	 * par principal, et doit reconnaître le même utilisateur même si ses rôles ou son lien ont changé entre deux
	 * connexions.
	 */
	@Override
	public boolean equals(Object other) {
		return other instanceof EvalioPrincipal that && userId.equals(that.userId);
	}

	@Override
	public int hashCode() {
		return userId.hashCode();
	}

}
