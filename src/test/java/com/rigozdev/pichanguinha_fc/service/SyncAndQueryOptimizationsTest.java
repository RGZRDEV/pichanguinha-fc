package com.rigozdev.pichanguinha_fc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalCompetition;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatch;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalSeason;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalStanding;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalTeam;
import com.rigozdev.pichanguinha_fc.client.FootballDataProvider;
import com.rigozdev.pichanguinha_fc.client.ProviderRegistry;
import com.rigozdev.pichanguinha_fc.config.AppProperties;
import com.rigozdev.pichanguinha_fc.entity.Competition;
import com.rigozdev.pichanguinha_fc.entity.Match;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.entity.Season;
import com.rigozdev.pichanguinha_fc.entity.Standing;
import com.rigozdev.pichanguinha_fc.entity.StandingZone;
import com.rigozdev.pichanguinha_fc.entity.SyncLog;
import com.rigozdev.pichanguinha_fc.entity.Team;
import com.rigozdev.pichanguinha_fc.exception.ExternalProviderException;
import com.rigozdev.pichanguinha_fc.repository.CompetitionRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchStatisticRepository;
import com.rigozdev.pichanguinha_fc.repository.SeasonRepository;
import com.rigozdev.pichanguinha_fc.repository.StandingRepository;
import com.rigozdev.pichanguinha_fc.repository.SyncLogRepository;
import com.rigozdev.pichanguinha_fc.repository.TeamRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest
@ActiveProfiles("test")
class SyncAndQueryOptimizationsTest {

	@Autowired
	private AppProperties appProperties;
	@Autowired
	private CompetitionRepository competitionRepository;
	@Autowired
	private SeasonRepository seasonRepository;
	@Autowired
	private TeamRepository teamRepository;
	@Autowired
	private MatchRepository matchRepository;
	@Autowired
	private MatchStatisticRepository matchStatisticRepository;
	@Autowired
	private StandingRepository standingRepository;
	@Autowired
	private SyncLogRepository syncLogRepository;
	@Autowired
	private SyncLogService syncLogService;
	@Autowired
	private DtoMapper dtoMapper;
	@Autowired
	private ApplicationEventPublisher eventPublisher;
	@Autowired
	private PlatformTransactionManager transactionManager;
	@Autowired
	private QueryService queryService;
	@Autowired
	private ProviderRegistry providerRegistry;
	@Autowired
	private StandingsReconciliationService standingsReconciliationService;

	private SyncService buildSyncServiceWith(FootballDataProvider provider) {
		return buildSyncServiceWith(provider, eventPublisher);
	}

	private SyncService buildSyncServiceWith(FootballDataProvider provider, ApplicationEventPublisher publisher) {
		ProviderRegistry registry = mock(ProviderRegistry.class);
		when(registry.activeProvider()).thenReturn(provider);
		return new SyncService(
				registry,
				appProperties,
				competitionRepository,
				seasonRepository,
				teamRepository,
				matchRepository,
				matchStatisticRepository,
				standingRepository,
				syncLogService,
				dtoMapper,
				publisher,
				transactionManager,
				standingsReconciliationService
		);
	}

	@Test
	void syncCompetitionRunsHttpOutsideTransactionAndPersistsFailureSyncLogWithRequiresNew() {
		AtomicBoolean txWasActiveDuringHttp = new AtomicBoolean(true);
		FootballDataProvider failingProvider = mock(FootballDataProvider.class);
		when(failingProvider.providerName()).thenReturn("p1-test-provider");
		when(failingProvider.fetchCompetition("TST")).thenAnswer(inv -> {
			txWasActiveDuringHttp.set(TransactionSynchronizationManager.isActualTransactionActive());
			throw new ExternalProviderException("Simulated upstream 503");
		});

		SyncService customSyncService = buildSyncServiceWith(failingProvider);

		assertThatThrownBy(() -> customSyncService.syncCompetition("TST"))
				.isInstanceOf(ExternalProviderException.class)
				.hasMessageContaining("Simulated upstream 503");

		assertThat(txWasActiveDuringHttp.get()).isFalse();

		List<SyncLog> logs = syncLogRepository.findAll().stream()
				.filter(l -> "p1-test-provider".equals(l.getProvider()) && "TST".equals(l.getCompetitionCode()))
				.toList();
		assertThat(logs).hasSize(1);
		assertThat(logs.getFirst().getStatus()).isEqualTo("FAILED");
		assertThat(logs.getFirst().getErrorMessage()).contains("Simulated upstream 503");
		assertThat(logs.getFirst().getFinishedAt()).isNotNull();
	}

