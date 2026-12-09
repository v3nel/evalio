package fr.evalio.backend.common.openapi;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

/**
 * À poser sur un contrôleur dont les routes exigent une session et un rôle ({@code /api/me/**},
 * {@code /api/admin/**}) : documente sur chacune les erreurs ProblemDetail 401 (non connecté) et 403 (rôle ou compte
 * étudiant manquant, CSRF), définies une fois pour toutes dans {@code OpenApiConfig}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@ApiResponses({
		@ApiResponse(responseCode = "401", ref = "Unauthorized"),
		@ApiResponse(responseCode = "403", ref = "Forbidden") })
public @interface ProtectedApi {
}
