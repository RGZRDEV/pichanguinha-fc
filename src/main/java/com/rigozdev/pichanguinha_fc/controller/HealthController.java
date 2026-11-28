package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.client.ProviderRegistry;
import com.rigozdev.pichanguinha_fc.service.LiveStreamService;
import com.rigozdev.pichanguinha_fc.service.QueryService;
import java.time.Instant;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

	private final ProviderRegistry providerRegistry;
	private final QueryService queryService;
	private final LiveStreamService liveStreamService;

	public HealthController(
			ProviderRegistry providerRegistry,
			QueryService queryService,
			LiveStreamService liveStreamService
	) {
		this.providerRegistry = providerRegistry;
		this.queryService = queryService;
		this.liveStreamService = liveStreamService;
	}

	@GetMapping
	public Map<String, Object> health() {
		return Map.of(
				"status", "UP",
				"provider", providerRegistry.activeProvider().providerName(),
				"simulatedMode", providerRegistry.isSimulatedMode(),
				"liveMatches", queryService.countLiveMatches(),
				"sseClients", liveStreamService.activeConnections(),
				"timestamp", Instant.now()
		);
	}
}
