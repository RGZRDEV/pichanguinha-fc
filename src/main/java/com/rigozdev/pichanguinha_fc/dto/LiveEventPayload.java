package com.rigozdev.pichanguinha_fc.dto;

import java.time.Instant;
import java.util.List;

public record LiveEventPayload(
		String eventType,
		String competitionCode,
		Instant timestamp,
		MatchResponse match,
		List<StandingResponse> standings
) {}
