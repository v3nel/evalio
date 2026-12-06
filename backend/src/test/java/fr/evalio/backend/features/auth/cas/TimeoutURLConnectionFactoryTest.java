package fr.evalio.backend.features.auth.cas;

import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Duration;

import org.apereo.cas.client.ssl.HttpsURLConnectionFactory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TimeoutURLConnectionFactoryTest {

	@Test
	void appliesConnectAndReadTimeouts() throws Exception {
		CasSecurityConfig.TimeoutURLConnectionFactory factory = new CasSecurityConfig.TimeoutURLConnectionFactory(
				Duration.ofSeconds(3), new HttpsURLConnectionFactory());

		// openConnection() ne se connecte pas : aucun appel réseau ici.
		HttpURLConnection connection = factory
			.buildHttpURLConnection(URI.create("http://localhost:1/cas/p3/serviceValidate").toURL().openConnection());

		assertThat(connection.getConnectTimeout()).isEqualTo(3000);
		assertThat(connection.getReadTimeout()).isEqualTo(3000);
	}

}
