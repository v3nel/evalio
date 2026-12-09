package fr.evalio.backend.features.scodoc.dto;

import java.io.InputStream;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@JsonTest
class BulletinDtoTest {

	private static final List<Class<?>> ALL_DTOS = List.of(
			BulletinDto.class, BulletinOptionsDto.class, DepartementDto.class, EctsDto.class, EtudiantDto.class,
			EvaluationBulletinDto.class, FormSemestreDto.class, FormSemestreParcoursDto.class, GroupeDto.class,
			ModuleBulletinDto.class, ModuleUeCoefDto.class, NoteDto.class, ProgrammeDto.class,
			ProgrammeModuleDto.class, ProgrammeModuleImplDto.class, ProgrammeUeDto.class, RangDto.class,
			SemestreBulletinDto.class, TokenDto.class, UeBulletinDto.class, UeModuleCoefDto.class);

	@Autowired
	private JsonMapper jsonMapper;

	@Test
	void deserializesSample() throws Exception {
		BulletinDto bulletin;
		try (InputStream json = new ClassPathResource("scodoc/sample_bulletin.json").getInputStream()) {
			bulletin = jsonMapper.readValue(json, BulletinDto.class);
		}

		assertThat(bulletin.publie()).isTrue();

		EtudiantDto etudiant = bulletin.etudiant();
		assertThat(etudiant.id()).isEqualTo(1);
		assertThat(etudiant.codeNip()).isEqualTo("1");
		assertThat(etudiant.email()).isEqualTo("SACHA.GROSS@example.com");
		assertThat(etudiant.prenom()).isEqualTo("SACHA");
		assertThat(etudiant.nom()).isEqualTo("GROSS");

		SemestreBulletinDto semestre = bulletin.semestre();
		assertThat(semestre.numero()).isEqualTo(1);
		assertThat(semestre.notes()).isEqualTo(new NoteDto("05.31", "05.31", "14.36", "09.78"));
		assertThat(semestre.ects().total()).isEqualByComparingTo("30");
		assertThat(semestre.dateDebut()).hasToString("2021-09-01");
		assertThat(semestre.rang()).isEqualTo(new RangDto("10", 10));

		assertThat(bulletin.ues()).containsOnlyKeys("RT1.1", "RT2.1", "RT3.1");
		assertThat(bulletin.ues().keySet()).containsExactly("RT1.1", "RT2.1", "RT3.1");
		UeBulletinDto ue = bulletin.ues().get("RT1.1");
		assertThat(ue.id()).isEqualTo(1);
		assertThat(ue.titre()).isEqualTo("Administrer les réseaux et l’Internet");
		assertThat(ue.moyenne().value()).isEqualTo("03.73");
		assertThat(ue.moyenne().moy()).isEqualTo("09.87");
		assertThat(ue.moyenne().rang()).isEqualTo("10");
		assertThat(ue.moyenne().total()).isEqualTo(16);
		assertThat(ue.bonus()).isEqualTo("00.00");
		assertThat(ue.ects().total()).isEqualByComparingTo("12");
		assertThat(ue.ressources().get("R101")).isEqualTo(new UeModuleCoefDto(1, new BigDecimal("12.0"), "~"));
		assertThat(ue.ressources().get("R108").moyenne()).isEqualTo("03.04");
		assertThat(ue.saes()).containsKeys("SAE11", "SAE12");

		assertThat(bulletin.ressources()).hasSize(15).containsKey("R101");
		ModuleBulletinDto r101 = bulletin.ressources().get("R101");
		assertThat(r101.id()).isEqualTo(1);
		assertThat(r101.titre()).isEqualTo("Init aux réseaux informatiques");
		assertThat(r101.evaluations()).hasSize(1);
		EvaluationBulletinDto evaluation = r101.evaluations().getFirst();
		assertThat(evaluation.id()).isEqualTo(1);
		assertThat(evaluation.description()).isEqualTo("Evaluation-R101");
		assertThat(evaluation.coef()).isEqualTo("01.00");
		assertThat(evaluation.evaluationType()).isZero();
		assertThat(evaluation.date()).isNull();
		assertThat(evaluation.note()).isEqualTo(new NoteDto("~", "~", "~", "~"));
		assertThat(evaluation.poids()).containsOnlyKeys("RT1.1", "RT2.1", "RT3.1");
		assertThat(evaluation.poids().get("RT1.1")).isInstanceOf(BigDecimal.class).isEqualByComparingTo("1");

		assertThat(bulletin.saes()).containsKeys("SAE11", "SAE12");
		assertThat(bulletin.saes().get("SAE11").evaluations()).isNotNull();

		assertThat(bulletin.options().showCoef()).isTrue();
		assertThat(bulletin.options().showMinmax()).isFalse();
		assertThat(bulletin.options().temporaryTxt()).isEqualTo("Provisoire");
	}

