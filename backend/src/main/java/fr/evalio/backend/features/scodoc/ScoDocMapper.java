package fr.evalio.backend.features.scodoc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import fr.evalio.backend.features.catalog.EvaluationType;
import fr.evalio.backend.features.catalog.ModuleKind;
import fr.evalio.backend.features.grades.AverageScope;
import fr.evalio.backend.features.grades.GradeStatus;
import fr.evalio.backend.features.scodoc.dto.BulletinDto;
import fr.evalio.backend.features.scodoc.dto.BulletinOptionsDto;
import fr.evalio.backend.features.scodoc.dto.EtudiantDto;
import fr.evalio.backend.features.scodoc.dto.EvaluationBulletinDto;
import fr.evalio.backend.features.scodoc.dto.FormSemestreDto;
import fr.evalio.backend.features.scodoc.dto.GroupeDto;
import fr.evalio.backend.features.scodoc.dto.ModuleBulletinDto;
import fr.evalio.backend.features.scodoc.dto.ModuleUeCoefDto;
import fr.evalio.backend.features.scodoc.dto.NoteDto;
import fr.evalio.backend.features.scodoc.dto.ProgrammeDto;
import fr.evalio.backend.features.scodoc.dto.ProgrammeModuleDto;
import fr.evalio.backend.features.scodoc.dto.ProgrammeModuleImplDto;
import fr.evalio.backend.features.scodoc.dto.ProgrammeUeDto;
import fr.evalio.backend.features.scodoc.dto.RangDto;
import fr.evalio.backend.features.scodoc.dto.SemestreBulletinDto;
import fr.evalio.backend.features.scodoc.dto.UeBulletinDto;
import fr.evalio.backend.features.scodoc.dto.UeModuleCoefDto;
import fr.evalio.backend.features.sync.source.SourceAverage;
import fr.evalio.backend.features.sync.source.SourceBulletin;
import fr.evalio.backend.features.sync.source.SourceEvaluation;
import fr.evalio.backend.features.sync.source.SourceGrade;
import fr.evalio.backend.features.sync.source.SourceModule;
import fr.evalio.backend.features.sync.source.SourceProgramme;
import fr.evalio.backend.features.sync.source.SourceSemester;
import fr.evalio.backend.features.sync.source.SourceStudent;
import fr.evalio.backend.features.sync.source.SourceUe;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Traduction pure (ni réseau, ni base) du JSON ScoDoc vers les objets {@code Source*} de la sync.
 *
 * <p>La table de correspondance des codes est documentée dans {@code docs/integrations/scodoc.md}. Règles
 * transverses :
 * <ul>
 * <li>les nombres ScoDoc sont lus en {@link BigDecimal}, jamais en {@code double} ;</li>
 * <li>les clés des maps ScoDoc ({@code "R101"}, {@code "RT1.1"}) sont des <b>codes</b> : ils servent à l'affichage et
 * aux renvois entre objets {@code Source*} ; les ids numériques ({@code id}) servent aux upserts ;</li>
 * <li>aucune donnée personnelle dans les logs : seuls des ids techniques ou des codes de statut sortent.</li>
 * </ul>
 */
@Component
public class ScoDocMapper {

	/** Le bulletin BUT ramène toutes les notes d'évaluation sur 20. */
	static final BigDecimal MAX_SCORE = BigDecimal.valueOf(20);

	/** Type d'UE ScoDoc « sport et culture » : un bonus, pas une compétence. */
	static final int UE_TYPE_SPORT = 1;

	private static final Logger log = LoggerFactory.getLogger(ScoDocMapper.class);

	/** Nombre décimal ScoDoc : « 14.50 », « 08.99 », « -1.5 ». Pas d'exposant, pas de virgule. */
	private static final Pattern DECIMAL = Pattern.compile("[+-]?\\d+(\\.\\d+)?");

	/** Rang ScoDoc : « 10 » ou « 3 ex » (ex æquo). */
	private static final Pattern RANK = Pattern.compile("^\\s*(\\d+)");

	/** Code de note non numérique, pour un log sans donnée personnelle : lettres seules, courtes. */
	private static final Pattern STATUS_CODE = Pattern.compile("\\p{L}{1,10}");

