package fr.evalio.backend.features.sync.source;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Un semestre tel que la sync le voit, indépendamment de ScoDoc.
 *
 * @param externalId   id côté source (formsemestre_id pour ScoDoc)
 * @param code         code court, par exemple « S1 »
 * @param label        libellé affiché, par exemple « Semestre 1 »
 * @param academicYear année universitaire, par exemple « 2026-2027 »
 */
public record SourceSemester(
		long externalId,
		String code,
		String label,
		String academicYear,
		LocalDate startDate,
		LocalDate endDate) {

	public SourceSemester {
		Objects.requireNonNull(code, "code");
		Objects.requireNonNull(label, "label");
		Objects.requireNonNull(academicYear, "academicYear");
		Objects.requireNonNull(startDate, "startDate");
		Objects.requireNonNull(endDate, "endDate");
		if (!startDate.isBefore(endDate)) {
			throw new IllegalArgumentException("Le semestre " + code + " doit commencer avant de finir");
		}
	}

}
