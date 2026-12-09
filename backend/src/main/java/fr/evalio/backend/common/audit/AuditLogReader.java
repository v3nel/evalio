package fr.evalio.backend.common.audit;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lecture paginée de {@code audit_log} pour les admins, du plus récent au plus ancien. SQL direct, comme
 * {@link AuditLogger} (pas d'entité JPA pour un journal en écriture seule côté métier).
 */
@Component
public class AuditLogReader {

	private final JdbcClient jdbc;

	private final JsonMapper jsonMapper;

	public AuditLogReader(JdbcClient jdbc, JsonMapper jsonMapper) {
		this.jdbc = jdbc;
		this.jsonMapper = jsonMapper;
	}

	/** Le tri demandé est ignoré : toujours {@code at} décroissant (index {@code idx_audit_log_at}). */
	public Page<AuditLogEntry> page(Pageable pageable) {
		long total = jdbc.sql("select count(*) from audit_log").query(Long.class).single();
		List<AuditLogEntry> content = jdbc.sql("""
				select id, at, actor_user_id, action, target, details::text as details
				from audit_log
				order by at desc, id desc
				limit :limit offset :offset
				""")
			.param("limit", pageable.getPageSize())
			.param("offset", pageable.getOffset())
			.query((rs, rowNum) -> {
				String details = rs.getString("details");
				return new AuditLogEntry(
						rs.getObject("id", UUID.class),
						rs.getObject("at", Timestamp.class).toInstant(),
						rs.getObject("actor_user_id", UUID.class),
						rs.getString("action"),
						rs.getString("target"),
						(details == null) ? null : jsonMapper.readTree(details));
			})
			.list();
		return new PageImpl<>(content, pageable, total);
	}

}
