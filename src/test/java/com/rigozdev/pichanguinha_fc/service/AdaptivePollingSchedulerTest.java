package com.rigozdev.pichanguinha_fc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rigozdev.pichanguinha_fc.client.FootballDataProvider;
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
				new AppProperties.Provider("football-data", comps,
						new AppProperties.Provider.FootballData("https://example.test", "token"),
						new AppProperties.Provider.ApiFootball("https://v3.football.api-sports.io", ""),
						new AppProperties.Provider.Polling(enabled, liveMs, idleMs)),
				null
		);
	}

	private static ProviderRegistry mockRegistry(String providerName, boolean simulated) {
		ProviderRegistry registry = mock(ProviderRegistry.class);
		FootballDataProvider provider = mock(FootballDataProvider.class);
		when(provider.providerName()).thenReturn(providerName);
		when(registry.activeProvider()).thenReturn(provider);
		when(registry.isSimulatedMode()).thenReturn(simulated);
		return registry;
	}

	@Test
	void isolatesCompetitionErrorsDuringIdleSyncAndRecordsTelemetry() {
		MatchRepository matchRepo = mock(MatchRepository.class);
		SyncService syncService = mock(SyncService.class);
		ProviderRegistry registry = mockRegistry("football-data-org", false);
		Clock clock = Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC);

		when(matchRepo.countByProviderAndStatusIn(eq("football-data-org"), anyCollection())).thenReturn(0L);
		when(matchRepo.existsByProviderAndStatusInAndUtcDateBetween(
				eq("football-data-org"), anyCollection(), any(), any())).thenReturn(false);
		when(syncService.syncCompetition("PL")).thenThrow(new RuntimeException("Upstream timeout"));

		AdaptivePollingScheduler scheduler = new AdaptivePollingScheduler(
				props(true, 15_000, 900_000, List.of("PL", "PD", "SA")),
				matchRepo,
				syncService,
				registry,
				clock
		);

		scheduler.pollIfDue();

		verify(syncService, times(1)).syncCompetition("PL");
		verify(syncService, times(1)).syncCompetition("PD");
		verify(syncService, times(1)).syncCompetition("SA");
		verify(syncService, never()).syncLiveMatches();

		var status = scheduler.getStatus();
		assertThat(status.mode()).isEqualTo("IDLE");
		assertThat(status.lastPollAt()).isEqualTo(clock.instant());
		assertThat(status.lastSuccessfulPollAt()).isEqualTo(clock.instant());
		assertThat(status.lastError()).contains("PL: Upstream timeout");
	}

	@Test
	void triggersLightweightLiveScanInKickoffWatchModeWhenMatchesAreStarting() {
		MatchRepository matchRepo = mock(MatchRepository.class);
		SyncService syncService = mock(SyncService.class);
		ProviderRegistry registry = mockRegistry("football-data-org", false);
		Clock clock = Clock.fixed(Instant.parse("2026-12-02T19:31:00Z"), ZoneOffset.UTC);

		when(matchRepo.countByProviderAndStatusIn(eq("football-data-org"), anyCollection())).thenReturn(0L);
		when(matchRepo.existsByProviderAndStatusInAndUtcDateBetween(
				eq("football-data-org"), anyCollection(), any(), any())).thenReturn(true);
		when(syncService.syncLiveMatches()).thenReturn(
				new SyncSummaryResponse("football-data-org", "LIVE", 4, 4, 0, clock.instant())
		);

		AdaptivePollingScheduler scheduler = new AdaptivePollingScheduler(
				props(true, 20_000, 900_000, List.of("PL", "PD")),
				matchRepo,
				syncService,
				registry,
				clock
		);

		scheduler.pollIfDue();

		verify(syncService, times(1)).syncLiveMatches();
		verify(syncService, never()).syncCompetition(any());
		assertThat(scheduler.getStatus().mode()).isEqualTo("KICKOFF_WATCH");
		assertThat(scheduler.getStatus().lastError()).isNull();
	}

	@Test
	void triggersFullReconciliationWhenLiveFeedIsEmptyButDbStillHasLiveMatches() {
		MatchRepository matchRepo = mock(MatchRepository.class);
		SyncService syncService = mock(SyncService.class);
		ProviderRegistry registry = mockRegistry("football-data-org", false);
		Clock clock = Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC);

		when(matchRepo.countByProviderAndStatusIn(eq("football-data-org"), anyCollection())).thenReturn(1L);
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
		ProviderRegistry registry = mockRegistry("football-data-org", false);
		Clock clock = Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC);

		when(matchRepo.countByProviderAndStatusIn(eq("football-data-org"), anyCollection())).thenReturn(1L);
		when(syncService.syncLiveMatches()).thenReturn(
				new SyncSummaryResponse("football-data-org", "LIVE", 2, 1, 0, clock.instant())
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
