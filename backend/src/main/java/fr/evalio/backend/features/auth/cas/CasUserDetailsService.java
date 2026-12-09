package fr.evalio.backend.features.auth.cas;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.features.auth.AccountProvisioner;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import org.jspecify.annotations.Nullable;
import org.springframework.security.cas.authentication.CasAssertionAuthenticationToken;
import org.springframework.security.core.userdetails.AuthenticationUserDetailsService;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

/**
 * Appelé par le {@code CasAuthenticationProvider} après validation du ticket ({@code /p3/serviceValidate}) : lit le
 * {@code cas_uid} et les attributs NIP et e-mail (noms configurables, {@code evalio.cas.attributes.*}) puis délègue
 * à {@link AccountProvisioner} (compte, lien étudiant, rôles). Renvoie un {@link EvalioPrincipal}, rangé en session
 * dans le {@code CasAuthenticationToken}.
 */
@Service
public class CasUserDetailsService implements AuthenticationUserDetailsService<CasAssertionAuthenticationToken> {

	private final AccountProvisioner provisioner;

	private final EvalioProperties props;

	public CasUserDetailsService(AccountProvisioner provisioner, EvalioProperties props) {
		this.provisioner = provisioner;
		this.props = props;
	}

	@Override
	public UserDetails loadUserDetails(CasAssertionAuthenticationToken token) {
		String casUid = token.getAssertion().getPrincipal().getName();
		Map<String, Object> attributes = token.getAssertion().getPrincipal().getAttributes();
		EvalioProperties.Cas.Attributes names = props.cas().attributes();
		return provisioner.login(casUid, single(attributes, names.nip()), single(attributes, names.email()));
	}

	/**
	 * Valeur d'un attribut CAS. Un attribut multivalué n'est accepté que si toutes ses valeurs sont identiques :
	 * sinon on ne choisit pas (pas de lien plutôt qu'un lien deviné).
	 */
	static @Nullable String single(@Nullable Map<String, Object> attributes, String name) {
		if (attributes == null) {
			return null;
		}
		Object value = attributes.get(name);
		if (value instanceof Collection<?> values) {
			List<String> distinct = values.stream()
				.filter(Objects::nonNull)
				.map(v -> v.toString().strip())
				.filter(v -> !v.isEmpty())
				.distinct()
				.toList();
			return (distinct.size() == 1) ? distinct.getFirst() : null;
		}
		return (value == null) ? null : value.toString();
	}

}
