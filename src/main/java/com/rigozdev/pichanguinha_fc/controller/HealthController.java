package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.client.ProviderRegistry;
import com.rigozdev.pichanguinha_fc.service.AdaptivePollingScheduler;
import com.rigozdev.pichanguinha_fc.service.LiveStreamService;
import com.rigozdev.pichanguinha_fc.service.QueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/health")
@Tag(name = "Health", description = "Estado del servicio, versión desplegada y métricas operativas básicas")
public class HealthController {

	private final ProviderRegistry providerRegistry;
	private final QueryService queryService;
	private final LiveStreamService liveStreamService;
	private final AdaptivePollingScheduler pollingScheduler;
	private final String appVersion;

	public HealthController(
			ProviderRegistry providerRegistry,
			QueryService queryService,
			LiveStreamService liveStreamService,
			AdaptivePollingScheduler pollingScheduler,
			ObjectProvider<BuildProperties> buildPropertiesProvider
	) {
		this.providerRegistry = providerRegistry;
		this.queryService = queryService;
		this.liveStreamService = liveStreamService;
		this.pollingScheduler = pollingScheduler;
		BuildProperties props = buildPropertiesProvider.getIfAvailable();
		this.appVersion = (props != null && props.getVersion() != null) ? props.getVersion() : "dev";
	}

	@GetMapping
	@Operation(
			summary = "Consultar estado de salud del backend",
			description = """
					**Finalidad:** healthcheck operativo usado por Docker, Railway y el desarrollador para verificar que el backend está arriba y saber qué proveedor de fútbol está leyendo.
					**Qué devuelve:** estado `UP`, versión desplegada, proveedor activo (`api-football`, `espn`, `football-data` o `simulated`), cantidad de partidos en vivo actuales, conexiones SSE abiertas y telemetría del scheduler adaptativo.
					"""
	)
	@ApiResponse(responseCode = "200", description = "Servicio operativo")
	public Map<String, Object> health() {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("status", "UP");
		body.put("version", appVersion);
		body.put("provider", providerRegistry.activeProvider().providerName());
		body.put("simulatedMode", providerRegistry.isSimulatedMode());
		body.put("liveMatches", queryService.countLiveMatches());
		body.put("sseClients", liveStreamService.activeConnections());
		body.put("polling", pollingScheduler.getStatus());
		body.put("timestamp", Instant.now());
		return body;
	}
}
