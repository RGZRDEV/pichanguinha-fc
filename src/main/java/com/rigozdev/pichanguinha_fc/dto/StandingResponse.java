package com.rigozdev.pichanguinha_fc.dto;

import com.rigozdev.pichanguinha_fc.entity.StandingZone;
import java.time.Instant;

public record StandingResponse(
		int position,
		String groupName,
		int groupOrder,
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
		StandingZone zoneCode,
		String zoneLabel,
		Instant updatedAt
) {}
