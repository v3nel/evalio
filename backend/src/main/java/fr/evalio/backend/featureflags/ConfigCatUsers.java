package fr.evalio.backend.featureflags;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.configcat.User;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Construit l'utilisateur ConfigCat (ciblage des flags) à partir de l'utilisateur connecté, <strong>sans aucune donnée
 * personnelle</strong> : ni e-mail, ni nom, ni {@code cas_uid}, ni même l'id technique du compte en clair.
 *
 * <p>
 * L'identifiant envoyé est {@code HMAC-SHA256(authentication.getName(), userSalt)} en hexadécimal. Pour un
 * {@link fr.evalio.backend.features.auth.EvalioPrincipal}, {@code getName()} est l'id du compte Evalio
 * ({@code app_user.id}) : l'identifiant est stable d'une connexion à l'autre (même pourcentage de déploiement pour un
 * même utilisateur) et ConfigCat ne peut le relier ni à la base Evalio ni à l'ENT sans le sel. Un HMAC à clé secrète, et
 * pas un simple SHA-256 : sinon n'importe qui pourrait recalculer l'empreinte d'un identifiant connu.
 *
 * <p>
 * Seuls les rôles ({@code ROLE_STUDENT}, {@code ROLE_ADMIN}) partent en attribut personnalisé, pour cibler un flag par
 * rôle.
 */
@Component
public class ConfigCatUsers {

	static final String ROLES_ATTRIBUTE = "roles";

	private static final String HMAC_ALGORITHM = "HmacSHA256";

	private final SecretKeySpec key;

	public ConfigCatUsers(FeatureFlagProperties properties) {
		this.key = new SecretKeySpec(properties.userSalt().getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM);
	}

	/** L'utilisateur ConfigCat de la requête en cours, {@code null} si anonyme. */
	public @Nullable User current() {
		return fromAuthentication(SecurityContextHolder.getContext().getAuthentication());
	}

	public @Nullable User fromAuthentication(@Nullable Authentication authentication) {
		if (authentication == null || !authentication.isAuthenticated()
				|| authentication instanceof AnonymousAuthenticationToken) {
			return null;
		}
		String name = authentication.getName();
		if (name == null || name.isBlank()) {
			return null;
		}
		User.Builder builder = User.newBuilder();
		List<String> roles = authentication.getAuthorities().stream()
			.map(GrantedAuthority::getAuthority)
			.filter(role -> role != null && role.startsWith("ROLE_"))
			.toList();
		if (!roles.isEmpty()) {
			builder.custom(Map.of(ROLES_ATTRIBUTE, roles));
		}
		return builder.build(pseudonymize(name, key));
	}

	/** {@code HMAC-SHA256(value, salt)} en hexadécimal minuscule (64 caractères). */
	static String pseudonymize(String value, String salt) {
		return pseudonymize(value, new SecretKeySpec(salt.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
	}

	private static String pseudonymize(String value, SecretKeySpec key) {
		try {
			// Mac n'est pas thread-safe : une instance par appel (coût négligeable).
			Mac mac = Mac.getInstance(HMAC_ALGORITHM);
			mac.init(key);
			return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
		}
		catch (GeneralSecurityException ex) {
			// HmacSHA256 fait partie des algorithmes que toute JVM doit fournir.
			throw new IllegalStateException(ex);
		}
	}

}
