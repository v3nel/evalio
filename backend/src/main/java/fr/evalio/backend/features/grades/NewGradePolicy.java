package fr.evalio.backend.features.grades;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import fr.evalio.backend.features.user.AppUserRepository;
import org.springframework.stereotype.Component;

/**
 * Règle « nouvelle note » ({@code isNew}), partagée par le détail d'un module (issue 21) et les notes récentes du
 * tableau de bord (issue 23) : une note est nouvelle si Evalio l'a vue pour la première fois
 * ({@code grade.first_seen_at}) <strong>après la connexion précédente</strong> de l'étudiant
 * ({@code app_user.previous_login_at}). À la toute première connexion il n'y a pas de connexion précédente : on prend
 * les {@link #FIRST_LOGIN_WINDOW 7 derniers jours} de l'horloge injectée.
 *
 * <p>
 * Seules {@code NOTE} et {@code ABS} (notes publiées) peuvent être nouvelles ; {@code ABJ}, {@code DISP} et
 * {@code ATT} ne le sont jamais. Limite connue : {@code first_seen_at} n'est jamais réécrit, donc une évaluation vue
 * {@code ATT} puis publiée plus tard n'est pas « nouvelle » au moment de sa publication.
 */
@Component
public class NewGradePolicy {

	/** Fenêtre utilisée quand l'étudiant n'a pas de connexion précédente. */
	public static final Duration FIRST_LOGIN_WINDOW = Duration.ofDays(7);

	private final AppUserRepository users;

	private final Clock clock;

	public NewGradePolicy(AppUserRepository users, Clock clock) {
		this.users = users;
		this.clock = clock;
	}

	/** L'instant au-delà duquel une note est nouvelle pour cet étudiant (une requête : à calculer une fois par appel). */
	public Instant since(UUID studentId) {
		return since(previousLogin(studentId).orElse(null));
	}

	/** Connexion précédente de l'étudiant ; vide à la première connexion (une requête). */
	public Optional<Instant> previousLogin(UUID studentId) {
		return users.findPreviousLoginAtByStudentId(studentId);
	}

	/** Comme {@link #since(UUID)} pour une connexion précédente déjà lue ({@code null} : première connexion). */
	public Instant since(Instant previousLoginAt) {
		return previousLoginAt != null ? previousLoginAt : Instant.now(clock).minus(FIRST_LOGIN_WINDOW);
	}

	/** Vrai si la note est publiée (NOTE ou ABS) et vue pour la première fois strictement après {@code since}. */
	public static boolean isNew(GradeStatus status, Instant firstSeenAt, Instant since) {
		return isPublished(status) && firstSeenAt != null && firstSeenAt.isAfter(since);
	}

	/** NOTE et ABS sont les statuts pour lesquels {@code publishedAt} est renseigné. */
	public static boolean isPublished(GradeStatus status) {
		return status == GradeStatus.NOTE || status == GradeStatus.ABS;
	}

}
