package fr.evalio.backend.features.sync;

import java.time.LocalDate;
import java.time.MonthDay;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class AcademicYearDatesTest {

	private static final MonthDay AUGUST_20 = MonthDay.of(8, 20);

	@Test
	void datesAreDeducedFromTheLabel() {
		AcademicYearDates year = AcademicYearDates.of("2026-2027", AUGUST_20);

		assertThat(year.startDate()).isEqualTo(LocalDate.of(2026, 9, 1));
		assertThat(year.endDate()).isEqualTo(LocalDate.of(2027, 8, 31));
		assertThat(year.purgeOn()).isEqualTo(LocalDate.of(2027, 8, 20));
	}

	@Test
	void yearIsPurgedFromItsPurgeDay() {
		AcademicYearDates year = AcademicYearDates.of("2026-2027", AUGUST_20);

		assertThat(year.isPurged(LocalDate.of(2027, 8, 19))).isFalse();
		assertThat(year.isPurged(LocalDate.of(2027, 8, 20))).isTrue();
		assertThat(year.isPurged(LocalDate.of(2027, 9, 1))).isTrue();
	}

	@Test
	void invalidLabelIsRejected() {
		assertThatIllegalArgumentException().isThrownBy(() -> AcademicYearDates.of("2026", AUGUST_20));
		assertThatIllegalArgumentException().isThrownBy(() -> AcademicYearDates.of("2026-2028", AUGUST_20));
	}

}
