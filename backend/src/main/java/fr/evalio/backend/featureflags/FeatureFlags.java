package fr.evalio.backend.featureflags;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.configcat.ConfigCatClient;
import com.configcat.User;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Évaluation des feature flags (ConfigCat). Sans utilisateur explicite, l'utilisateur ConfigCat est celui de la requête
 * en cours, pseudonymisé par {@link ConfigCatUsers}.
 */
@Service
public class FeatureFlags {

	private final ConfigCatClient client;

	private final ConfigCatUsers users;

	public FeatureFlags(ConfigCatClient client, ConfigCatUsers users) {
		this.client = client;
		this.users = users;
	}

	public boolean isEnabled(FeatureFlag flag) {
		return isEnabled(flag.key(), flag.defaultValue(), users.current());
	}

	public boolean isEnabled(String key, boolean defaultValue) {
		return isEnabled(key, defaultValue, users.current());
	}

	public boolean isEnabled(String key, boolean defaultValue, @Nullable User user) {
		return client.getValue(Boolean.class, key, user, defaultValue);
	}

	public Map<String, Boolean> uiFlags() {
		return uiFlags(users.current());
	}

	public Map<String, Boolean> uiFlags(@Nullable User user) {
		Map<String, Boolean> exposed = new LinkedHashMap<>();
		for (FeatureFlag flag : FeatureFlag.values()) {
			if (flag.exposedToUi()) {
				exposed.put(flag.key(), isEnabled(flag.key(), flag.defaultValue(), user));
			}
		}
		return Collections.unmodifiableMap(exposed);
	}

}
