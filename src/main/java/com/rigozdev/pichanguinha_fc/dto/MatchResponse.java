package com.rigozdev.pichanguinha_fc.dto;

import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import java.time.Instant;
import java.util.List;

public record MatchResponse(
		Long id,
		String competitionCode,
		String competitionName,
		Integer matchday,
		MatchStatus status,
		Integer minute,
		TeamResponse homeTeam,
		TeamResponse awayTeam,
		Integer homeScore,
		Integer awayScore,
		Integer halfTimeHomeScore,
		Integer halfTimeAwayScore,
		Instant utcDate,
		Instant lastSyncedAt,
		List<MatchStatisticResponse> statistics
) {}
