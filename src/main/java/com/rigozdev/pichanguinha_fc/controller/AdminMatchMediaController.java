package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.config.OpenApiConfig;
import com.rigozdev.pichanguinha_fc.dto.AdminMatchBroadcastRequest;
import com.rigozdev.pichanguinha_fc.dto.AdminMatchMediaRequest;
import com.rigozdev.pichanguinha_fc.dto.MatchBroadcastResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchHighlightsResponse;
import com.rigozdev.pichanguinha_fc.exception.ResourceNotFoundException;
import com.rigozdev.pichanguinha_fc.service.BroadcastCatalogService;
import com.rigozdev.pichanguinha_fc.service.YouTubeHighlightsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin/matches")
@Tag(
		name = "Admin Media & Broadcasts",
		description = "Curación administrativa de videos resumen de YouTube y canales de transmisión por partido (Chile / LATAM)"
)
@SecurityRequirements({
		@SecurityRequirement(name = OpenApiConfig.ADMIN_API_KEY_SCHEME),
		@SecurityRequirement(name = OpenApiConfig.BEARER_JWT_SCHEME)
})
public class AdminMatchMediaController {

	private final YouTubeHighlightsService highlightsService;
	private final BroadcastCatalogService broadcastCatalogService;

	public AdminMatchMediaController(
			YouTubeHighlightsService highlightsService,
			BroadcastCatalogService broadcastCatalogService
	) {
		this.highlightsService = highlightsService;
		this.broadcastCatalogService = broadcastCatalogService;
	}

	@PutMapping("/{id}/media")
	@Operation(
			summary = "Fijar manualmente resumen en YouTube para un partido",
			description = """
					**Finalidad:** asociar o corregir manualmente el video resumen oficial de YouTube para un partido en `match_media_cache` (fuente `ADMIN_CURATED`).
					**Seguridad:** requiere `X-API-Key` o Bearer JWT con rol `ADMIN`.
					"""
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Resumen guardado en caché"),
			@ApiResponse(responseCode = "400", description = "URL o ID de YouTube inválido"),
			@ApiResponse(responseCode = "401", description = "No autenticado"),
			@ApiResponse(responseCode = "403", description = "Se requiere rol ADMIN"),
			@ApiResponse(responseCode = "404", description = "Partido no encontrado")
	})
	public MatchHighlightsResponse saveMatchMedia(
			@Parameter(description = "ID interno del partido", example = "266")
			@PathVariable Long id,
			@Valid @RequestBody AdminMatchMediaRequest request
	) {
		try {
			return highlightsService.curateHighlight(id, request);
		} catch (IllegalArgumentException ex) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
		}
	}

	@DeleteMapping("/{id}/media")
	@Operation(
			summary = "Limpiar resumen en caché de un partido",
			description = "Elimina el video curado o en caché para permitir una nueva resolución automática en la próxima consulta."
	)
	@ApiResponses({
			@ApiResponse(responseCode = "204", description = "Caché limpiada"),
			@ApiResponse(responseCode = "401", description = "No autenticado"),
			@ApiResponse(responseCode = "403", description = "Se requiere rol ADMIN")
	})
	public ResponseEntity<Void> deleteMatchMedia(@PathVariable Long id) {
		highlightsService.clearHighlight(id);
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/{id}/broadcast")
	@Operation(
			summary = "Configurar override de canales de transmisión para un partido",
			description = """
					**Finalidad:** definir señales exactas de TV/streaming en Chile (`CL`) o Latinoamérica (`LATAM`) para un partido puntual (por ejemplo TV abierta por Mega/CHV o partido exclusivo de DSports).
					"""
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Override guardado"),
			@ApiResponse(responseCode = "400", description = "Payload inválido"),
			@ApiResponse(responseCode = "401", description = "No autenticado"),
			@ApiResponse(responseCode = "403", description = "Se requiere rol ADMIN"),
			@ApiResponse(responseCode = "404", description = "Partido no encontrado")
	})
	public MatchBroadcastResponse saveMatchBroadcast(
			@Parameter(description = "ID interno del partido", example = "266")
			@PathVariable Long id,
			@Valid @RequestBody AdminMatchBroadcastRequest request
	) {
		try {
			return broadcastCatalogService.saveOverride(id, request);
		} catch (ResourceNotFoundException ex) {
			throw ex;
		}
	}

	@DeleteMapping("/{id}/broadcast")
	@Operation(
			summary = "Restaurar canales por defecto del torneo",
			description = "Elimina el override manual de transmisión para volver al catálogo por defecto de la competición."
	)
	@ApiResponses({
			@ApiResponse(responseCode = "204", description = "Override eliminado"),
			@ApiResponse(responseCode = "401", description = "No autenticado"),
			@ApiResponse(responseCode = "403", description = "Se requiere rol ADMIN")
	})
	public ResponseEntity<Void> deleteMatchBroadcast(@PathVariable Long id) {
		broadcastCatalogService.deleteOverride(id);
		return ResponseEntity.noContent().build();
	}
}
