package fr.evalio.backend.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

	/** Fuseau de l'application, en chaîne pour les attributs d'annotation ({@code @Scheduled(zone = ...)}). */
	public static final String PARIS_ZONE_ID = "Europe/Paris";

	public static final ZoneId PARIS_ZONE = ZoneId.of(PARIS_ZONE_ID);

	@Bean
	public Clock clock() {
		return Clock.system(PARIS_ZONE);
	}

}
