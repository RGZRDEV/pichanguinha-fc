package com.rigozdev.pichanguinha_fc.client;

import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalCompetition;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatch;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalStanding;
import com.rigozdev.pichanguinha_fc.dto.CompetitionLeadersResponse.PlayerLeader;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.GameInfo;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.StatCategory;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.TeamLineup;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.TeamRecentForm;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.TimelineEvent;
import java.util.List;
import java.util.Optional;

public interface FootballDataProvider {

	String providerName();

	/**
	 * Indica si el endpoint `/standings` del proveedor ya incorpora resultados provisionales
	 * de partidos en curso (`IN_PLAY`/`PAUSED`), como `football-data.org`.
	 * Proveedores como `api-football` y `espn` devuelven tablas pre-partido y pueden tardar
	 * minutos en consolidar partidos recién finalizados.
	 */
	default boolean standingsIncludeLiveMatches() {
		return false;
	}

	ExternalCompetition fetchCompetition(String competitionCode);

	List<ExternalMatch> fetchMatches(String competitionCode);

	List<ExternalMatch> fetchLiveMatches(List<String> competitionCodes);

	List<ExternalStanding> fetchStandings(String competitionCode);

	default Optional<ExternalMatch> fetchMatch(String externalMatchId) {
		return Optional.empty();
	}

	default Optional<ExternalMatchInsights> fetchMatchInsights(String competitionCode, String externalMatchId) {
		return Optional.empty();
	}

	default Optional<ExternalCompetitionLeaders> fetchCompetitionLeaders(String competitionCode) {
		return Optional.empty();
	}

	record ExternalMatchInsights(
			GameInfo venueInfo,
			List<StatCategory> statCategories,
			List<TimelineEvent> events,
			List<TeamLineup> lineups,
			List<TeamRecentForm> recentForm
	) {}

	record ExternalCompetitionLeaders(
			List<PlayerLeader> topScorers,
			List<PlayerLeader> topAssists
	) {}
}
