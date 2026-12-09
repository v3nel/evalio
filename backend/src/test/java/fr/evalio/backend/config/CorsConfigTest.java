package fr.evalio.backend.config;

import java.util.List;

import fr.evalio.backend.common.error.ProblemDetailAccessDeniedHandler;
import fr.evalio.backend.common.error.ProblemDetailAuthenticationEntryPoint;
import fr.evalio.backend.features.auth.CsrfController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CsrfController.class)
@Import({
		SecurityConfig.class,
		CorsConfig.class,
		TimeConfig.class,
		ProblemDetailAuthenticationEntryPoint.class,
		ProblemDetailAccessDeniedHandler.class
})
@ActiveProfiles("dev")
class CorsConfigTest {

	private static final String VITE_ORIGIN = "http://localhost:5173";

	@Autowired
	private MockMvc mockMvc;

	@Test
	void preflightFromConfiguredOriginIsAllowedWithCredentials() throws Exception {
		mockMvc.perform(options("/api/me/settings")
			.header("Origin", VITE_ORIGIN)
			.header("Access-Control-Request-Method", "PATCH")
			.header("Access-Control-Request-Headers", "X-XSRF-TOKEN, Content-Type"))
			.andExpect(status().isOk())
			.andExpect(header().string("Access-Control-Allow-Origin", VITE_ORIGIN))
			.andExpect(header().string("Access-Control-Allow-Credentials", "true"));
	}

	@Test
	void simpleRequestFromConfiguredOriginGetsCorsHeaders() throws Exception {
		mockMvc.perform(get("/api/auth/csrf").header("Origin", VITE_ORIGIN))
			.andExpect(status().isNoContent())
			.andExpect(header().string("Access-Control-Allow-Origin", VITE_ORIGIN));
	}

	@Test
	void contentDispositionIsExposedToTheFront() throws Exception {
		// Le front lit le nom du fichier de l'export RGPD dans cet en-tête (GET /api/me/export, VEN-291).
		mockMvc.perform(get("/api/auth/csrf").header("Origin", VITE_ORIGIN))
			.andExpect(header().string("Access-Control-Expose-Headers",
					org.hamcrest.Matchers.containsString("Content-Disposition")));
	}

	@Test
	void unknownOriginIsRejected() throws Exception {
		mockMvc.perform(options("/api/me/settings")
			.header("Origin", "http://evil.example")
			.header("Access-Control-Request-Method", "PATCH"))
			.andExpect(status().isForbidden())
			.andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
	}

	@Test
	void wildcardOriginIsRefused() {
		CorsConfig config = new CorsConfig();

		assertThatThrownBy(() -> config.corsConfigurationSource(new CorsConfig.CorsProperties(List.of("*"))))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(
				() -> config.corsConfigurationSource(new CorsConfig.CorsProperties(List.of("https://*.example.org"))))
			.isInstanceOf(IllegalStateException.class);
	}

}
