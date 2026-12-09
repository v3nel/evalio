package fr.evalio.backend.features.sync.source;

import java.util.List;

/**
 * Le bulletin d'un étudiant pour un semestre.
 *
 * @param published {@code false} si la source n'a pas (encore) publié le bulletin : la sync ne doit alors rien
 *                  montrer à l'étudiant
 * @param grades    notes aux évaluations (une évaluation sans note saisie peut être absente)
 * @param averages  moyennes officielles (semestre, UE, modules)
 */
public record SourceBulletin(
		boolean published,
		List<SourceGrade> grades,
		List<SourceAverage> averages) {

	public SourceBulletin {
		grades = List.copyOf(grades);
		averages = List.copyOf(averages);
	}

}
