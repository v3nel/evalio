package fr.evalio.backend.features.retention;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import fr.evalio.backend.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Garde-fou RGPD : toute table du schéma (lue dans {@code information_schema.tables}, après les migrations Flyway)
 * est soit purgée, soit explicitement déclarée « non concernée ». Une table ajoutée plus tard par une migration fait
 * échouer ce test tant qu'on n'a pas décidé de son sort : elle ne peut pas conserver des données personnelles après
 * la purge sans que quelqu'un l'ait décidé.
 *
 * <p>
 * Si ce test échoue après l'ajout d'une table : soit elle contient des données d'une année universitaire ou d'un
 * compte (la rattacher à la cascade ou la supprimer dans {@code RetentionService}, l'ajouter à
 * {@code RetentionRepository.PURGED_TABLES} et à ses compteurs, et la documenter dans
 * {@code docs/rgpd/politique-retention.md}), soit elle n'en contient aucune (l'ajouter à
 * {@code NOT_CONCERNED_TABLES}, avec la raison dans la politique).
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class RetentionSchemaGuardTest {

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void everyTableIsPurgedOrExplicitlyNotConcerned() {
		List<String> tables = schemaTables();

		assertThat(tables).as("tables du schéma lues dans information_schema").contains("academic_year", "grade",
				"flyway_schema_history");
		Set<String> undeclared = new HashSet<>(tables);
		undeclared.removeAll(RetentionRepository.PURGED_TABLES);
		undeclared.removeAll(RetentionRepository.NOT_CONCERNED_TABLES);
		assertThat(undeclared)
			.as("tables ni purgées (PURGED_TABLES) ni déclarées non concernées (NOT_CONCERNED_TABLES)")
			.isEmpty();
	}

	@Test
	void declaredTablesAllExist() {
		Set<String> declared = new HashSet<>(RetentionRepository.PURGED_TABLES);
		declared.addAll(RetentionRepository.NOT_CONCERNED_TABLES);

		assertThat(schemaTables()).as("une table déclarée mais absente du schéma est une déclaration périmée")
			.containsAll(declared);
	}

	@Test
	void aTableIsNeverBothPurgedAndNotConcerned() {
		assertThat(RetentionRepository.PURGED_TABLES).doesNotContainAnyElementsOf(
				RetentionRepository.NOT_CONCERNED_TABLES);
	}

	@Test
	void everyPurgedTableHasACounterInTheReport() {
		Set<String> counters = new HashSet<>(RetentionRepository.COUNTER_KEYS);

		assertThat(RetentionRepository.COUNTER_KEYS).doesNotHaveDuplicates();
		assertThat(counters).containsAll(RetentionRepository.PURGED_TABLES);
		// seule clé qui n'est pas une table : le sous-ensemble « comptes sans étudiant » d'app_user
		counters.removeAll(RetentionRepository.PURGED_TABLES);
		assertThat(counters).containsExactly(RetentionRepository.APP_USER_UNLINKED);
	}

	private List<String> schemaTables() {
		return jdbc.queryForList("""
				select table_name from information_schema.tables
				where table_schema = current_schema() and table_type = 'BASE TABLE'
				""", String.class);
	}

}
