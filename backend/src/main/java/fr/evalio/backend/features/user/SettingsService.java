package fr.evalio.backend.features.user;

import java.util.UUID;

import fr.evalio.backend.features.user.dto.SettingsPatch;
import fr.evalio.backend.features.user.dto.UserSettingsDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Réglages du compte connecté. Rattachés à {@code app_user} (identifiant {@code userId} du principal) et non à
 * {@code student} : un thème sombre est une préférence de la personne connectée, qu'elle ait ou non une fiche étudiante
 * (admin sans fiche), et la purge annuelle des étudiants ne doit pas la réinitialiser. La ligne est créée à la
 * première lecture (aucune ligne n'est écrite au login).
 *
 * <p>
 * {@code notifyOnNewGrade} est seulement stocké : aucune notification n'est envoyée en V1.
 */
@Service
public class SettingsService {

	private final UserSettingsRepository settings;

	public SettingsService(UserSettingsRepository settings) {
		this.settings = settings;
	}

	/** Renvoie les réglages ; crée la ligne avec les défauts (system, false) si elle n'existe pas. */
	@Transactional
	public UserSettingsDto get(UUID userId) {
		UserSettings current = settings.findById(userId).orElseGet(() -> createDefaults(userId));
		return UserSettingsDto.from(current);
	}

	/**
	 * Réglages en lecture seule : les défauts (system, false) si la ligne n'existe pas encore, <strong>sans</strong> la
	 * créer. Pour les appelants transactionnels en lecture seule (export RGPD) qui ne doivent rien écrire.
	 */
	@Transactional(readOnly = true)
	public UserSettingsDto find(UUID userId) {
		return UserSettingsDto.from(settings.findById(userId).orElseGet(() -> new UserSettings(userId)));
	}

	/** Modifie seulement les champs non null du patch ; renvoie l'objet complet. */
	@Transactional
	public UserSettingsDto patch(UUID userId, SettingsPatch patch) {
		UserSettings current = settings.findByIdForUpdate(userId).orElseGet(() -> {
			settings.insertDefaultsIfAbsent(userId);
			return settings.findByIdForUpdate(userId).orElseThrow();
		});
		if (patch.theme() != null) {
			current.setTheme(patch.theme());
		}
		if (patch.notifyOnNewGrade() != null) {
			current.setNotifyOnNewGrade(patch.notifyOnNewGrade());
		}
		return UserSettingsDto.from(current);
	}

	private UserSettings createDefaults(UUID userId) {
		settings.insertDefaultsIfAbsent(userId);
		// Nouvelle instruction SQL : voit la ligne insérée ici, ou celle qu'une transaction concurrente vient de valider.
		return settings.findById(userId).orElseThrow();
	}

}
