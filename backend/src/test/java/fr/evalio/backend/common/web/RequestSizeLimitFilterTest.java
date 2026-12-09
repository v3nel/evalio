package fr.evalio.backend.common.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;

import fr.evalio.backend.common.error.ApiExceptionHandler;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RequestSizeLimitFilterTest {

	private static final int LIMIT = 64 * 1024;

	private final JsonMapper jsonMapper = JsonMapper.builder()
		.addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class)
		.build();

	private final RequestSizeLimitFilter filter = new RequestSizeLimitFilter(DataSize.ofKilobytes(64), jsonMapper);

	private static byte[] bytes(int size) {
		byte[] body = new byte[size];
		Arrays.fill(body, (byte) ' ');
		return body;
	}

	/** Simule un corps « chunked » : pas de Content-Length connu. */
	private static final class UnknownLengthFilter extends OncePerRequestFilter {

		@Override
		protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
				throws jakarta.servlet.ServletException, IOException {
			chain.doFilter(new HttpServletRequestWrapper(request) {
				@Override
				public long getContentLengthLong() {
					return -1;
				}

				@Override
				public int getContentLength() {
					return -1;
				}
			}, response);
		}

	}

	@RestController
	static class EchoController {

		@PatchMapping("/api/echo")
		Map<String, Object> echo(@RequestBody Map<String, Object> body) {
			return body;
		}

	}

	private MockMvc mockMvc() {
		// Le vrai gestionnaire d'erreurs : la lecture interrompue y devient un 400 VALIDATION, que le filtre remplace.
		return MockMvcBuilders.standaloneSetup(new EchoController())
			.setControllerAdvice(new ApiExceptionHandler())
			.addFilters(new UnknownLengthFilter(), filter)
			.build();
	}

	@Test
	void declaredContentLengthOverTheLimitIsRefusedWithoutReadingTheBody() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("PATCH", "/api/me/settings");
		request.setContent(bytes(LIMIT + 1));
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		filter.doFilter(request, response, chain);

		assertThat(response.getStatus()).isEqualTo(413);
		assertThat(response.getContentType()).startsWith("application/problem+json");
		assertThat(response.getContentAsString()).contains("\"code\":\"PAYLOAD_TOO_LARGE\"");
		assertThat(response.getHeader("Connection")).isEqualTo("close");
		assertThat(chain.getRequest()).isNull();
	}

	@Test
	void bodyOfExactlyTheLimitPasses() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("PATCH", "/api/me/settings");
		request.setContent(bytes(LIMIT));
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		filter.doFilter(request, response, chain);

		assertThat(response.getStatus()).isEqualTo(200);
		assertThat(chain.getRequest()).isNotNull();
	}

	@Test
	void unknownLengthBodyIsStoppedWhileReading() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("PATCH", "/api/echo");
		request.setContent(bytes(LIMIT * 3));
		MockHttpServletResponse response = new MockHttpServletResponse();

		new UnknownLengthFilter().doFilter(request, response, (req, res) -> filter.doFilter(req, res,
				(r, s) -> {
					try {
						r.getInputStream().readAllBytes();
					}
					catch (IOException ex) {
						// L'application voit une erreur de lecture, comme avec n'importe quel convertisseur.
						throw new jakarta.servlet.ServletException(ex);
					}
				}));

		assertThat(response.getStatus()).isEqualTo(413);
		assertThat(response.getContentAsString()).contains("PAYLOAD_TOO_LARGE");
	}

	@Test
	void unknownLengthJsonBodyOverTheLimitGives413InsteadOfTheConverter400() throws Exception {
		String padding = "x".repeat(LIMIT * 2);
		mockMvc().perform(patch("/api/echo")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"a\":\"" + padding + "\"}"))
			.andExpect(status().isPayloadTooLarge())
			.andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"))
			.andExpect(jsonPath("$.status").value(413));
	}

	@Test
	void unknownLengthJsonBodyUnderTheLimitPasses() throws Exception {
		mockMvc().perform(patch("/api/echo")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"a\":\"b\"}".getBytes(StandardCharsets.UTF_8)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.a").value("b"));
	}

	@Test
	void unknownLengthBodyReadThroughTheReaderIsAlsoLimited() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("PATCH", "/api/echo");
		request.setContent(bytes(LIMIT * 2));
		MockHttpServletResponse response = new MockHttpServletResponse();

		new UnknownLengthFilter().doFilter(request, response, (req, res) -> filter.doFilter(req, res,
				(r, s) -> {
					try {
						r.getReader().read(new char[LIMIT * 2]);
						while (r.getReader().read() >= 0) {
							// lit jusqu'à la limite
						}
					}
					catch (IOException ex) {
						throw new jakarta.servlet.ServletException(ex);
					}
				}));

		assertThat(response.getStatus()).isEqualTo(413);
	}

}
