package fr.evalio.backend.features.auth.cas;

import fr.evalio.backend.common.error.ApiException;
import fr.evalio.backend.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RedirectValidatorTest {

	@ParameterizedTest
	@ValueSource(strings = { "/", "/ue/123", "/ressources/abc?tab=notes", "/ue/1#notes", "/recherche?q=a%2Fb" })
	void acceptsInternalPaths(String redirect) {
		assertThat(RedirectValidator.validate(redirect)).isEqualTo(redirect);
	}

	@ParameterizedTest
	@NullAndEmptySource
	void defaultsToRoot(String redirect) {
		assertThat(RedirectValidator.validate(redirect)).isEqualTo("/");
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"//evil.fr",
			"https://evil.fr",
			"\\\\evil",
			"ue/123",
			"/x://y",
			"//evil.tld",
			"https://evil.tld",
			"/\\evil.fr",
			"/\t/evil.fr",
			"/\n/evil.fr",
			"/ue/1\r\nSet-Cookie: x=y",
			" /ue/1",
			"javascript:alert(1)"
	})
	void rejectsOtherValues(String redirect) {
		assertThatThrownBy(() -> RedirectValidator.validate(redirect))
			.isInstanceOf(ApiException.class)
			.extracting(ex -> ((ApiException) ex).errorCode())
			.isEqualTo(ErrorCode.INVALID_REDIRECT);
	}

	@Test
	void rejectsOverlyLongValues() {
		String tooLong = "/" + "a".repeat(RedirectValidator.MAX_LENGTH);

		assertThatThrownBy(() -> RedirectValidator.validate(tooLong)).isInstanceOf(ApiException.class);
	}

}
