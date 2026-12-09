package fr.evalio.backend.features.user;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "user_settings")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserSettings {

	@Id
	@Column(name = "user_id")
	private UUID userId;

	@Column(name = "theme", nullable = false)
	private Theme theme = Theme.SYSTEM;

	/** Opt-in (RGPD) : false par défaut. */
	@Column(name = "notify_on_new_grade", nullable = false)
	private boolean notifyOnNewGrade;

	public UserSettings(UUID userId) {
		this.userId = userId;
	}

}
