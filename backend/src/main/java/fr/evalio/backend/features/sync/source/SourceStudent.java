package fr.evalio.backend.features.sync.source;

import java.util.Objects;

/**
 * Un étudiant inscrit à un semestre : identité minimale (RGPD), rien d'autre.
 *
 * @param externalId id côté source (etudid pour ScoDoc)
 * @param nip        numéro d'étudiant
 * @param group      groupe de l'étudiant dans le semestre
 */
public record SourceStudent(
		long externalId,
		String nip,
		String email,
		String firstName,
		String lastName,
		String group) {

	public SourceStudent {
		Objects.requireNonNull(nip, "nip");
		Objects.requireNonNull(email, "email");
		Objects.requireNonNull(firstName, "firstName");
		Objects.requireNonNull(lastName, "lastName");
		Objects.requireNonNull(group, "group");
	}

	/** Jamais de donnée personnelle dans les logs : seul l'id côté source sort. */
	@Override
	public String toString() {
		return "SourceStudent[externalId=" + externalId + "]";
	}

}
