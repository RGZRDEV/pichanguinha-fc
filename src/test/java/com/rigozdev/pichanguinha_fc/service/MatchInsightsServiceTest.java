package com.rigozdev.pichanguinha_fc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rigozdev.pichanguinha_fc.client.FootballDataProvider;
import com.rigozdev.pichanguinha_fc.client.FootballDataProvider.ExternalMatchInsights;
import com.rigozdev.pichanguinha_fc.client.ProviderRegistry;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.TimelineEvent;
import com.rigozdev.pichanguinha_fc.entity.Competition;
import com.rigozdev.pichanguinha_fc.entity.Match;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.entity.Season;
import com.rigozdev.pichanguinha_fc.entity.Team;
import com.rigozdev.pichanguinha_fc.repository.CompetitionRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchStatisticRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class MatchInsightsServiceTest {

	private static final Instant T0 = Instant.parse("2026-12-06T22:00:00Z");

	private MatchRepository matchRepository;
	private MatchStatisticRepository matchStatisticRepository;
	private CompetitionRepository competitionRepository;
	private ProviderRegistry providerRegistry;
	private FootballDataProvider provider;
	private AtomicReference<Instant> clockRef;
	private MatchInsightsService service;

	@BeforeEach
	void setUp() {
		matchRepository = mock(MatchRepository.class);
		matchStatisticRepository = mock(MatchStatisticRepository.class);
		competitionRepository = mock(CompetitionRepository.class);
		providerRegistry = mock(ProviderRegistry.class);
		provider = mock(FootballDataProvider.class);
		when(providerRegistry.activeProvider()).thenReturn(provider);

		clockRef = new AtomicReference<>(T0);
		Clock mutableClock = new Clock() {
			@Override public ZoneId getZone() { return ZoneOffset.UTC; }
			@Override public Clock withZone(ZoneId zone) { return this; }
			@Override public Instant instant() { return clockRef.get(); }
		};

		service = new MatchInsightsService(
				matchRepository,
				matchStatisticRepository,
				competitionRepository,
				providerRegistry,
				new DtoMapper(),
				mutableClock
		);
	}

	private Match buildMatch(Long id, MatchStatus status, Integer minute, int homeScore, int awayScore) {
		Competition comp = new Competition("api-football", "265", "CHI", "Liga de Primera", "Chile", null, T0);
		Season season = new Season(comp, "api-football", "265-2026", LocalDate.of(2026, 2, 1), LocalDate.of(2026, 12, 20), 29, true, T0);
		Team home = new Team("api-football", "2320", "Cobresal", "Cobresal", "COB", null, T0);
		Team away = new Team("api-football", "2315", "Colo Colo", "Colo Colo", "COL", null, T0);
		ReflectionTestUtils.setField(home, "id", 10L);
		ReflectionTestUtils.setField(away, "id", 20L);

		Match match = new Match(
				"api-football", "99901", comp, season, home, away,
				29, status, minute, homeScore, awayScore, 0, 0,
				T0.minusSeconds(4500), T0
		);
		ReflectionTestUtils.setField(match, "id", id);
		return match;
	}

	private ExternalMatchInsights insightsWithEvents(TimelineEvent... events) {
		return new ExternalMatchInsights(null, List.of(), List.of(events), List.of(), List.of());
	}

	@Test
	void servesCachedDetailWithinTtlWhenScoreAndStatusUnchanged() {
		Match match = buildMatch(266L, MatchStatus.IN_PLAY, 75, 1, 0);
		when(matchRepository.findWithDetailsById(266L)).thenReturn(Optional.of(match));
		when(matchStatisticRepository.findByMatchId(266L)).thenReturn(List.of());
		TimelineEvent goal = new TimelineEvent("GOAL", "74'", 2, "home", "Julián Brea", null, "Normal Goal");
		when(provider.fetchMatchInsights("CHI", "99901")).thenReturn(Optional.of(insightsWithEvents(goal)));

		MatchDetailResponse first = service.getMatchDetail(266L);
		clockRef.set(T0.plusSeconds(10));
		MatchDetailResponse second = service.getMatchDetail(266L);

		assertThat(first.events()).hasSize(1);
		assertThat(second.events()).hasSize(1);
		verify(provider, times(1)).fetchMatchInsights("CHI", "99901");
	}

	@Test
	void invalidatesCacheImmediatelyWhenMatchScoreChanges() {
		Match match = buildMatch(266L, MatchStatus.IN_PLAY, 70, 0, 0);
		when(matchRepository.findWithDetailsById(266L)).thenReturn(Optional.of(match));
		when(matchStatisticRepository.findByMatchId(266L)).thenReturn(List.of());

		TimelineEvent goal = new TimelineEvent("GOAL", "74'", 2, "home", "Julián Brea", null, "Normal Goal");
		when(provider.fetchMatchInsights("CHI", "99901"))
				.thenReturn(Optional.of(insightsWithEvents()))
				.thenReturn(Optional.of(insightsWithEvents(goal)));

		MatchDetailResponse beforeGoal = service.getMatchDetail(266L);
		assertThat(beforeGoal.events()).isEmpty();

		// 2 seconds later, live sync updates match score to 1-0 (well within the normal 20s TTL)
		match.applyUpdate(29, MatchStatus.IN_PLAY, 74, 1, 0, 0, 0, match.getUtcDate(), T0.plusSeconds(2));
		clockRef.set(T0.plusSeconds(2));

		MatchDetailResponse afterGoal = service.getMatchDetail(266L);

		assertThat(afterGoal.match().homeScore()).isEqualTo(1);
		assertThat(afterGoal.events()).hasSize(1);
		assertThat(afterGoal.events().getFirst().primaryPlayer()).isEqualTo("Julián Brea");
		verify(provider, times(2)).fetchMatchInsights("CHI", "99901");
	}

	@Test
	void invalidatesCacheImmediatelyWhenMatchStatusChanges() {
		Match match = buildMatch(266L, MatchStatus.IN_PLAY, 90, 1, 0);
		when(matchRepository.findWithDetailsById(266L)).thenReturn(Optional.of(match));
		when(matchStatisticRepository.findByMatchId(266L)).thenReturn(List.of());

		TimelineEvent goal = new TimelineEvent("GOAL", "74'", 2, "home", "Julián Brea", null, "Normal Goal");
		TimelineEvent fullTime = new TimelineEvent("FULLTIME", "90'", 2, "neutral", null, null, "Full Time");
		when(provider.fetchMatchInsights("CHI", "99901"))
				.thenReturn(Optional.of(insightsWithEvents(goal)))
				.thenReturn(Optional.of(insightsWithEvents(goal, fullTime)));

		MatchDetailResponse liveDetail = service.getMatchDetail(266L);
		assertThat(liveDetail.events()).hasSize(1);

		match.applyUpdate(29, MatchStatus.FINISHED, 90, 1, 0, 0, 0, match.getUtcDate(), T0.plusSeconds(3));
		clockRef.set(T0.plusSeconds(3));

		MatchDetailResponse finishedDetail = service.getMatchDetail(266L);
		assertThat(finishedDetail.match().status()).isEqualTo(MatchStatus.FINISHED);
		assertThat(finishedDetail.events()).hasSize(2);
		verify(provider, times(2)).fetchMatchInsights("CHI", "99901");
	}

	@Test
	void usesShortTtlWhenGoalEventsLagBehindScoreEvenOnFinishedMatch() {
		Match match = buildMatch(266L, MatchStatus.FINISHED, 90, 1, 0);
		when(matchRepository.findWithDetailsById(266L)).thenReturn(Optional.of(match));
		when(matchStatisticRepository.findByMatchId(266L)).thenReturn(List.of());

		TimelineEvent missedPenalty = new TimelineEvent("MISSED_PENALTY", "55'", 2, "away", "A. Vidal", null, "Missed Penalty");
		TimelineEvent actualGoal = new TimelineEvent("GOAL", "74'", 2, "home", "Julián Brea", null, "Normal Goal");
		// Initially provider returns only MISSED_PENALTY (0 goal events for 1-0 score!)
		when(provider.fetchMatchInsights("CHI", "99901"))
				.thenReturn(Optional.of(insightsWithEvents(missedPenalty)))
				.thenReturn(Optional.of(insightsWithEvents(missedPenalty, actualGoal)));

		MatchDetailResponse initial = service.getMatchDetail(266L);
		assertThat(initial.events()).hasSize(1);

		// Within 3s: still served from short 5s incomplete-events cache
		clockRef.set(T0.plusSeconds(3));
		service.getMatchDetail(266L);
		verify(provider, times(1)).fetchMatchInsights("CHI", "99901");

		// After 6s: short 5s TTL expired (does NOT wait 6 hours!) and fetches the real goal event
		clockRef.set(T0.plusSeconds(6));
		MatchDetailResponse refreshed = service.getMatchDetail(266L);
		assertThat(refreshed.events()).hasSize(2);
		assertThat(refreshed.events().get(1).type()).isEqualTo("GOAL");
		assertThat(refreshed.events().get(1).primaryPlayer()).isEqualTo("Julián Brea");
		verify(provider, times(2)).fetchMatchInsights("CHI", "99901");
	}
}