	@Test
	void syncLiveMatchesReconcilesStuckInPlayMatchWhenMissingFromLiveFeed() {
		String providerName = "reconcile-provider";
		Instant now = Instant.now();
		Competition comp = competitionRepository.save(
				new Competition(providerName, "rec-comp-1", "REC", "Reconcile League", "Testland", null, now)
		);
		Season season = seasonRepository.save(
				new Season(comp, providerName, "rec-season-1", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), 10, true, now)
		);
		Team home = teamRepository.save(new Team(providerName, "rec-t1", "Home FC", "Home", "HOM", null, now));
		Team away = teamRepository.save(new Team(providerName, "rec-t2", "Away FC", "Away", "AWY", null, now));

		Match liveMatch = matchRepository.save(new Match(
				providerName, "rec-m1", comp, season, home, away,
				10, MatchStatus.IN_PLAY, 88, 1, 1, 0, 0,
				now.minus(95, ChronoUnit.MINUTES), now
		));
		// También un partido muy antiguo (>4h) que desapareció completamente del proveedor
		Match ancientStaleMatch = matchRepository.save(new Match(
				providerName, "rec-m2", comp, season, away, home,
				9, MatchStatus.IN_PLAY, 90, 2, 0, 1, 0,
				now.minus(6, ChronoUnit.HOURS), now
		));

