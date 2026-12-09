package fr.evalio.backend.featureflags;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.configcat.User;
import fr.evalio.backend.common.logging.LogHashes;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;

class ConfigCatUsersTest {

	private static final String SALT = "test-salt";

	private static final String CAS_UID = "cmartin";

	private static final String EMAIL = "camille.martin@etu.umontpellier.fr";

	private final ConfigCatUsers users = new ConfigCatUsers(new FeatureFlagProperties(Map.of(), SALT));

	@AfterEach
	void clearSecurity() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void ignoresMissingAndAnonymousAuthentication() {
		assertThat(users.fromAuthentication(null)).isNull();
		assertThat(users.fromAuthentication(new UsernamePasswordAuthenticationToken("cmartin", "n/a"))).isNull();
		assertThat(users.fromAuthentication(new AnonymousAuthenticationToken(
				"key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))))).isNull();

		TestingAuthenticationToken blank = new TestingAuthenticationToken("  ", "n/a");
		blank.setAuthenticated(true);
		assertThat(users.fromAuthentication(blank)).isNull();
		assertThat(users.current()).isNull();
	}

	@Test
	void neverSendsEmail() {
		// Ancien comportement : un nom contenant « @ » partait aussi en attribut Email.
		User user = users.fromAuthentication(new UsernamePasswordAuthenticationToken(EMAIL, "n/a",
				List.of(new SimpleGrantedAuthority("ROLE_STUDENT"))));

		assertThat(user).isNotNull();
		assertThat(user.getAttribute("Email")).isNull();
		assertThat(user.getIdentifier()).doesNotContain("@").isNotEqualTo(EMAIL);
		assertThat(user.toString()).doesNotContain(EMAIL);
	}

	@Test
	void identifierIsStableAndDifferentFromCasUid() {
		UUID userId = UUID.randomUUID();
		// Deux connexions du même compte (principaux distincts, rôles différents) : même identifiant.
		User first = users.fromAuthentication(token(EvalioPrincipal.of(userId, null, LogHashes.shortSha256(CAS_UID),
				false)));
		User second = users.fromAuthentication(token(EvalioPrincipal.of(userId, UUID.randomUUID(),
				LogHashes.shortSha256(CAS_UID), true)));

		assertThat(first.getIdentifier()).isEqualTo(second.getIdentifier())
			.matches("[0-9a-f]{64}")
			.isNotEqualTo(CAS_UID)
			.isNotEqualTo(userId.toString())
			.doesNotContain(LogHashes.shortSha256(CAS_UID))
			.isEqualTo(ConfigCatUsers.pseudonymize(userId.toString(), SALT));
		// Un autre compte n'a pas le même identifiant.
		assertThat(users.fromAuthentication(token(EvalioPrincipal.of(UUID.randomUUID(), null, "abcd1234", false)))
			.getIdentifier()).isNotEqualTo(first.getIdentifier());
	}

	@Test
	void identifierDependsOnSecretSalt() {
		ConfigCatUsers otherSalt = new ConfigCatUsers(new FeatureFlagProperties(Map.of(), "autre-sel"));
		Authentication authentication = token(EvalioPrincipal.of(UUID.randomUUID(), null, "abcd1234", false));

		assertThat(otherSalt.fromAuthentication(authentication).getIdentifier())
			.isNotEqualTo(users.fromAuthentication(authentication).getIdentifier());
	}

	@Test
	void pseudonymizeIsHmacSha256Hex() {
		// Vecteur connu : HMAC-SHA256(key = "key", message = "The quick brown fox jumps over the lazy dog").
		assertThat(ConfigCatUsers.pseudonymize("The quick brown fox jumps over the lazy dog", "key"))
			.isEqualTo("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8");
	}

	@Test
	void keepsOnlyRolesAsCustomAttribute() {
		EvalioPrincipal principal = EvalioPrincipal.of(UUID.randomUUID(), UUID.randomUUID(), "abcd1234", true);
		UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
				principal, null, List.of(new SimpleGrantedAuthority(EvalioPrincipal.ROLE_STUDENT),
						new SimpleGrantedAuthority(EvalioPrincipal.ROLE_ADMIN),
						new SimpleGrantedAuthority("FACTOR_CAS")));

		User user = users.fromAuthentication(authentication);

		assertThat(user.getAttribute(ConfigCatUsers.ROLES_ATTRIBUTE))
			.isEqualTo(List.of(EvalioPrincipal.ROLE_STUDENT, EvalioPrincipal.ROLE_ADMIN));
		assertThat(user.getAttribute("Email")).isNull();
		assertThat(user.getAttribute("Country")).isNull();
	}

	@Test
	void currentUsesSecurityContext() {
		EvalioPrincipal principal = EvalioPrincipal.of(UUID.randomUUID(), UUID.randomUUID(), "abcd1234", false);
		SecurityContextHolder.getContext().setAuthentication(token(principal));

		assertThat(users.current().getIdentifier())
			.isEqualTo(ConfigCatUsers.pseudonymize(principal.userId().toString(), SALT));
	}

	private static Authentication token(EvalioPrincipal principal) {
		return UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
	}

}
