package fr.evalio.backend.config;

import java.util.List;

import fr.evalio.backend.features.auth.cas.CasLogoutHandler;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * CORS, en profil {@code dev} uniquement.
 *
 * <p>
 * En prod, le front et l'API sont servis sur la même origine : aucune configuration CORS n'est créée et
 * {@link SecurityConfig} désactive le filtre CORS. En dev, le proxy Vite suffit en général ; ce bean ne sert que si
 * le front appelle directement l'API sur une autre origine ({@code VITE_API_BASE_URL}).
 */
@Configuration(proxyBeanMethods = false)
@Profile("dev")
@EnableConfigurationProperties(CorsConfig.CorsProperties.class)
public class CorsConfig {

	@Bean
	UrlBasedCorsConfigurationSource corsConfigurationSource(CorsProperties properties) {
		List<String> origins = properties.allowedOrigins();
		for (String origin : origins) {
			if (origin.contains("*")) {
				throw new IllegalStateException(
						"evalio.cors.allowed-origins doit lister des origines explicites, sans joker : " + origin);
			}
		}

		CorsConfiguration configuration = new CorsConfiguration();
		configuration.setAllowedOrigins(origins);
		configuration.setAllowCredentials(true);
		configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		configuration.setAllowedHeaders(List.of("Content-Type", "X-XSRF-TOKEN", "X-Request-Id"));
		// X-Cas-Logout-Url : lu par le front sur la réponse de POST /api/auth/logout (si le CAS est actif).
		// Content-Disposition : nom du fichier de l'export RGPD (GET /api/me/export), lu par le front.
		configuration.setExposedHeaders(
				List.of("X-Request-Id", CasLogoutHandler.LOGOUT_URL_HEADER, HttpHeaders.CONTENT_DISPOSITION));
		configuration.setMaxAge(3600L);

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/api/**", configuration);
		return source;
	}

	/**
	 * Origines autorisées à appeler l'API avec les cookies (ex. {@code http://localhost:5173}).
	 */
	@ConfigurationProperties(prefix = "evalio.cors")
	public record CorsProperties(List<String> allowedOrigins) {

		public CorsProperties {
			allowedOrigins = (allowedOrigins == null)
					? List.of()
					: allowedOrigins.stream().map(String::trim).filter(o -> !o.isEmpty()).toList();
		}

	}

}
