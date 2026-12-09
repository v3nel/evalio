package fr.evalio.backend.features.sync;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dates d'une année universitaire déduites de son libellé « 2026-2027 » : du 1er septembre 2026 au 31 août 2027,
 * purge RGPD à la date de rétention ({@code evalio.retention}, 20 août par défaut) de l'année de fin.
 */
record AcademicYearDates(String label, LocalDate startDate, LocalDate endDate, LocalDate purgeOn) {

	private static final Pattern LABEL = Pattern.compile("(\\d{4})-(\\d{4})");

	AcademicYearDates {
		Objects.requireNonNull(label, "label");
	}

	/** @throws IllegalArgumentException si le libellé n'est pas de la forme « AAAA-AAAA » (années consécutives) */
	static AcademicYearDates of(String label, MonthDay purgeDate) {
		Matcher matcher = LABEL.matcher(label);
		if (!matcher.matches()) {
			throw new IllegalArgumentException("Année universitaire invalide : " + label);
		}
		int first = Integer.parseInt(matcher.group(1));
		int second = Integer.parseInt(matcher.group(2));
		if (second != first + 1) {
			throw new IllegalArgumentException("Année universitaire invalide : " + label);
		}
		return new AcademicYearDates(label, LocalDate.of(first, 9, 1), LocalDate.of(second, 8, 31),
				purgeDate.atYear(second));
	}

	/** Vrai si la purge de l'année a eu lieu (ou a lieu aujourd'hui) : plus rien ne doit être importé. */
	boolean isPurged(LocalDate today) {
		return !today.isBefore(purgeOn);
	}

}
