package fr.evalio.backend.featureflags;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "configcat")
public record ConfigCatProperties(String sdkKey, int pollIntervalSeconds) {

	public ConfigCatProperties {
		sdkKey = sdkKey == null ? "" : sdkKey.trim();
		if (pollIntervalSeconds <= 0) {
			pollIntervalSeconds = 60;
		}
	}

	public boolean remote() {
		return !sdkKey.isBlank();
	}

}
