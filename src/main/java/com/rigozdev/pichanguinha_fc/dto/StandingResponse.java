package com.rigozdev.pichanguinha_fc.dto;

import java.time.Instant;

public record StandingResponse(
		int position,
		TeamResponse team,
		int playedGames,
		int won,
		int draw,
		int lost,
		int points,
		int goalsFor,
		int goalsAgainst,
		int goalDifference,
		String form,
		Instant updatedAt
) {}