	@Test
	void keepsNoteValuesAsStrings() throws Exception {
		NoteDto note = jsonMapper.readValue("""
				{"value": "ABS", "min": "00.00", "max": "20.00", "moy": "08.99"}
				""", NoteDto.class);

		assertThat(note.value()).isEqualTo("ABS");
		assertThat(new BigDecimal(note.moy())).isEqualByComparingTo("8.99");
	}

	@Test
	void toleratesFieldsMissingFromOlderOrNewerScoDocVersions() throws Exception {
		BulletinDto bulletin = jsonMapper.readValue("{\"publie\": false, \"options\": {}}", BulletinDto.class);

		assertThat(bulletin.publie()).isFalse();
		assertThat(bulletin.ues()).isNull();
		assertThat(bulletin.options().showCoef()).isFalse();
	}

	@Test
	void ignoresUnknownAndPersonalFields() throws Exception {
		EtudiantDto etudiant = jsonMapper.readValue("""
				{"id": 3, "code_nip": "N3", "email": "a@example.org", "prenom": "A", "nom": "B",
				 "date_naissance": "2005-01-01", "domicile": "1 rue X", "telephone": "0600000000",
				 "champ_ajoute_par_une_future_version": {"x": 1}}
				""", EtudiantDto.class);

		assertThat(etudiant).isEqualTo(new EtudiantDto(3, "N3", "a@example.org", "A", "B"));
	}

	@Test
	void noDtoExposesBirthAddressOrPhoneFields() {
		List<String> forbidden = List.of("naissance", "birth", "adresse", "address", "domicile", "codepostal",
				"ville", "pays", "telephone", "phone", "mobile", "fax", "civilite", "nationalite");

		List<String> components = ALL_DTOS.stream()
			.flatMap(type -> Stream.of(type.getRecordComponents()))
			.map(BulletinDtoTest::describe)
			.toList();

		assertThat(ALL_DTOS).allSatisfy(type -> assertThat(type.isAnnotationPresent(
				JsonIgnoreProperties.class)).as(type.getSimpleName()).isTrue());
		assertThat(components).noneMatch(component -> forbidden.stream().anyMatch(component::contains));
	}

	@Test
	void readsGroupsOfEnrolledStudentsAndDepartmentOfSemester() throws Exception {
		EtudiantDto etudiant = jsonMapper.readValue("""
				{"id": 3, "code_nip": "N3", "nom": "B", "prenom": "A",
				 "groups": [{"partition_name": null, "group_name": null, "numero": 0},
				            {"partition_name": "TD", "group_name": "S4", "numero": 1, "group_id": 7}]}
				""", EtudiantDto.class);
		FormSemestreDto semestre = jsonMapper.readValue("""
				{"id": 1, "semestre_id": 1, "etat": true,
				 "departement": {"id": 1, "acronym": "INFO", "dept_name": "Informatique"}}
				""", FormSemestreDto.class);

		assertThat(etudiant.groups()).containsExactly(new GroupeDto(null, null), new GroupeDto("TD", "S4"));
		assertThat(semestre.departement().acronym()).isEqualTo("INFO");
	}

	@Test
	void tokenIsNeverPrintedByToString() {
		assertThat(new TokenDto("secret-jwt")).asString().doesNotContain("secret-jwt");
	}

	private static String describe(RecordComponent component) {
		JsonProperty property = component.getAnnotation(JsonProperty.class);
		String jsonName = (property != null) ? property.value() : "";
		return (component.getName() + " " + jsonName).toLowerCase(Locale.ROOT);
	}

}
