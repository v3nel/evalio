package fr.evalio.backend.features.sync;

/**
 * Ce qu'a changé l'écriture d'un bulletin ({@link SyncWriter#upsertStudentBulletin}).
 *
 * @param published      {@code false} : bulletin non publié, notes et moyennes laissées telles quelles
 * @param gradesUpserted notes insérées ou modifiées
 * @param gradesDeleted  notes supprimées car absentes du bulletin
 * @param gradesSkipped  notes ignorées car leur évaluation est inconnue du référentiel
 */
public record BulletinWriteResult(boolean published, int gradesUpserted, int gradesDeleted, int gradesSkipped) {

	static BulletinWriteResult unpublished() {
		return new BulletinWriteResult(false, 0, 0, 0);
	}

}