		FootballDataProvider provider = mock(FootballDataProvider.class);
		when(provider.providerName()).thenReturn(providerName);
		when(provider.fetchLiveMatches(appProperties.provider().trackedCompetitions())).thenReturn(List.of());
		ExternalSeason extSeason = new ExternalSeason("rec-season-1", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), 10);
		ExternalTeam extHome = new ExternalTeam("rec-t1", "Home FC", "Home", "HOM", null);
		ExternalTeam extAway = new ExternalTeam("rec-t2", "Away FC", "Away", "AWY", null);
		when(provider.fetchMatch("rec-m1")).thenReturn(Optional.of(new ExternalMatch(
				"rec-m1", "REC", extSeason, extHome, extAway,
				10, MatchStatus.FINISHED, 90, 2, 1, 0, 0,
				liveMatch.getUtcDate(), List.of()
		)));
		when(provider.fetchMatch("rec-m2")).thenReturn(Optional.empty());
		when(provider.fetchMatches("REC")).thenReturn(List.of());
		when(provider.fetchStandings("REC")).thenReturn(List.of());

		SyncService customSyncService = buildSyncServiceWith(provider);
		var summary = customSyncService.syncLiveMatches();

		assertThat(summary.matchesChanged()).isGreaterThanOrEqualTo(2);

		Match refreshedM1 = matchRepository.findById(liveMatch.getId()).orElseThrow();
		assertThat(refreshedM1.getStatus()).isEqualTo(MatchStatus.FINISHED);
		assertThat(refreshedM1.getHomeScore()).isEqualTo(2);

		Match refreshedM2 = matchRepository.findById(ancientStaleMatch.getId()).orElseThrow();
		assertThat(refreshedM2.getStatus()).isEqualTo(MatchStatus.FINISHED);
	}

	@Test
	void queryServiceCombinesStatusAndMatchdayFiltersAndBatchLoadsCompetitions() {
		String providerName = providerRegistry.activeProvider().providerName();
		Instant now = Instant.now();
		Competition comp = competitionRepository.save(
				new Competition(providerName, "qf-comp-1", "QFL", "Query Filter League", "Testland", null, now)
		);
		Season season = seasonRepository.save(
				new Season(comp, providerName, "qf-season-1", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), 5, true, now)
		);
		Team t1 = teamRepository.save(new Team(providerName, "qf-t1", "Alpha FC", "Alpha", "ALP", null, now));
		Team t2 = teamRepository.save(new Team(providerName, "qf-t2", "Beta FC", "Beta", "BET", null, now));

		matchRepository.save(new Match(providerName, "qf-m1", comp, season, t1, t2, 4, MatchStatus.FINISHED, 90, 1, 0, 0, 0, now.minus(7, ChronoUnit.DAYS), now));
		matchRepository.save(new Match(providerName, "qf-m2", comp, season, t2, t1, 5, MatchStatus.FINISHED, 90, 2, 2, 1, 1, now.minus(1, ChronoUnit.DAYS), now));
		matchRepository.save(new Match(providerName, "qf-m3", comp, season, t1, t2, 5, MatchStatus.SCHEDULED, null, null, null, null, null, now.plus(1, ChronoUnit.DAYS), now));

		var finishedMd5 = queryService.getMatchesByCompetition("QFL", MatchStatus.FINISHED, 5);
		assertThat(finishedMd5).hasSize(1);
		assertThat(finishedMd5.getFirst().matchday()).isEqualTo(5);
		assertThat(finishedMd5.getFirst().status()).isEqualTo(MatchStatus.FINISHED);

		var allMd5 = queryService.getMatchesByCompetition("QFL", null, 5);
		assertThat(allMd5).hasSize(2);

		var competitions = queryService.getCompetitions();
		assertThat(competitions).anySatisfy(c -> {
			assertThat(c.code()).isEqualTo("QFL");
			assertThat(c.currentMatchday()).isEqualTo(5);
		});
	}

	@Test
	void switchingProviderAdoptsCompetitionAndFiltersOutLegacyMatchesAndStandings() {
		Instant now = Instant.now();
		Competition legacyComp = competitionRepository.save(
				new Competition("espn-live", "espn-sw-1", "SWP", "Old ESPN League", "Europe", null, now.minus(1, ChronoUnit.HOURS))
		);
		Season legacySeason = seasonRepository.save(
				new Season(legacyComp, "espn-live", "espn-sw-s1", LocalDate.of(2026, 8, 1), LocalDate.of(2027, 5, 30), 10, true, now.minus(1, ChronoUnit.HOURS))
		);
		Team oldHome = teamRepository.save(new Team("espn-live", "espn-sw-t1", "Old Home", "OldH", "OHM", null, now));
		Team oldAway = teamRepository.save(new Team("espn-live", "espn-sw-t2", "Old Away", "OldA", "OAW", null, now));
		matchRepository.save(new Match(
				"espn-live", "espn-sw-m1", legacyComp, legacySeason, oldHome, oldAway,
				10, MatchStatus.TIMED, null, null, null, null, null, now.plus(2, ChronoUnit.HOURS), now
		));

		FootballDataProvider newProvider = mock(FootballDataProvider.class);
		when(newProvider.providerName()).thenReturn("football-data-org");
		ExternalSeason extSeason = new ExternalSeason("fd-sw-s1", LocalDate.of(2026, 8, 1), LocalDate.of(2027, 5, 30), 14);
		ExternalTeam extHome = new ExternalTeam("fd-sw-t1", "New Home FC", "New Home", "NHM", null);
		ExternalTeam extAway = new ExternalTeam("fd-sw-t2", "New Away FC", "New Away", "NAW", null);
		when(newProvider.fetchCompetition("SWP")).thenReturn(
				new ExternalCompetition("2099", "SWP", "Official League", "Europe", null, extSeason)
		);
		when(newProvider.fetchMatches("SWP")).thenReturn(List.of(new ExternalMatch(
				"fd-sw-m1", "SWP", extSeason, extHome, extAway,
				14, MatchStatus.IN_PLAY, 35, 1, 0, 1, 0, now.minus(35, ChronoUnit.MINUTES), List.of()
		)));
		when(newProvider.fetchStandings("SWP")).thenReturn(List.of());

		SyncService customSyncService = buildSyncServiceWith(newProvider);
		customSyncService.syncCompetition("SWP");

		Competition adopted = competitionRepository.findByCodeIgnoreCase("SWP").orElseThrow();
		assertThat(adopted.getProvider()).isEqualTo("football-data-org");
		assertThat(adopted.getName()).isEqualTo("Official League");

		var matches = queryService.getMatchesByCompetition("SWP", null, null);
		assertThat(matches).hasSize(1);
		assertThat(matches.getFirst().homeTeam().shortName()).isEqualTo("New Home");
		assertThat(matches.getFirst().status()).isEqualTo(MatchStatus.IN_PLAY);
	}

	@Test
	void syncLiveMatchesReconcilesLaggingStandingsImmediatelyOnFinishAndClearsWhenProviderCatchesUp() {
		String providerName = "api-football-lag-test";
		Instant now = Instant.now();

		Competition comp = competitionRepository.save(
				new Competition(providerName, "lag-comp-1", "LAG", "Lagging Standings League", "England", null, now)
		);
		Season season = seasonRepository.save(
				new Season(comp, providerName, "lag-season-1", LocalDate.of(2026, 8, 1), LocalDate.of(2027, 5, 30), 13, true, now)
		);
		Team city = teamRepository.save(new Team(providerName, "lag-t1", "Manchester City", "Man City", "MCI", null, now));
		Team rival = teamRepository.save(new Team(providerName, "lag-t2", "Arsenal FC", "Arsenal", "ARS", null, now));
		Team leeds = teamRepository.save(new Team(providerName, "lag-t3", "Leeds United", "Leeds", "LEE", null, now));

		// Pre-match standings in DB (PJ=12)
		standingRepository.save(new Standing(season, rival, 1, null, 0, 12, 8, 1, 3, 25, 22, 11, 11, "W,W,D,W,L", StandingZone.PRIMARY_QUALIFICATION, "Champions League", now));
		standingRepository.save(new Standing(season, city, 2, null, 0, 12, 7, 2, 3, 23, 22, 14, 8, "L,L,L,D,D", StandingZone.PRIMARY_QUALIFICATION, "Champions League", now));
		standingRepository.save(new Standing(season, leeds, 3, null, 0, 12, 4, 3, 5, 15, 13, 17, -4, "W,D,L,W,L", null, null, now));

		// Live match currently IN_PLAY in DB
		Match liveMatch = matchRepository.save(new Match(
				providerName, "lag-m1", comp, season, city, leeds,
				13, MatchStatus.IN_PLAY, 89, 2, 0, 1, 0,
				now.minus(105, ChronoUnit.MINUTES), now
		));

		ExternalSeason extSeason = new ExternalSeason("lag-season-1", LocalDate.of(2026, 8, 1), LocalDate.of(2027, 5, 30), 13);
		ExternalTeam extCity = new ExternalTeam("lag-t1", "Manchester City", "Man City", "MCI", null);
		ExternalTeam extRival = new ExternalTeam("lag-t2", "Arsenal FC", "Arsenal", "ARS", null);
		ExternalTeam extLeeds = new ExternalTeam("lag-t3", "Leeds United", "Leeds", "LEE", null);

		List<ExternalStanding> laggingStandings = List.of(
				new ExternalStanding(1, null, 0, extRival, 12, 8, 1, 3, 25, 22, 11, 11, "W,W,D,W,L", StandingZone.PRIMARY_QUALIFICATION, "Champions League"),
				new ExternalStanding(2, null, 0, extCity, 12, 7, 2, 3, 23, 22, 14, 8, "L,L,L,D,D", StandingZone.PRIMARY_QUALIFICATION, "Champions League"),
				new ExternalStanding(3, null, 0, extLeeds, 12, 4, 3, 5, 15, 13, 17, -4, "W,D,L,W,L", null, null)
		);

		FootballDataProvider provider = mock(FootballDataProvider.class);
		when(provider.providerName()).thenReturn(providerName);
		when(provider.standingsIncludeLiveMatches()).thenReturn(false);
		when(provider.fetchLiveMatches(appProperties.provider().trackedCompetitions())).thenReturn(List.of());
		when(provider.fetchMatch("lag-m1")).thenReturn(Optional.of(new ExternalMatch(
				"lag-m1", "LAG", extSeason, extCity, extLeeds,
				13, MatchStatus.FINISHED, 90, 2, 0, 1, 0,
				liveMatch.getUtcDate(), List.of()
		)));
		when(provider.fetchStandings("LAG")).thenReturn(laggingStandings);

		java.util.List<Object> publishedEvents = new java.util.ArrayList<>();
		ApplicationEventPublisher capturingPublisher = publishedEvents::add;

		SyncService customSyncService = buildSyncServiceWith(provider, capturingPublisher);
		customSyncService.syncLiveMatches();

		// Even though API-Football returned identical raw standings (PJ=12), reconciled standings immediately show Man City #1 with PJ=13, PTS=26!
		var reconciledTable = queryService.getStandingsByCompetition("LAG");
		assertThat(reconciledTable).hasSize(3);
		assertThat(reconciledTable.get(0).team().shortName()).isEqualTo("Man City");
		assertThat(reconciledTable.get(0).position()).isEqualTo(1);
		assertThat(reconciledTable.get(0).playedGames()).isEqualTo(13);
		assertThat(reconciledTable.get(0).points()).isEqualTo(26);
		assertThat(reconciledTable.get(0).goalDifference()).isEqualTo(10);
		assertThat(reconciledTable.get(0).form()).isEqualTo("L,L,D,D,W");

		// And StandingsUpdatedEvent was broadcast over SSE with the reconciled table despite 0 raw DB standing changes!
		var standingsEvents = publishedEvents.stream()
				.filter(LiveEvents.StandingsUpdatedEvent.class::isInstance)
				.map(LiveEvents.StandingsUpdatedEvent.class::cast)
				.toList();
		assertThat(standingsEvents).hasSize(1);
		assertThat(standingsEvents.getFirst().standings().getFirst().team().shortName()).isEqualTo("Man City");
		assertThat(standingsEvents.getFirst().standings().getFirst().points()).isEqualTo(26);

		// Later, API-Football finally catches up with official PJ=13 standings
		List<ExternalStanding> caughtUpStandings = List.of(
				new ExternalStanding(1, null, 0, extCity, 13, 8, 2, 3, 26, 24, 14, 10, "L,L,D,D,W", StandingZone.PRIMARY_QUALIFICATION, "Champions League"),
				new ExternalStanding(2, null, 0, extRival, 12, 8, 1, 3, 25, 22, 11, 11, "W,W,D,W,L", StandingZone.PRIMARY_QUALIFICATION, "Champions League"),
				new ExternalStanding(3, null, 0, extLeeds, 13, 4, 3, 6, 15, 13, 19, -6, "D,L,W,L,L", null, null)
		);
		when(provider.fetchCompetition("LAG")).thenReturn(
				new ExternalCompetition("lag-comp-1", "LAG", "Lagging Standings League", "England", null, extSeason)
		);
		when(provider.fetchMatches("LAG")).thenReturn(List.of(new ExternalMatch(
				"lag-m1", "LAG", extSeason, extCity, extLeeds,
				13, MatchStatus.FINISHED, 90, 2, 0, 1, 0,
				liveMatch.getUtcDate(), List.of()
		)));
		when(provider.fetchStandings("LAG")).thenReturn(caughtUpStandings);

		customSyncService.syncCompetition("LAG");

		var finalTable = queryService.getStandingsByCompetition("LAG");
		assertThat(finalTable.get(0).team().shortName()).isEqualTo("Man City");
		assertThat(finalTable.get(0).playedGames()).isEqualTo(13);
		assertThat(finalTable.get(0).points()).isEqualTo(26);
		assertThat(standingsReconciliationService.hasPendingForSeason(season.getId())).isFalse();
	}
}
