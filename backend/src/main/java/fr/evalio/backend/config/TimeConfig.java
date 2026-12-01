package fr.evalio.backend.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

	public static final ZoneId PARIS_ZONE = ZoneId.of("Europe/Paris");

	@Bean
	public Clock clock() {
		return Clock.system(PARIS_ZONE);
	}

}
