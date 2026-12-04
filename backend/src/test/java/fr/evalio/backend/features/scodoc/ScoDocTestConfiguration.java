package fr.evalio.backend.features.scodoc;

import fr.evalio.backend.config.EvalioProperties;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.observation.DefaultMeterObservationHandler;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.client.autoconfigure.HttpClientAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientObservationAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * Contexte minimal pour tester le client ScoDoc : Jackson, {@code RestClient.Builder} de Spring
 * Boot (avec son observabilité, pour la métrique {@code http.client.requests}) et les beans du
 * package, sans base de données ni serveur web.
 */
@TestConfiguration(proxyBeanMethods = false)
@ImportAutoConfiguration({
		JacksonAutoConfiguration.class,
		HttpMessageConvertersAutoConfiguration.class,
		HttpClientAutoConfiguration.class,
		RestClientAutoConfiguration.class,
		RestClientObservationAutoConfiguration.class })
@EnableConfigurationProperties(EvalioProperties.class)
@Import({
		ScoDocAuth.class,
		ScoDocAuthInterceptor.class,
		ScoDocClientConfig.class,
		ScoDocClient.class,
		ScoDocHealthIndicator.class })
class ScoDocTestConfiguration {

	@Bean
	SimpleMeterRegistry meterRegistry() {
		return new SimpleMeterRegistry();
	}

	@Bean
	ObservationRegistry observationRegistry(MeterRegistry meterRegistry) {
		ObservationRegistry registry = ObservationRegistry.create();
		registry.observationConfig().observationHandler(new DefaultMeterObservationHandler(meterRegistry));
		return registry;
	}

}
