package fr.evalio.backend.features.sync;

import java.util.List;

import fr.evalio.backend.features.sync.source.SourceBulletin;
import fr.evalio.backend.features.sync.source.SourceProgramme;
import fr.evalio.backend.features.sync.source.SourceSemester;
import fr.evalio.backend.features.sync.source.SourceStudent;

/**
 * Source des notes consommée par la synchronisation.
 *
 * <p>Ne renvoie que des objets du domaine Evalio ({@code features.sync.source}) : aucune classe propre à ScoDoc ne
 * doit apparaître ici. Une seule implémentation existe à la fois, choisie par la propriété
 * {@code evalio.grades-source} ({@code mock} en dev et en test, {@code scodoc} en prod).
 */
public interface GradesSource {

	/** Semestres en cours côté source. */
	List<SourceSemester> currentSemesters();

	/** UE, modules, évaluations, coefficients et poids d'un semestre. */
	SourceProgramme programme(SourceSemester semester);

	/** Étudiants inscrits (état I) à un semestre. */
	List<SourceStudent> students(SourceSemester semester);

	/** Notes et moyennes officielles d'un étudiant pour un semestre. */
	SourceBulletin bulletin(SourceSemester semester, SourceStudent student);

}
