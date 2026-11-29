package com.rigozdev.pichanguinha_fc.dto;

public record MatchStatisticResponse(
		Long teamId,
		String teamShortName,
		Integer possessionPct,
		Integer shotsTotal,
		Integer shotsOnTarget,
		Integer corners,
		Integer fouls,
		Integer yellowCards,
		Integer redCards
) {}
