package fr.evalio.backend.security;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import fr.evalio.backend.features.auth.EvalioPrincipal;
import fr.evalio.backend.featureflags.FeatureFlag;
import fr.evalio.backend.featureflags.FeatureFlags;
import fr.evalio.backend.support.AbstractMeIT;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Jeu de données A/B partagé par {@link IsolationIT} et {@link AccessRulesIT} (issue 28), construit <em>sur</em>
 * {@link AbstractMeIT} (base PostgreSQL réelle, vraie sécurité, horloge figée, helpers {@code insert*}) plutôt que
 * d'en dupliquer l'amorçage : les deux classes de test en héritent et partagent le contexte Spring de
 * {@code ExportIT} (même {@link MockitoBean} {@link FeatureFlags}, voir ci-dessous).
 *
 * <h2>Ce que le jeu de données ajoute à {@link AbstractMeIT}</h2>
 * Deux étudiants <strong>A</strong> (Alice Aaa) et <strong>B</strong> (Bruno Bbb) et un troisième <strong>C</strong>
 * lié mais sans inscription, avec chacun son compte {@code app_user} (déjà créés par {@link AbstractMeIT}) :
 * <ul>
 * <li>{@code semesterShared} (S1, A et B inscrits) : un module partagé {@code R1.01} et une UE partagée, avec des
 * notes <strong>différentes</strong> et faciles à repérer : A 12,34 et 11,50, B <strong>13,37</strong> et 14,28 ;</li>
 * <li>{@code semesterOnlyB} (S3, B seul) : l'UE {@code UE3.1}, le module {@code R3.99} « Module secret de Bruno »,
 * une note de 16,66 et une moyenne de 17,89 ;</li>
 * <li>{@code semesterOnlyA} (S2, A seule) : le miroir pour A (UE {@code UE2.1}, module {@code R2.99}, 15,25 et 15,75),
 * pour tester l'isolation dans les deux sens ;</li>
 * <li>des réglages différents (A clair, B sombre) ;</li>
 * <li>le flag {@code grades-export} allumé (voir {@link #enableFlags()}).</li>
 * </ul>
 * Chaque côté est décrit par un {@link Side} : {@link #sideA()}, {@link #sideB()}. Les accesseurs
 * {@link #principalA()}, {@link #principalB()}, {@link #semesterOnlyB()}, {@link #ueOnlyB()},
 * {@link #moduleOnlyB()} et {@link #nameOfB()} sont ceux de l'énoncé.
 *
 * <p>
 * Le flag est piloté par {@code @MockitoBean FeatureFlags} comme dans {@code ExportIT} (même définition donc même
 * contexte Spring : un seul démarrage de plus pour toute la suite d'isolation, voir {@link AbstractMeIT}) ; un mock se
 * réinitialise après chaque test, d'où la configuration dans un {@code @BeforeEach}.
 */
public abstract class IsolationTestData extends AbstractMeIT {

	@MockitoBean
	protected FeatureFlags featureFlags;

	protected UUID ueShared;

	protected UUID moduleShared;

	private Side sideA;

	private Side sideB;

	/**
	 * Tout ce qui appartient à un étudiant et à lui seul : ses identifiants, son identité, ses notes. Sert à la fois
	 * à construire les URL « avec les ids de cet étudiant » et la liste de ce qu'aucune réponse destinée à un
	 * <em>autre</em> étudiant ne doit contenir ({@link #secrets()}).
	 *
	 * @param account compte à authentifier
	 * @param label libellé court pour les messages d'échec
	 * @param firstName prénom
	 * @param lastName nom
	 * @param nip numéro d'étudiant
	 * @param email adresse électronique
	 * @param casUid identifiant CAS du compte
	 * @param semesterOnly semestre où cet étudiant est seul inscrit
	 * @param ueOnly UE de ce semestre
	 * @param moduleOnly module de ce semestre
	 * @param titles codes et titres qui n'existent que dans ce semestre
	 * @param grades notes et moyennes de cet étudiant qui ne peuvent pas apparaître chez l'autre
	 */
	public record Side(Account account, String label, String firstName, String lastName, String nip, String email,
			String casUid, UUID semesterOnly, UUID ueOnly, UUID moduleOnly, List<String> titles, List<String> grades) {

		public EvalioPrincipal principal() {
			return account.principal();
		}

		public String name() {
			return firstName + " " + lastName;
		}

		/**
		 * Tout ce qui permet de reconnaître cet étudiant ou ses données : à chercher (sans en trouver) dans toute
		 * réponse destinée à quelqu'un d'autre. Les notes sont cherchées avec la virgule décimale ({@code 13,37}) comme
		 * avec le point ({@code 13.37}) : les formules de calcul sont écrites à la française.
		 */
		public List<String> secrets() {
			List<String> secrets = new ArrayList<>();
			secrets.add(account.studentId().toString());
			secrets.add(account.userId().toString());
			secrets.add(firstName);
			secrets.add(lastName);
			secrets.add(nip);
			secrets.add(email);
			secrets.add(casUid);
			secrets.add(semesterOnly.toString());
			secrets.add(ueOnly.toString());
			secrets.add(moduleOnly.toString());
			secrets.addAll(titles);
			for (String grade : grades) {
				secrets.add(grade);
				secrets.add(grade.replace('.', ','));
			}
			return secrets;
		}

	}

	@BeforeEach
	void seedIsolationData() {
		// Le flag grades-export est éteint par défaut : on l'allume (l'export fait partie de ce qu'on vérifie) et on
		// donne une réponse non vide à /api/me/features.
		enableFlags();

		ueShared = insertUe(semesterShared, "UE1.1", "Réaliser un développement", 1);
		moduleShared = insertModule(semesterShared, "R1.01", "Initiation au développement", "RESSOURCE", 1);
		setModuleCoefficient(moduleShared, ueShared, "1");
		UUID tp = insertEvaluation(moduleShared, "TP1 Java", "TP", LocalDate.of(2026, 10, 5), "2");
		UUID ds = insertEvaluation(moduleShared, "DS1 Algo", "DS", LocalDate.of(2026, 10, 19), "1");
		Instant seen = Instant.parse("2026-10-20T08:00:00Z");
		insertGrade(a, tp, "NOTE", "12.34", seen);
		insertGrade(a, ds, "NOTE", "11.50", seen);
		insertGrade(b, tp, "NOTE", "13.37", seen);
		insertGrade(b, ds, "NOTE", "14.28", seen);
		insertModuleAverage(a, semesterShared, moduleShared, "12.06", "10.50", 30);
		insertModuleAverage(b, semesterShared, moduleShared, "13.67", "10.50", 30);
		insertModuleInUeAverage(a, semesterShared, ueShared, moduleShared, "12.06");
		insertModuleInUeAverage(b, semesterShared, ueShared, moduleShared, "13.67");
		insertUeAverage(a, semesterShared, ueShared, "12.06");
		insertUeAverage(b, semesterShared, ueShared, "13.67");

		// Le semestre que B seul suit (S3) : de quoi lire des notes si l'isolation est cassée.
		UUID ueOnlyB = insertUe(semesterOnlyB, "UE3.1", "Unité secrète de Bruno", 1);
		UUID moduleOnlyB = insertModule(semesterOnlyB, "R3.99", "Module secret de Bruno", "RESSOURCE", 1);
		setModuleCoefficient(moduleOnlyB, ueOnlyB, "1");
		UUID dsB = insertEvaluation(moduleOnlyB, "DS secret de Bruno", "DS", LocalDate.of(2026, 10, 20), "1");
		insertGrade(b, dsB, "NOTE", "16.66", seen);
		insertModuleAverage(b, semesterOnlyB, moduleOnlyB, "17.89", "9.90", 25);
		insertModuleInUeAverage(b, semesterOnlyB, ueOnlyB, moduleOnlyB, "17.89");
		insertUeAverage(b, semesterOnlyB, ueOnlyB, "17.89");

		// Le miroir pour A (S2) : B ne doit pas plus lire A que A ne lit B.
		UUID ueOnlyA = insertUe(semesterOnlyA, "UE2.1", "Unité secrète d'Alice", 1);
		UUID moduleOnlyA = insertModule(semesterOnlyA, "R2.99", "Module secret d'Alice", "RESSOURCE", 1);
		setModuleCoefficient(moduleOnlyA, ueOnlyA, "1");
		UUID dsA = insertEvaluation(moduleOnlyA, "DS secret d'Alice", "DS", LocalDate.of(2027, 2, 20), "1");
		insertGrade(a, dsA, "NOTE", "15.25", seen);
		insertModuleAverage(a, semesterOnlyA, moduleOnlyA, "15.75", "8.80", 22);
		insertModuleInUeAverage(a, semesterOnlyA, ueOnlyA, moduleOnlyA, "15.75");
		insertUeAverage(a, semesterOnlyA, ueOnlyA, "15.75");

		jdbc.sql("insert into user_settings (user_id, theme, notify_on_new_grade) values (:u, 'light', true)")
			.param("u", a.userId())
			.update();
		jdbc.sql("insert into user_settings (user_id, theme, notify_on_new_grade) values (:u, 'dark', false)")
			.param("u", b.userId())
			.update();

		sideA = side(a, "A", semesterOnlyA, ueOnlyA, moduleOnlyA,
				List.of("R2.99", "UE2.1", "Module secret d'Alice", "Unité secrète d'Alice", "DS secret d'Alice"),
				List.of("12.34", "11.50", "15.25", "15.75"));
		sideB = side(b, "B", semesterOnlyB, ueOnlyB, moduleOnlyB,
				List.of("R3.99", "UE3.1", "Module secret de Bruno", "Unité secrète de Bruno", "DS secret de Bruno"),
				List.of("13.37", "14.28", "13.67", "16.66", "17.89"));
	}

	/**
	 * Ajoute un vrai jeton CSRF à la requête, comme le fait le front : {@code GET /api/auth/csrf} pose le cookie
	 * {@code XSRF-TOKEN}, puis la requête renvoie le cookie et recopie sa valeur dans {@code X-XSRF-TOKEN}.
	 *
	 * <p>
	 * On n'utilise pas le {@code csrf()} de {@code spring-security-test} : il remplace, de façon durable, le dépôt de
	 * jetons du filtre CSRF du contexte partagé, ce qui fausserait les tests suivants (le cookie ne serait plus posé
	 * par {@code /api/auth/csrf}) et ne vérifierait pas le vrai mécanisme.
	 */
	protected MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request) throws Exception {
		Cookie cookie = mockMvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		assertThat(cookie).as("cookie XSRF-TOKEN posé par /api/auth/csrf").isNotNull();
		return request.cookie(cookie).header("X-XSRF-TOKEN", cookie.getValue());
	}

	/** Allume le flag {@code grades-export} (éteint par défaut) et expose un flag d'interface. */
	protected void enableFlags() {
		when(featureFlags.isEnabled(FeatureFlag.GRADES_EXPORT)).thenReturn(true);
		when(featureFlags.uiFlags()).thenReturn(Map.of("beta-promotion-comparison", false));
	}

	private Side side(Account account, String label, UUID semesterOnly, UUID ueOnly, UUID moduleOnly,
			List<String> titles, List<String> grades) {
		Map<String, Object> student = jdbc.sql("select first_name, last_name, nip, email from student where id = :id")
			.param("id", account.studentId())
			.query()
			.singleRow();
		String casUid = jdbc.sql("select cas_uid from app_user where id = :id")
			.param("id", account.userId())
			.query(String.class)
			.single();
		return new Side(account, label, (String) student.get("first_name"), (String) student.get("last_name"),
				(String) student.get("nip"), (String) student.get("email"), casUid, semesterOnly, ueOnly, moduleOnly,
				titles, grades);
	}

	public Side sideA() {
		return sideA;
	}

	public Side sideB() {
		return sideB;
	}

	public EvalioPrincipal principalA() {
		return a.principal();
	}

	public EvalioPrincipal principalB() {
		return b.principal();
	}

	public UUID semesterOnlyB() {
		return semesterOnlyB;
	}

	public UUID ueOnlyB() {
		return sideB.ueOnly();
	}

	public UUID moduleOnlyB() {
		return sideB.moduleOnly();
	}

	public String nameOfB() {
		return sideB.name();
	}

}
