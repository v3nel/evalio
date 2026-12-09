package fr.evalio.backend.features.user;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Compte applicatif issu du CAS. Nommé {@code app_user} car {@code user} est réservé en PostgreSQL. Le lien vers
 * l'étudiant est un simple identifiant : le principal de session n'a pas à charger la fiche étudiante.
 */
@Entity
@Table(name = "app_user")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AppUser {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "cas_uid", nullable = false, unique = true)
	private String casUid;

	/** Null pour un admin sans fiche étudiante. */
	@Column(name = "student_id", unique = true)
	private UUID studentId;

	@Enumerated(EnumType.STRING)
	@Column(name = "role", nullable = false)
	private Role role;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "last_login_at", nullable = false)
	private Instant lastLoginAt;

	/** Null à la première connexion. */
	@Column(name = "previous_login_at")
	private Instant previousLoginAt;

	public AppUser(String casUid, UUID studentId, Role role, Instant now) {
		this.casUid = casUid;
		this.studentId = studentId;
		this.role = role;
		this.createdAt = now;
		this.lastLoginAt = now;
	}

	/** Enregistre une connexion : la précédente devient {@code previousLoginAt}. */
	public void recordLogin(Instant now) {
		this.previousLoginAt = this.lastLoginAt;
		this.lastLoginAt = now;
	}

	public void linkStudent(UUID studentId) {
		this.studentId = studentId;
	}

	public void changeRole(Role role) {
		this.role = role;
	}

	@Override
	public String toString() {
		return "AppUser[" + id + ", " + role + "]";
	}

}
