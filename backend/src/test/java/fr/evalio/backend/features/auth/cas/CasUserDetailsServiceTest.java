package fr.evalio.backend.features.auth.cas;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CasUserDetailsServiceTest {

	@Test
	void readsSingleValuedAttributes() {
		assertThat(CasUserDetailsService.single(Map.of("supannEtuId", "22408751"), "supannEtuId"))
			.isEqualTo("22408751");
		assertThat(CasUserDetailsService.single(Map.of("supannEtuId", List.of("22408751")), "supannEtuId"))
			.isEqualTo("22408751");
	}

	@Test
	void missingAttributeIsNull() {
		assertThat(CasUserDetailsService.single(Map.of(), "mail")).isNull();
		assertThat(CasUserDetailsService.single(null, "mail")).isNull();
	}

	@Test
	void multivaluedAttributeIsAcceptedOnlyIfAllValuesAgree() {
		Map<String, Object> attributes = new HashMap<>();
		attributes.put("same", Arrays.asList("a@x.fr", " a@x.fr", null));
		attributes.put("conflict", List.of("a@x.fr", "b@x.fr"));
		attributes.put("empty", List.of());

		assertThat(CasUserDetailsService.single(attributes, "same")).isEqualTo("a@x.fr");
		assertThat(CasUserDetailsService.single(attributes, "conflict")).isNull();
		assertThat(CasUserDetailsService.single(attributes, "empty")).isNull();
	}

}
