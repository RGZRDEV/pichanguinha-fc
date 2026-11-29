package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.dto.SyncSummaryResponse;
import com.rigozdev.pichanguinha_fc.service.SyncService;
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
public class AdminSyncController {

	private final SyncService syncService;

	public AdminSyncController(SyncService syncService) {
		this.syncService = syncService;
	}

	@PostMapping("/sync/competitions/{code}")
	public SyncSummaryResponse syncCompetition(
			@PathVariable @Pattern(regexp = "^[A-Za-z0-9_-]{2,16}$") String code
	) {
		return syncService.syncCompetition(code);
	}

	@PostMapping("/sync/live")
	public SyncSummaryResponse syncLive() {
		return syncService.syncLiveMatches();
	}

	@PostMapping("/simulator/tick")
	public SyncSummaryResponse simulatorTick(
			@RequestParam(defaultValue = "true") boolean forceGoal
	) {
		return syncService.triggerSimulatorTick(forceGoal);
	}
}
