package com.rigozdev.pichanguinha_fc.client;

import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.entity.StandingZone;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ExternalFootballModels {

	private ExternalFootballModels() {}

	public record ExternalCompetition(
			String externalId,
			String code,
			String name,
			String areaName,
			String emblemUrl,
			ExternalSeason currentSeason
	) {}

	public record ExternalSeason(
			String externalId,
			LocalDate startDate,
			LocalDate endDate,
			Integer currentMatchday
	) {}

	public record ExternalTeam(
			String externalId,
			String name,
			String shortName,
			String tla,
			String crestUrl
	) {}

	public record ExternalMatchStat(
			String teamExternalId,
			Integer possessionPct,
			Integer shotsTotal,
			Integer shotsOnTarget,
			Integer corners,
			Integer fouls,
			Integer yellowCards,
			Integer redCards
	) {}

	public record ExternalMatch(
			String externalId,
			String competitionCode,
			ExternalSeason season,
			ExternalTeam homeTeam,
			ExternalTeam awayTeam,
			Integer matchday,
			MatchStatus status,
			Integer minute,
			Integer homeScore,
			Integer awayScore,
			Integer halfTimeHomeScore,
			Integer halfTimeAwayScore,
			Instant utcDate,
			List<ExternalMatchStat> statistics
	) {}

	public record ExternalStanding(
			int position,
			String groupName,
			int groupOrder,
			ExternalTeam team,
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
			String zoneLabel
	) {}
}
