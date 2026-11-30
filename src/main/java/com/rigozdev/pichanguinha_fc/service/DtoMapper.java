package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.dto.CompetitionResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchStatisticResponse;
import com.rigozdev.pichanguinha_fc.dto.StandingResponse;
import com.rigozdev.pichanguinha_fc.dto.TeamResponse;
import com.rigozdev.pichanguinha_fc.entity.Competition;
import com.rigozdev.pichanguinha_fc.entity.Match;
import com.rigozdev.pichanguinha_fc.entity.MatchStatistic;
import com.rigozdev.pichanguinha_fc.entity.Season;
import com.rigozdev.pichanguinha_fc.entity.Standing;
import com.rigozdev.pichanguinha_fc.entity.Team;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class DtoMapper {

	public CompetitionResponse toCompetition(Competition c, Season currentSeason) {
		return new CompetitionResponse(
				c.getId(),
				c.getCode(),
				c.getName(),
				c.getAreaName(),
				c.getEmblemUrl(),
				currentSeason != null ? currentSeason.getCurrentMatchday() : null,
				c.getUpdatedAt()
		);
	}

	public TeamResponse toTeam(Team t) {
		return new TeamResponse(
				t.getId(),
				t.getName(),
				t.getShortName(),
				t.getTla(),
				t.getCrestUrl()
		);
	}

	public MatchStatisticResponse toStatistic(MatchStatistic s) {
		return new MatchStatisticResponse(
				s.getTeam().getId(),
				s.getTeam().getShortName(),
				s.getPossessionPct(),
				s.getShotsTotal(),
				s.getShotsOnTarget(),
				s.getCorners(),
				s.getFouls(),
				s.getYellowCards(),
				s.getRedCards()
		);
	}

	public MatchResponse toMatch(Match m, List<MatchStatistic> stats) {
		List<MatchStatisticResponse> mappedStats = stats == null
				? List.of()
				: stats.stream().map(this::toStatistic).toList();
		return new MatchResponse(
				m.getId(),
				m.getCompetition().getCode(),
				m.getCompetition().getName(),
				m.getMatchday(),
				m.getStatus(),
				m.getMinute(),
				toTeam(m.getHomeTeam()),
				toTeam(m.getAwayTeam()),
				m.getHomeScore(),
				m.getAwayScore(),
				m.getHalfTimeHomeScore(),
				m.getHalfTimeAwayScore(),
				m.getUtcDate(),
				m.getLastSyncedAt(),
				mappedStats
		);
	}

	public StandingResponse toStanding(Standing s) {
		return new StandingResponse(
				s.getPosition(),
				s.getGroupName(),
				s.getGroupOrder(),
				toTeam(s.getTeam()),
				s.getPlayedGames(),
				s.getWon(),
				s.getDraw(),
				s.getLost(),
				s.getPoints(),
				s.getGoalsFor(),
				s.getGoalsAgainst(),
				s.getGoalDifference(),
				s.getForm(),
				s.getZoneCode(),
				s.getZoneLabel(),
				s.getUpdatedAt()
		);
	}
}
