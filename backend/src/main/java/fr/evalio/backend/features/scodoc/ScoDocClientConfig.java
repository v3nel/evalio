package fr.evalio.backend.features.scodoc;

import fr.evalio.backend.config.EvalioProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * {@link RestClient} dédié à l'API ScoDoc : URL de base départementale, timeouts, jeton Bearer et
 * traduction des statuts d'erreur en exceptions ScoDoc.
 * <p>
 * Le {@link RestClient.Builder} fourni par Spring Boot est un prototype mutable déjà configuré
 * (Jackson, observabilité {@code http.client.requests}) : on le clone avant de le modifier.
 */
@Configuration(proxyBeanMethods = false)
public class ScoDocClientConfig {

	public static final String SCODOC_REST_CLIENT = "scodocRestClient";

	@Bean(SCODOC_REST_CLIENT)
	RestClient scodocRestClient(RestClient.Builder builder, EvalioProperties props,
			ScoDocAuthInterceptor interceptor) {
		EvalioProperties.Scodoc scodoc = props.scodoc();
		return builder.clone()
			.baseUrl(apiBaseUrl(scodoc))
			.requestFactory(requestFactory(scodoc))
			.requestInterceptor(interceptor)
			.defaultStatusHandler(HttpStatusCode::isError, ScoDocErrors::throwForStatus)
			.build();
	}

	/**
	 * {@code {base}/ScoDoc/{dept}/api} si le département est renseigné (route départementale, seule
	 * accessible à un compte rattaché à un département), sinon {@code {base}/ScoDoc/api}.
	 */
	static String apiBaseUrl(EvalioProperties.Scodoc scodoc) {
		String dept = scodoc.dept();
		if (dept != null && !dept.isBlank()) {
			return rootUrl(scodoc) + "/ScoDoc/" + dept.strip() + "/api";
		}
		return rootUrl(scodoc) + "/ScoDoc/api";
	}

	/** URL du serveur ScoDoc, sans « / » final. */
	static String rootUrl(EvalioProperties.Scodoc scodoc) {
		String base = scodoc.baseUrl().strip();
		while (base.endsWith("/")) {
			base = base.substring(0, base.length() - 1);
		}
		return base;
	}

	/** Client HTTP du JDK avec les timeouts de connexion et de lecture configurés. */
	static ClientHttpRequestFactory requestFactory(EvalioProperties.Scodoc scodoc) {
		return ClientHttpRequestFactoryBuilder.jdk()
			.build(HttpClientSettings.defaults().withTimeouts(scodoc.connectTimeout(), scodoc.readTimeout()));
	}

}
