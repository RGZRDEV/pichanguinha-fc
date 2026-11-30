package com.rigozdev.pichanguinha_fc.dto;

import java.time.Instant;
import java.util.List;

public record CompetitionLeadersResponse(
		String competitionCode,
		String competitionName,
		List<PlayerLeader> topScorers,
		List<PlayerLeader> topAssists,
		Instant fetchedAt
) {
	public record PlayerLeader(
			int rank,
			String playerName,
			String teamName,
			String teamCrestUrl,
			int appearances,
			int goals,
			int assists,
			int value
	) {}
}
