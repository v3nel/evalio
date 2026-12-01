package fr.evalio.backend.common.web;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequestIdFilterTest {

	private final RequestIdFilter filter = new RequestIdFilter();

	@AfterEach
	void tearDown() {
		MDC.clear();
	}

	@Test
	void generatesUuidWhenHeaderIsAbsent() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/evaluations");
		MockHttpServletResponse response = new MockHttpServletResponse();
		AtomicBoolean chainInvoked = new AtomicBoolean(false);
		AtomicReference<String> mdcInsideChain = new AtomicReference<>();

		FilterChain chain = (req, res) -> {
			chainInvoked.set(true);
			mdcInsideChain.set(MDC.get(RequestIdFilter.MDC_KEY));
		};

		filter.doFilter(request, response, chain);

		String responseId = response.getHeader(RequestIdFilter.HEADER);
		assertThat(chainInvoked).isTrue();
		assertThat(responseId).isNotBlank();
		assertThatCode(() -> UUID.fromString(responseId)).doesNotThrowAnyException();
		assertThat(mdcInsideChain.get()).isEqualTo(responseId);
		assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
	}

	@Test
	void generatesDistinctUuidsForConsecutiveRequestsWithoutHeader() throws Exception {
		MockHttpServletResponse firstResponse = new MockHttpServletResponse();
		MockHttpServletResponse secondResponse = new MockHttpServletResponse();

		filter.doFilter(new MockHttpServletRequest("GET", "/api/first"), firstResponse, (req, res) -> {
		});
		filter.doFilter(new MockHttpServletRequest("GET", "/api/second"), secondResponse, (req, res) -> {
		});

		String firstId = firstResponse.getHeader(RequestIdFilter.HEADER);
		String secondId = secondResponse.getHeader(RequestIdFilter.HEADER);
		assertThat(firstId).isNotBlank().isNotEqualTo(secondId);
		assertThatCode(() -> UUID.fromString(firstId)).doesNotThrowAnyException();
		assertThatCode(() -> UUID.fromString(secondId)).doesNotThrowAnyException();
	}

	@ParameterizedTest
	@MethodSource("validRequestIds")
	void propagatesValidHeaderToResponseAndMdc(String incomingId) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/evaluations");
		request.addHeader(RequestIdFilter.HEADER, incomingId);
		MockHttpServletResponse response = new MockHttpServletResponse();
		AtomicReference<String> mdcInsideChain = new AtomicReference<>();

		filter.doFilter(request, response, (req, res) -> mdcInsideChain.set(MDC.get(RequestIdFilter.MDC_KEY)));

		assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo(incomingId);
		assertThat(mdcInsideChain.get()).isEqualTo(incomingId);
		assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
	}

	@ParameterizedTest
	@MethodSource("invalidRequestIds")
	void replacesInvalidHeaderWithGeneratedUuid(String invalidId) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/evaluations");
		request.addHeader(RequestIdFilter.HEADER, invalidId);
		MockHttpServletResponse response = new MockHttpServletResponse();
		AtomicReference<String> mdcInsideChain = new AtomicReference<>();

		filter.doFilter(request, response, (req, res) -> mdcInsideChain.set(MDC.get(RequestIdFilter.MDC_KEY)));

		String responseId = response.getHeader(RequestIdFilter.HEADER);
		assertThat(responseId).isNotBlank().isNotEqualTo(invalidId);
		assertThatCode(() -> UUID.fromString(responseId)).doesNotThrowAnyException();
		assertThat(mdcInsideChain.get()).isEqualTo(responseId);
		assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
	}

	@Test
	void clearsMdcEvenWhenFilterChainThrowsException() {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/boom");
		request.addHeader(RequestIdFilter.HEADER, "req-boom-1");
		MockHttpServletResponse response = new MockHttpServletResponse();
		AtomicReference<String> mdcInsideChain = new AtomicReference<>();

		FilterChain failingChain = (req, res) -> {
			mdcInsideChain.set(MDC.get(RequestIdFilter.MDC_KEY));
			throw new IllegalStateException("downstream failure");
		};

		assertThatThrownBy(() -> filter.doFilter(request, response, failingChain))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("downstream failure");

		assertThat(mdcInsideChain.get()).isEqualTo("req-boom-1");
		assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo("req-boom-1");
		assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
	}

	@Test
	void preservesUnrelatedMdcEntries() throws Exception {
		MDC.put("otherKey", "otherValue");
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/evaluations");
		request.addHeader(RequestIdFilter.HEADER, "req-keep-mdc");
		MockHttpServletResponse response = new MockHttpServletResponse();

		filter.doFilter(request, response, (req, res) -> {
			assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isEqualTo("req-keep-mdc");
			assertThat(MDC.get("otherKey")).isEqualTo("otherValue");
		});

		assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
		assertThat(MDC.get("otherKey")).isEqualTo("otherValue");
	}

	private static Stream<String> validRequestIds() {
		return Stream.of(
				"a",
				"req-test-42",
				"ABC-123-xyz",
				UUID.randomUUID().toString(),
				"a".repeat(64));
	}

	private static Stream<String> invalidRequestIds() {
		return Stream.of(
				"",
				"   ",
				"req 123",
				"req_123",
				"req/123",
				"req@123",
				"req-1\ninjected",
				"req-1\r\ninjected",
				"<script>alert(1)</script>",
				"a".repeat(65));
	}

}
