package com.rigozdev.pichanguinha_fc.dto;

import java.time.Instant;
import java.util.List;

public record MatchDetailResponse(
		MatchResponse match,
		GameInfo venueInfo,
		List<StatCategory> statCategories,
		List<TimelineEvent> events,
		List<TeamLineup> lineups,
		List<TeamRecentForm> recentForm,
		Instant fetchedAt
) {
	public record GameInfo(
			String venueName,
			Integer attendance,
			String referee
	) {}

	public record StatCategory(
			String code,
			String label,
			List<StatMetric> metrics
	) {}

	public record StatMetric(
			String key,
			String label,
			String homeDisplay,
			String awayDisplay,
			double homePct
	) {}

	public record TimelineEvent(
			String type,
			String clock,
			Integer period,
			String side,
			String primaryPlayer,
			String secondaryPlayer,
			String detail
	) {}

	public record TeamLineup(
			String side,
			String teamName,
			String formation,
			List<LineupPlayer> starters,
			List<LineupPlayer> substitutes
	) {}

	public record LineupPlayer(
			String name,
			String jersey,
			String position,
			Integer formationPlace,
			boolean subbedIn,
			boolean subbedOut
	) {}

	public record TeamRecentForm(
			String side,
			String teamName,
			List<RecentMatchSummary> matches
	) {}

	public record RecentMatchSummary(
			String opponent,
			String score,
			String result,
			boolean home,
			String competition
	) {}
}
