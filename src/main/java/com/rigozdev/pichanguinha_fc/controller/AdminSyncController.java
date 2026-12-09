package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.config.OpenApiConfig;
import com.rigozdev.pichanguinha_fc.dto.SyncSummaryResponse;
import com.rigozdev.pichanguinha_fc.service.SyncService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@Validated
@Tag(name = "Admin", description = "Operaciones administrativas de sincronización y simulación protegidas con X-API-Key o Bearer JWT (rol ADMIN)")
@SecurityRequirements({
		@SecurityRequirement(name = OpenApiConfig.ADMIN_API_KEY_SCHEME),
		@SecurityRequirement(name = OpenApiConfig.BEARER_JWT_SCHEME)
})
public class AdminSyncController {

	private final SyncService syncService;

	public AdminSyncController(SyncService syncService) {
		this.syncService = syncService;
	}

	@PostMapping("/sync/competitions/{code}")
	@Operation(
			summary = "Sincronizar competición completa",
			description = "Consulta el proveedor activo (`api-football`, `espn`, `football-data` o `simulated`) para actualizar competición, temporada, partidos y tabla de posiciones en PostgreSQL."
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Sincronización ejecutada"),
			@ApiResponse(responseCode = "400", description = "Código de competición inválido"),
			@ApiResponse(responseCode = "401", description = "Credenciales ausentes o inválidas (`X-API-Key` o Bearer JWT)"),
			@ApiResponse(responseCode = "403", description = "Acceso denegado: el Bearer JWT no tiene rol `ADMIN`"),
			@ApiResponse(responseCode = "404", description = "Competición no soportada por el proveedor"),
			@ApiResponse(responseCode = "502", description = "Error al consultar proveedor externo")
	})
	public SyncSummaryResponse syncCompetition(
			@Parameter(description = "Código de competición a sincronizar", example = "CHI")
			@PathVariable @Pattern(regexp = "^[A-Za-z0-9_-]{2,16}$") String code
	) {
		return syncService.syncCompetition(code);
	}

	@PostMapping("/sync/live")
	@Operation(
			summary = "Sincronizar partidos en vivo",
			description = "Actualiza los partidos en juego de todas las competiciones seguidas y publica eventos SSE cuando detecta cambios."
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Sincronización en vivo ejecutada"),
			@ApiResponse(responseCode = "401", description = "Credenciales ausentes o inválidas"),
			@ApiResponse(responseCode = "403", description = "Acceso denegado: requiere rol `ADMIN`"),
			@ApiResponse(responseCode = "502", description = "Error al consultar proveedor externo")
	})
	public SyncSummaryResponse syncLive() {
		return syncService.syncLiveMatches();
	}

	@PostMapping("/simulator/tick")
	@Operation(
			summary = "Disparar tick del simulador en vivo",
			description = "Avanza los partidos del proveedor simulado (solo en modo `simulated`), persiste los cambios en PostgreSQL y emite eventos SSE inmediatos."
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Tick ejecutado"),
			@ApiResponse(responseCode = "400", description = "El backend no se encuentra en modo simulado"),
			@ApiResponse(responseCode = "401", description = "Credenciales ausentes o inválidas"),
			@ApiResponse(responseCode = "403", description = "Acceso denegado: requiere rol `ADMIN`")
	})
	public SyncSummaryResponse simulatorTick(
			@Parameter(description = "Si es true, fuerza al menos un gol en un partido activo")
			@RequestParam(defaultValue = "true") boolean forceGoal
	) {
		return syncService.triggerSimulatorTick(forceGoal);
	}
}
