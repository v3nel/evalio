package fr.evalio.backend.features.admin;

import fr.evalio.backend.common.audit.AuditLogEntry;
import fr.evalio.backend.common.audit.AuditLogReader;
import fr.evalio.backend.common.dto.PageResponse;
import fr.evalio.backend.common.openapi.ProtectedApi;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Consultation du journal d'audit ({@code audit_log}), du plus récent au plus ancien. */
@RestController
@RequestMapping("/api/admin/audit")
@Tag(name = "Administration")
@ProtectedApi
@PreAuthorize("hasRole('ADMIN')")
public class AdminAuditController {

	private final AuditLogReader reader;

	public AdminAuditController(AuditLogReader reader) {
		this.reader = reader;
	}

	/** {@code ?page=0&size=20} (100 au plus) ; le tri demandé est ignoré : toujours le plus récent d'abord. */
	@GetMapping
	@Operation(operationId = "listAuditLog", summary = "Journal d'audit")
	@ApiResponse(responseCode = "200", description = "OK")
	public PageResponse<AuditLogEntry> audit(@ParameterObject @PageableDefault(size = 20) Pageable pageable) {
		return PageResponse.of(reader.page(pageable));
	}

}
