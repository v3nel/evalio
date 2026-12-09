package fr.evalio.backend.features.sync.source;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;

import fr.evalio.backend.features.catalog.ModuleKind;

/**
 * Une ressource ou une SAÉ d'un semestre.
 *
 * @param externalId           id côté source (moduleimpl_id pour ScoDoc)
 * @param code                 code du module, par exemple « R1.01 » ; sert de clé pour les évaluations
 * @param coefficientByUeCode  coefficient du module dans chaque UE à laquelle il contribue, indexé par code d'UE
 * @param position             ordre d'affichage dans le semestre (ressources puis SAÉ)
 */
public record SourceModule(
		long externalId,
		String code,
		String title,
		ModuleKind kind,
		Map<String, BigDecimal> coefficientByUeCode,
		int position) {

	public SourceModule {
		Objects.requireNonNull(code, "code");
		Objects.requireNonNull(title, "title");
		Objects.requireNonNull(kind, "kind");
		coefficientByUeCode = Map.copyOf(coefficientByUeCode);
	}

}
