package fr.evalio.backend.common.logging;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LogHashesTest {

	@Test
	void returnsTheFirstEightHexCharactersOfSha256() {
		// echo -n cmartin | shasum -a 256
		assertThat(LogHashes.shortSha256("cmartin")).isEqualTo("e93c08fd");
	}

	@Test
	void isStableAndDoesNotContainTheValue() {
		assertThat(LogHashes.shortSha256("alice"))
			.isEqualTo(LogHashes.shortSha256("alice"))
			.hasSize(LogHashes.PREFIX_LENGTH)
			.doesNotContain("alice")
			.isNotEqualTo(LogHashes.shortSha256("bob"));
	}

	@Test
	void handlesNull() {
		assertThat(LogHashes.shortSha256(null)).isEqualTo("-");
	}

}
