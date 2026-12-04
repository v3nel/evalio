package fr.evalio.backend.features.catalog;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Ressource ou SAÉ d'un semestre (moduleimpl ScoDoc). Attention : ce nom masque {@code java.lang.Module} ;
 * hors de ce package, importer explicitement {@code fr.evalio.backend.features.catalog.Module}.
 */
@Entity
@Table(name = "module")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Module {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "semester_id", nullable = false)
	private Semester semester;

	@Column(name = "scodoc_moduleimpl_id", nullable = false)
	private long scodocModuleimplId;

	@Column(name = "code", nullable = false)
	private String code;

	@Column(name = "title", nullable = false)
	private String title;

	@Enumerated(EnumType.STRING)
	@Column(name = "kind", nullable = false)
	private ModuleKind kind;

	@Column(name = "position")
	private Integer position;

	public Module(Semester semester, long scodocModuleimplId, String code, String title, ModuleKind kind,
			Integer position) {
		this.semester = semester;
		this.scodocModuleimplId = scodocModuleimplId;
		this.code = code;
		this.title = title;
		this.kind = kind;
		this.position = position;
	}

}
