package fr.evalio.backend.features.user.dto;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Contrat avec le front : {@link StudentProfileDto} = {@code StudentProfile} de {@code packages/shared/src/types.ts}. */
class StudentProfileDtoTest {

	/**
	 * Recopié de {@code interface StudentProfile} ({@code packages/shared/src/types.ts}), dans l'ordre. À mettre à jour
	 * en même temps que {@code types.ts}.
	 */
	private static final List<String> STUDENT_PROFILE_FIELDS = List.of(
			"firstName", "lastName", "email", "nip", "formation", "group", "campus", "currentSemesterId");

	@Test
	void fieldNamesMatchTypesTs() {
		List<String> components = Arrays.stream(StudentProfileDto.class.getRecordComponents())
			.map(RecordComponent::getName)
			.toList();

		assertThat(components).containsExactlyElementsOf(STUDENT_PROFILE_FIELDS);
	}

	@Test
	void fieldTypesAreJsonStrings() {
		// Tous les champs de StudentProfile sont des « string » côté TypeScript ; un UUID sort en chaîne JSON.
		assertThat(StudentProfileDto.class.getRecordComponents())
			.extracting(RecordComponent::getType)
			.allMatch(type -> type == String.class || type == UUID.class);
	}

}
