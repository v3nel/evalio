package fr.evalio.backend.features.retention;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Résultat d'une purge RGPD : uniquement le libellé de l'année et des compteurs, aucune donnée personnelle.
 *
 * @param academicYear libellé de l'année universitaire (« 2026-2027 »)
 * @param dryRun {@code true} : rien n'a été supprimé, {@code deleted} indique ce qu'une vraie purge supprimerait
 * @param deleted nombre de lignes supprimées (ou à supprimer en dry-run) par table, dans l'ordre de
 * {@link RetentionRepository#COUNTER_KEYS}. Les clés sont les noms de table, plus {@code app_user_unlinked} (comptes
 * sans étudiant inactifs, voir {@link RetentionService}), déjà exclus de {@code app_user}.
 */
public record PurgeReport(String academicYear, boolean dryRun, Map<String, Long> deleted) {

	public PurgeReport {
		Objects.requireNonNull(academicYear, "academicYear");
		deleted = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(deleted, "deleted")));
	}

	/** Total de lignes supprimées (ou à supprimer), toutes tables confondues. */
	public long total() {
		return deleted.values().stream().mapToLong(Long::longValue).sum();
	}

}
