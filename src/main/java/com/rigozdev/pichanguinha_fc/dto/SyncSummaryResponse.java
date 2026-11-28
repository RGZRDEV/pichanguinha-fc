package com.rigozdev.pichanguinha_fc.dto;

import java.time.Instant;

public record SyncSummaryResponse(
		String provider,
		String competitionCode,
		int matchesUpserted,
		int matchesChanged,
		int standingsChanged,
		Instant syncedAt
) {}
