package fr.evalio.backend.features.user.dto;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Profil de l'étudiant connecté, renvoyé par {@code GET /api/me}. Miroir exact de l'interface {@code StudentProfile}
 * de {@code packages/shared/src/types.ts} (mêmes noms, mêmes types ; vérifié par {@code StudentProfileDtoTest}).
 *
 * <p>
 * Données personnelles limitées à ce que l'écran Profil affiche. Aucun identifiant ScoDoc : {@code currentSemesterId}
 * est l'uuid Evalio du semestre.
 *
 * @param firstName prénom (ScoDoc)
 * @param lastName nom (ScoDoc)
 * @param email e-mail institutionnel (ScoDoc)
 * @param nip numéro étudiant (ScoDoc)
 * @param formation formation du département synchronisé ({@code evalio.institution.formation})
 * @param group groupe de l'étudiant dans le semestre courant ({@code enrollment.group_label}) ; {@code null} seulement
 * si l'étudiant n'a aucune inscription
 * @param campus établissement ({@code evalio.institution.campus})
 * @param currentSemesterId semestre qui contient la date du jour, sinon le plus récent ; {@code null} seulement si
 * l'étudiant n'a aucune inscription
 */
@Schema(name = "StudentProfile")
public record StudentProfileDto(
		String firstName,
		String lastName,
		String email,
		String nip,
		String formation,
		@Nullable String group,
		String campus,
		@Nullable UUID currentSemesterId) {
}