	private static final Pattern ISO_DATE_PREFIX = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}");

	private static final DateTimeFormatter FRENCH_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu");

	/** Mots-clés du type d'évaluation, du plus spécifique au plus général : « Soutenance de projet » est une soutenance. */
	private static final Map<EvaluationType, Pattern> TYPE_KEYWORDS = typeKeywords();

	/** Résultat de la traduction d'une valeur de note ScoDoc. */
	public record MappedGrade(GradeStatus status, @Nullable BigDecimal score) {
	}

	// ---------------------------------------------------------------------------------------------
	// Partie 1 · Statuts de note
	// ---------------------------------------------------------------------------------------------

	/**
	 * Traduit la valeur d'une note d'évaluation ScoDoc.
	 * <ul>
	 * <li>« 14.50 » → NOTE 14.50 ; « 0.00 » est une vraie note (NOTE 0), différente d'ABS ;</li>
	 * <li>« ABS » → ABS (absence injustifiée, comptée 0 au calcul ; pas de valeur stockée) ;</li>
	 * <li>« EXC » → ABJ (note neutralisée : absence justifiée) ;</li>
	 * <li>« ATT » → ATT (note en attente) ;</li>
	 * <li>« ~ » ou vide (pas de note saisie) → ATT si l'évaluation n'a pas de date ou n'est pas encore passée
	 * (aujourd'hui compris), sinon {@link Optional#empty()} : pas de ligne {@code grade} ;</li>
	 * <li>nombre hors de [0, 20] ou code inconnu → ATT, avec un log sans donnée personnelle.</li>
	 * </ul>
	 */
	public Optional<MappedGrade> mapGrade(@Nullable String value, @Nullable LocalDate evalDate, LocalDate today) {
		String raw = (value == null) ? "" : value.strip();
		if (raw.isEmpty() || raw.equals("~")) {
			boolean pending = evalDate == null || !evalDate.isBefore(today);
			return pending ? Optional.of(new MappedGrade(GradeStatus.ATT, null)) : Optional.empty();
		}
		switch (raw.toUpperCase(Locale.ROOT)) {
			case "ABS":
				return Optional.of(new MappedGrade(GradeStatus.ABS, null));
			case "EXC":
				return Optional.of(new MappedGrade(GradeStatus.ABJ, null));
			case "ATT":
				return Optional.of(new MappedGrade(GradeStatus.ATT, null));
			default:
				break;
		}
		Optional<BigDecimal> number = parseDecimal(raw);
		if (number.isPresent()) {
			BigDecimal score = number.get();
			if (score.signum() >= 0 && score.compareTo(MAX_SCORE) <= 0) {
				return Optional.of(new MappedGrade(GradeStatus.NOTE, score));
			}
			// la valeur elle-même est une donnée personnelle : on ne la logge pas
			log.warn("Note ScoDoc numérique hors de [0, {}], traitée en ATT", MAX_SCORE);
			return Optional.of(new MappedGrade(GradeStatus.ATT, null));
		}
		log.warn("Code de note ScoDoc inconnu « {} », traité en ATT",
				STATUS_CODE.matcher(raw).matches() ? raw : "<non alphabétique>");
		return Optional.of(new MappedGrade(GradeStatus.ATT, null));
	}

	// ---------------------------------------------------------------------------------------------
	// Partie 2 · Semestre, types, programme, coefficients et poids
	// ---------------------------------------------------------------------------------------------

	/**
	 * Cherche « soutenance », « projet », « DS » puis « TP » (mots entiers, casse ignorée, numéro accepté :
	 * « TP2 », « DS1 ») dans la description ; le premier trouvé dans cet ordre l'emporte, sinon {@code AUTRE}.
	 */
	public EvaluationType mapType(@Nullable String description) {
		if (description == null || description.isBlank()) {
			return EvaluationType.AUTRE;
		}
		return TYPE_KEYWORDS.entrySet()
			.stream()
			.filter(entry -> entry.getValue().matcher(description).find())
			.map(Map.Entry::getKey)
			.findFirst()
			.orElse(EvaluationType.AUTRE);
	}

	/**
	 * Un formsemestre ScoDoc vu par la sync.
	 *
	 * @param defaultDeptAcronym département configuré ({@code evalio.scodoc.dept}), utilisé si ScoDoc ne renvoie
	 *                           pas le département du formsemestre : l'API départementale ne renvoie que ceux-là
	 */
	public SourceSemester mapSemester(FormSemestreDto formsemestre, String defaultDeptAcronym) {
		int index = formsemestre.semestreId();
		String code = (index > 0) ? "S" + index : firstNonBlank(formsemestre.titre(), "S" + formsemestre.id());
		String label = (index > 0) ? "Semestre " + index : firstNonBlank(formsemestre.titreNum(), code);
		String dept = (formsemestre.departement() != null) ? formsemestre.departement().acronym() : null;
		if (formsemestre.dateDebut() == null || formsemestre.dateFin() == null) {
			throw new IllegalArgumentException("Formsemestre " + formsemestre.id() + " sans dates");
		}
		return new SourceSemester(formsemestre.id(), code, label,
				academicYear(formsemestre.anneeScolaire(), formsemestre.dateDebut()), formsemestre.dateDebut(),
				formsemestre.dateFin(), firstNonBlank(dept, defaultDeptAcronym));
	}

	/**
	 * Programme d'un semestre : UE et modules viennent du programme ScoDoc, les évaluations (que le programme ne
	 * contient pas) d'un bulletin publié du semestre.
	 * <ul>
	 * <li>{@code ues[code].ressources[code].coef} et {@code ues[code].saes[code].coef} du bulletin →
	 * {@link SourceModule#coefficientByUeCode()} (coefficient du <b>module dans l'UE</b>), complétés par les
	 * {@code ue_coefs} du programme ; un coefficient nul n'est pas repris (le module ne contribue pas à l'UE) ;</li>
	 * <li>{@code evaluations[].coef} → coefficient de l'<b>évaluation dans le module</b> ;</li>
	 * <li>{@code evaluations[].poids} → {@link SourceEvaluation#weightByUeCode()}, poids nuls compris : un poids 0
	 * exclut explicitement l'évaluation de l'UE, ce qui n'est pas la même chose qu'un poids absent.</li>
	 * </ul>
	 * Les UE « sport et culture » (type {@value #UE_TYPE_SPORT}) sont ignorées, ainsi que tout coefficient, poids
	 * ou moyenne qui y renvoie.
	 *
	 * @param anyBulletin un bulletin du semestre ; {@code null} ou non publié → pas d'évaluations
	 */
	public SourceProgramme mapProgramme(ProgrammeDto programme, @Nullable BulletinDto anyBulletin) {
		List<SourceUe> ues = new ArrayList<>();
		Map<Long, String> ueCodeById = new LinkedHashMap<>();
		for (ProgrammeUeDto ue : nullToEmpty(programme.ues())) {
			if (isSportUe(ue.type()) || ue.acronyme() == null || ue.acronyme().isBlank()) {
				continue;
			}
			String code = ue.acronyme().strip();
			ueCodeById.put(ue.id(), code);
			ues.add(new SourceUe(ue.id(), code, firstNonBlank(ue.titre(), code), ue.ects(), ues.size() + 1));
		}
		Set<String> ueCodes = new LinkedHashSet<>(ueCodeById.values());
		BulletinDto bulletin = (anyBulletin != null && anyBulletin.publie()) ? anyBulletin : null;

		Map<Long, SourceModule> modules = new LinkedHashMap<>();
		addModules(modules, programme.ressources(), ModuleKind.RESSOURCE, ueCodeById, ueCodes, bulletin);
		addModules(modules, programme.saes(), ModuleKind.SAE, ueCodeById, ueCodes, bulletin);

		List<SourceEvaluation> evaluations = new ArrayList<>();
		if (bulletin != null) {
			Set<Long> seen = new LinkedHashSet<>();
			for (ModuleBulletinDto module : bulletinModules(bulletin).values()) {
				SourceModule target = modules.get(module.id());
				if (target == null) {
					log.warn("Moduleimpl {} du bulletin absent du programme : ses évaluations sont ignorées", module.id());
					continue;
				}
				for (EvaluationBulletinDto evaluation : nullToEmpty(module.evaluations())) {
					if (seen.add(evaluation.id())) {
						mapEvaluation(evaluation, target, ueCodes).ifPresent(evaluations::add);
					}
				}
			}
		}
		return new SourceProgramme(ues, List.copyOf(modules.values()), evaluations);
	}

	// ---------------------------------------------------------------------------------------------
	// Partie 3 · Bulletin, moyennes et étudiant
	// ---------------------------------------------------------------------------------------------

	/**
	 * Bulletin d'un étudiant.
	 * <ul>
	 * <li>{@code publie == false} → bulletin vide : l'IUT n'a pas publié, rien ne doit être montré ;</li>
	 * <li>notes : chaque évaluation via {@link #mapGrade}, sur 20 ;</li>
	 * <li>moyennes : {@code semestre.notes.value} (SEMESTER, sauf si {@code block_moyenne_generale}),
	 * {@code ues[code].moyenne.value} (UE), {@code ues[code].ressources|saes[code].moyenne} (MODULE_IN_UE) et
	 * {@code ressources|saes[code].moyenne.value} quand ScoDoc la donne (MODULE) ; une moyenne non numérique
	 * (« ~ ») n'est pas reprise ;</li>
	 * <li>{@code moy}/{@code total} → {@code promoAvg}/{@code promoCount} <b>seulement si</b>
	 * {@code options.show_moypromo}, sinon {@code null} ;</li>
	 * <li>rang : semestre si {@code show_rangs}, UE si {@code show_ue_rangs}, module si {@code show_mod_rangs},
	 * sinon {@code null}.</li>
	 * </ul>
	 */
	public SourceBulletin mapBulletin(BulletinDto bulletin, LocalDate today) {
		if (!bulletin.publie()) {
			return new SourceBulletin(false, List.of(), List.of());
		}
		BulletinOptionsDto options = (bulletin.options() != null) ? bulletin.options()
				: new BulletinOptionsDto(null, null, null, null, null, null, null, null, null, null, null, null);

		Map<Long, SourceGrade> grades = new LinkedHashMap<>();
		for (ModuleBulletinDto module : bulletinModules(bulletin).values()) {
			for (EvaluationBulletinDto evaluation : nullToEmpty(module.evaluations())) {
				String value = (evaluation.note() != null) ? evaluation.note().value() : null;
				mapGrade(value, parseDate(evaluation.date()), today).ifPresent(grade -> grades.putIfAbsent(
						evaluation.id(), new SourceGrade(evaluation.id(), grade.status(), grade.score(), MAX_SCORE)));
			}
		}

		List<SourceAverage> averages = new ArrayList<>();
		semesterAverage(bulletin.semestre(), options).ifPresent(averages::add);
		for (Map.Entry<String, UeBulletinDto> entry : nullToEmpty(bulletin.ues()).entrySet()) {
			UeBulletinDto ue = entry.getValue();
			if (ue == null || isSportUe(ue.type())) {
				continue;
			}
			String ueCode = entry.getKey();
			noteAverage(AverageScope.UE, ueCode, null, ue.moyenne(), options.showMoypromo(), options.showUeRangs())
				.ifPresent(averages::add);
			for (Map.Entry<String, UeModuleCoefDto> contribution : ueContributions(ue).entrySet()) {
				String moyenne = (contribution.getValue() != null) ? contribution.getValue().moyenne() : null;
				parseDecimal(moyenne).ifPresent(value -> averages.add(new SourceAverage(AverageScope.MODULE_IN_UE,
						ueCode, contribution.getKey(), value, null, null, null)));
			}
		}
		for (Map.Entry<String, ModuleBulletinDto> entry : bulletinModules(bulletin).entrySet()) {
			noteAverage(AverageScope.MODULE, null, entry.getKey(), entry.getValue().moyenne(), options.showMoypromo(),
					options.showModRangs())
				.ifPresent(averages::add);
		}
		return new SourceBulletin(true, List.copyOf(grades.values()), averages);
	}

	/**
	 * Étudiant : <b>uniquement</b> etudid, NIP, email, prénom, nom et groupe (liste blanche RGPD). Casse normalisée
	 * (« MARTIN » → « Martin », « jean-pierre » → « Jean-Pierre »), email en minuscules ; un email ou un groupe absent
	 * devient une chaîne vide (les colonnes sont NOT NULL et rien ne doit être inventé).
	 *
	 * @throws IllegalArgumentException si l'étudiant n'a pas de NIP (impossible à relier à un compte CAS)
	 */
	public SourceStudent mapStudent(EtudiantDto etudiant, @Nullable String group) {
		if (etudiant.codeNip() == null || etudiant.codeNip().isBlank()) {
			throw new IllegalArgumentException("Étudiant " + etudiant.id() + " sans NIP");
		}
		String email = (etudiant.email() == null) ? "" : etudiant.email().strip().toLowerCase(Locale.ROOT);
		return new SourceStudent(etudiant.id(), etudiant.codeNip().strip(), email, capitalizeName(etudiant.prenom()),
				capitalizeName(etudiant.nom()), (group == null) ? "" : group.strip());
	}

	/**
	 * Groupe affiché de l'étudiant : le premier groupe nommé d'une partition nommée, dans l'ordre des partitions
	 * renvoyé par ScoDoc (la partition par défaut, sans nom, est ignorée). {@code null} s'il n'en a pas.
	 */
	public @Nullable String groupOf(EtudiantDto etudiant) {
		return nullToEmpty(etudiant.groups()).stream()
			.filter(group -> group != null && notBlank(group.partitionName()) && notBlank(group.groupName()))
			.map(GroupeDto::groupName)
			.map(String::strip)
			.findFirst()
			.orElse(null);
	}

	/** « MARTIN » → « Martin », « jean-pierre » → « Jean-Pierre », « D'ALEMBERT » → « D'Alembert ». */
	static String capitalizeName(@Nullable String name) {
		if (name == null) {
			return "";
		}
		String lower = name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.FRENCH);
		StringBuilder result = new StringBuilder(lower.length());
		boolean wordStart = true;
		for (int i = 0; i < lower.length(); i++) {
			char c = lower.charAt(i);
			result.append(wordStart ? Character.toTitleCase(c) : c);
			wordStart = c == ' ' || c == '-' || c == '\'' || c == '’';
		}
		return result.toString();
	}

	// ---------------------------------------------------------------------------------------------
	// Détails
	// ---------------------------------------------------------------------------------------------

	private void addModules(Map<Long, SourceModule> target, @Nullable List<ProgrammeModuleImplDto> moduleImpls,
			ModuleKind kind, Map<Long, String> ueCodeById, Set<String> ueCodes, @Nullable BulletinDto bulletin) {
		for (ProgrammeModuleImplDto moduleImpl : nullToEmpty(moduleImpls)) {
			if (target.containsKey(moduleImpl.id())) {
				continue;
			}
			ProgrammeModuleDto module = moduleImpl.module();
			String code = moduleCode(moduleImpl, bulletin);
			String title = firstNonBlank((module != null) ? module.titre() : null, code);

			Map<String, BigDecimal> coefficients = new LinkedHashMap<>();
			if (module != null) {
				for (ModuleUeCoefDto ueCoef : nullToEmpty(module.ueCoefs())) {
					String ueCode = ueCodeById.get(ueCoef.ueId());
					if (ueCode != null && isPositive(ueCoef.coef())) {
						coefficients.put(ueCode, ueCoef.coef());
					}
				}
			}
			if (bulletin != null) {
				// le bulletin fait foi : il reflète les coefficients effectivement appliqués au semestre
				for (Map.Entry<String, UeBulletinDto> ue : nullToEmpty(bulletin.ues()).entrySet()) {
					if (!ueCodes.contains(ue.getKey()) || ue.getValue() == null) {
						continue;
					}
					ueContributions(ue.getValue()).values()
						.stream()
						.filter(contribution -> contribution != null && contribution.id() == moduleImpl.id())
						.findFirst()
						.ifPresent(contribution -> {
							if (isPositive(contribution.coef())) {
								coefficients.put(ue.getKey(), contribution.coef());
							}
							else {
								coefficients.remove(ue.getKey());
							}
						});
				}
			}
			target.put(moduleImpl.id(),
					new SourceModule(moduleImpl.id(), code, title, kind, coefficients, target.size() + 1));
		}
	}

	/** Code du module dans le programme, sinon clé du bulletin pour le même moduleimpl, sinon « MI{id} ». */
	private static String moduleCode(ProgrammeModuleImplDto moduleImpl, @Nullable BulletinDto bulletin) {
		ProgrammeModuleDto module = moduleImpl.module();
		if (module != null && notBlank(module.code())) {
			return module.code().strip();
		}
		if (bulletin != null) {
			for (Map.Entry<String, ModuleBulletinDto> entry : bulletinModules(bulletin).entrySet()) {
				if (entry.getValue().id() == moduleImpl.id()) {
					return entry.getKey();
				}
			}
		}
		return firstNonBlank((module != null) ? module.abbrev() : null, "MI" + moduleImpl.id());
	}

	private Optional<SourceEvaluation> mapEvaluation(EvaluationBulletinDto evaluation, SourceModule module,
			Set<String> ueCodes) {
		Optional<BigDecimal> coefficient = parseDecimal(evaluation.coef()).filter(coef -> coef.signum() >= 0);
		if (coefficient.isEmpty()) {
			log.warn("Évaluation ScoDoc {} sans coefficient exploitable : ignorée", evaluation.id());
			return Optional.empty();
		}
		Map<String, BigDecimal> weights = new LinkedHashMap<>();
		nullToEmpty(evaluation.poids()).forEach((ueCode, weight) -> {
			if (ueCodes.contains(ueCode) && weight != null && weight.signum() >= 0) {
				weights.put(ueCode, weight);
			}
		});
		String title = firstNonBlank(evaluation.description(), "Évaluation " + module.code());
		return Optional.of(new SourceEvaluation(evaluation.id(), module.code(), title,
				mapType(evaluation.description()), parseDate(evaluation.date()), coefficient.get(), weights,
				evaluation.evaluationType()));
	}

	private Optional<SourceAverage> semesterAverage(@Nullable SemestreBulletinDto semestre,
			BulletinOptionsDto options) {
		if (semestre == null || semestre.notes() == null || options.blockMoyenneGenerale()) {
			return Optional.empty();
		}
		NoteDto notes = semestre.notes();
		RangDto rang = semestre.rang();
		return parseDecimal(notes.value()).map(value -> {
			BigDecimal promoAvg = options.showMoypromo() ? parseDecimal(notes.moy()).orElse(null) : null;
			Integer promoCount = null;
			if (options.showMoypromo()) {
				promoCount = (notes.total() != null) ? notes.total() : (rang != null) ? rang.total() : null;
			}
			Integer rank = (options.showRangs() && rang != null) ? parseRank(rang.value()) : null;
			return new SourceAverage(AverageScope.SEMESTER, null, null, value, promoAvg, nonNegative(promoCount), rank);
		});
	}

	private Optional<SourceAverage> noteAverage(AverageScope scope, @Nullable String ueCode,
			@Nullable String moduleCode, @Nullable NoteDto note, boolean showPromo, boolean showRank) {
		if (note == null) {
			return Optional.empty();
		}
		return parseDecimal(note.value()).map(value -> new SourceAverage(scope, ueCode, moduleCode, value,
				showPromo ? parseDecimal(note.moy()).orElse(null) : null,
				showPromo ? nonNegative(note.total()) : null,
				showRank ? parseRank(note.rang()) : null));
	}

	/** Ressources puis SAÉ du bulletin, par code. */
	private static Map<String, ModuleBulletinDto> bulletinModules(BulletinDto bulletin) {
		Map<String, ModuleBulletinDto> modules = new LinkedHashMap<>();
		nullToEmpty(bulletin.ressources()).forEach((code, module) -> {
			if (module != null) {
				modules.putIfAbsent(code, module);
			}
		});
		nullToEmpty(bulletin.saes()).forEach((code, module) -> {
			if (module != null) {
				modules.putIfAbsent(code, module);
			}
		});
		return modules;
	}

	/** Contributions des ressources puis des SAÉ à une UE, par code de module. */
	private static Map<String, UeModuleCoefDto> ueContributions(UeBulletinDto ue) {
		Map<String, UeModuleCoefDto> contributions = new LinkedHashMap<>(nullToEmpty(ue.ressources()));
		nullToEmpty(ue.saes()).forEach(contributions::putIfAbsent);
		return contributions;
	}

	/** Année universitaire « 2025-2026 » : celle de ScoDoc, sinon déduite de la date de début (rentrée en août). */
	static String academicYear(@Nullable Integer anneeScolaire, LocalDate start) {
		int first = (anneeScolaire != null) ? anneeScolaire
				: (start.getMonthValue() >= 8) ? start.getYear() : start.getYear() - 1;
		return first + "-" + (first + 1);
	}

	/** Nombre décimal ScoDoc en {@link BigDecimal} ; vide pour « ~ », « ABS », une chaîne vide... */
	static Optional<BigDecimal> parseDecimal(@Nullable String value) {
		if (value == null) {
			return Optional.empty();
		}
		String raw = value.strip();
		if (!DECIMAL.matcher(raw).matches()) {
			return Optional.empty();
		}
		try {
			return Optional.of(new BigDecimal(raw));
		}
		catch (NumberFormatException ex) {
			return Optional.empty();
		}
	}

	/** « 10 » → 10, « 3 ex » → 3 ; {@code null} si illisible ou inférieur à 1. */
	static @Nullable Integer parseRank(@Nullable String value) {
		if (value == null) {
			return null;
		}
		Matcher matcher = RANK.matcher(value);
		if (!matcher.find()) {
			return null;
		}
		try {
			int rank = Integer.parseInt(matcher.group(1));
			return (rank >= 1) ? rank : null;
		}
		catch (NumberFormatException ex) {
			return null;
		}
	}

	/**
	 * Date d'évaluation : « 2022-01-15 » (ScoDoc 9.4), « 2026-01-15T08:00:00+01:00 » (ScoDoc 9.6+, on garde le jour
	 * local de ScoDoc) ou « 15/01/2022 » ; {@code null} si absente ou illisible.
	 */
	static @Nullable LocalDate parseDate(@Nullable String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		String raw = value.strip();
		try {
			if (ISO_DATE_PREFIX.matcher(raw).find()) {
				return LocalDate.parse(raw.substring(0, 10));
			}
			return LocalDate.parse(raw, FRENCH_DATE);
		}
		catch (DateTimeParseException ex) {
			log.warn("Date d'évaluation ScoDoc illisible : ignorée");
			return null;
		}
	}

	private static Map<EvaluationType, Pattern> typeKeywords() {
		int flags = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS;
		Map<EvaluationType, Pattern> keywords = new LinkedHashMap<>();
		keywords.put(EvaluationType.SOUTENANCE, Pattern.compile("\\bsoutenances?\\b", flags));
		keywords.put(EvaluationType.PROJET, Pattern.compile("\\bprojets?\\b", flags));
		keywords.put(EvaluationType.DS, Pattern.compile("\\bDS\\d*\\b", flags));
		keywords.put(EvaluationType.TP, Pattern.compile("\\bTPs?\\d*\\b", flags));
		return keywords;
	}

	private static boolean isSportUe(@Nullable Integer type) {
		return type != null && type == UE_TYPE_SPORT;
	}

	private static boolean isPositive(@Nullable BigDecimal value) {
		return value != null && value.signum() > 0;
	}

	private static @Nullable Integer nonNegative(@Nullable Integer value) {
		return (value != null && value >= 0) ? value : null;
	}

	private static boolean notBlank(@Nullable String value) {
		return value != null && !value.isBlank();
	}

	private static String firstNonBlank(@Nullable String value, String fallback) {
		return notBlank(value) ? value.strip() : fallback;
	}

	private static <T> List<T> nullToEmpty(@Nullable List<T> list) {
		return (list == null) ? List.of() : list;
	}

	private static <K, V> Map<K, V> nullToEmpty(@Nullable Map<K, V> map) {
		return (map == null) ? Map.of() : map;
	}

}
