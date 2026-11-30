package com.rigozdev.pichanguinha_fc.service;

import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rigozdev.pichanguinha_fc.client.ProviderRegistry;
import com.rigozdev.pichanguinha_fc.config.AppProperties;
import com.rigozdev.pichanguinha_fc.dto.SyncSummaryResponse;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class AdaptivePollingSchedulerTest {

	private static AppProperties props(boolean enabled, long liveMs, long idleMs, List<String> comps) {
		return new AppProperties(
				new AppProperties.Security("key", List.of("http://localhost:5173"),
						new AppProperties.Security.RateLimit(120, 10)),
				new AppProperties.Provider("espn", comps,
						new AppProperties.Provider.FootballData("https://example.test", ""),
						new AppProperties.Provider.Polling(enabled, liveMs, idleMs))
		);
	}

	@Test
	void isolatesCompetitionErrorsDuringIdleSync() {
		MatchRepository matchRepo = mock(MatchRepository.class);
		SyncService syncService = mock(SyncService.class);
		ProviderRegistry registry = mock(ProviderRegistry.class);
		Clock clock = Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC);

		when(matchRepo.countByStatusIn(anyCollection())).thenReturn(0L);
		when(syncService.syncCompetition("PL")).thenThrow(new RuntimeException("ESPN timeout"));

		AdaptivePollingScheduler scheduler = new AdaptivePollingScheduler(
				props(true, 15_000, 900_000, List.of("PL", "CHI", "ARG")),
				matchRepo,
				syncService,
				registry,
				clock
		);

		scheduler.pollIfDue();

		verify(syncService, times(1)).syncCompetition("PL");
		verify(syncService, times(1)).syncCompetition("CHI");
		verify(syncService, times(1)).syncCompetition("ARG");
		verify(syncService, never()).syncLiveMatches();
	}

	@Test
	void triggersFullReconciliationWhenLiveFeedIsEmptyButDbStillHasLiveMatches() {
		MatchRepository matchRepo = mock(MatchRepository.class);
		SyncService syncService = mock(SyncService.class);
		ProviderRegistry registry = mock(ProviderRegistry.class);
		Clock clock = Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC);

		when(matchRepo.countByStatusIn(anyCollection())).thenReturn(1L);
		when(registry.isSimulatedMode()).thenReturn(false);
		when(syncService.syncLiveMatches()).thenReturn(
				new SyncSummaryResponse("football-data-org", "LIVE", 0, 0, 0, clock.instant())
		);

		AdaptivePollingScheduler scheduler = new AdaptivePollingScheduler(
				props(true, 15_000, 900_000, List.of("PL", "PD")),
				matchRepo,
				syncService,
				registry,
				clock
		);

		scheduler.pollIfDue();

		verify(syncService, times(1)).syncLiveMatches();
		verify(syncService, times(1)).syncCompetition("PL");
		verify(syncService, times(1)).syncCompetition("PD");
	}

	@Test
	void skipsPollingWhenIntervalHasNotElapsed() {
		MatchRepository matchRepo = mock(MatchRepository.class);
		SyncService syncService = mock(SyncService.class);
		ProviderRegistry registry = mock(ProviderRegistry.class);
		Clock clock = Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC);

		when(matchRepo.countByStatusIn(anyCollection())).thenReturn(1L);
		when(registry.isSimulatedMode()).thenReturn(false);
		when(syncService.syncLiveMatches()).thenReturn(
				new SyncSummaryResponse("espn-live", "LIVE", 2, 1, 0, clock.instant())
		);

		AdaptivePollingScheduler scheduler = new AdaptivePollingScheduler(
				props(true, 15_000, 900_000, List.of("PL")),
				matchRepo,
				syncService,
				registry,
				clock
		);

		scheduler.pollIfDue();
		scheduler.pollIfDue(); // mismo instante -> debe ignorarse

		verify(syncService, times(1)).syncLiveMatches();
	}
}
