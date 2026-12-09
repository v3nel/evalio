package fr.evalio.backend.features.grades;

import fr.evalio.backend.features.catalog.Evaluation;

/** Une évaluation et la note de l'étudiant ({@code grade} null si elle n'est pas encore connue d'Evalio). */
public record EvaluationWithGrade(Evaluation evaluation, Grade grade) {
}
