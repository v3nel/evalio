package fr.evalio.backend.features.sync.source;

import java.util.List;

/** Le programme d'un semestre : UE, modules (avec leurs coefficients) et évaluations (avec leurs poids). */
public record SourceProgramme(
		List<SourceUe> ues,
		List<SourceModule> modules,
		List<SourceEvaluation> evaluations) {

	public SourceProgramme {
		ues = List.copyOf(ues);
		modules = List.copyOf(modules);
		evaluations = List.copyOf(evaluations);
	}

}
