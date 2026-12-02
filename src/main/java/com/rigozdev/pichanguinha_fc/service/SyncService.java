package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalCompetition;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatch;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatchStat;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalSeason;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalStanding;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalTeam;
import com.rigozdev.pichanguinha_fc.client.FootballDataProvider;
import com.rigozdev.pichanguinha_fc.client.ProviderRegistry;
import com.rigozdev.pichanguinha_fc.client.StandingZoneResolver;
import com.rigozdev.pichanguinha_fc.config.AppProperties;
import com.rigozdev.pichanguinha_fc.dto.StandingResponse;
import com.rigozdev.pichanguinha_fc.dto.SyncSummaryResponse;
import com.rigozdev.pichanguinha_fc.entity.Competition;
import com.rigozdev.pichanguinha_fc.entity.Match;
import com.rigozdev.pichanguinha_fc.entity.MatchStatistic;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.entity.Season;
import com.rigozdev.pichanguinha_fc.entity.Standing;
import com.rigozdev.pichanguinha_fc.entity.SyncLog;
import com.rigozdev.pichanguinha_fc.entity.Team;
import com.rigozdev.pichanguinha_fc.repository.CompetitionRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchStatisticRepository;
import com.rigozdev.pichanguinha_fc.repository.SeasonRepository;
import com.rigozdev.pichanguinha_fc.repository.StandingRepository;
import com.rigozdev.pichanguinha_fc.repository.TeamRepository;
import com.rigozdev.pichanguinha_fc.service.LiveEvents.MatchUpdatedEvent;
import com.rigozdev.pichanguinha_fc.service.LiveEvents.StandingsUpdatedEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SyncService {

	private static final Logger log = LoggerFactory.getLogger(SyncService.class);
	private static final List<MatchStatus> LIVE_STATUSES = List.of(MatchStatus.IN_PLAY, MatchStatus.PAUSED);
	private static final Duration STALE_LIVE_FALLBACK_AGE = Duration.ofHours(4);

	private final ProviderRegistry providerRegistry;
	private final AppProperties appProperties;
	private final CompetitionRepository competitionRepository;
	private final SeasonRepository seasonRepository;
	private final TeamRepository teamRepository;
	private final MatchRepository matchRepository;
	private final MatchStatisticRepository matchStatisticRepository;
	private final StandingRepository standingRepository;
	private final SyncLogService syncLogService;
	private final DtoMapper dtoMapper;
	private final ApplicationEventPublisher eventPublisher;
	private final TransactionTemplate transactionTemplate;

	public SyncService(
			ProviderRegistry providerRegistry,
			AppProperties appProperties,
			CompetitionRepository competitionRepository,
			SeasonRepository seasonRepository,
			TeamRepository teamRepository,
			MatchRepository matchRepository,
			MatchStatisticRepository matchStatisticRepository,
			StandingRepository standingRepository,
			SyncLogService syncLogService,
			DtoMapper dtoMapper,
			ApplicationEventPublisher eventPublisher,
			PlatformTransactionManager transactionManager
	) {
		this.providerRegistry = providerRegistry;
		this.appProperties = appProperties;
		this.competitionRepository = competitionRepository;
		this.seasonRepository = seasonRepository;
		this.teamRepository = teamRepository;
		this.matchRepository = matchRepository;
		this.matchStatisticRepository = matchStatisticRepository;
		this.standingRepository = standingRepository;
		this.syncLogService = syncLogService;
		this.dtoMapper = dtoMapper;
		this.eventPublisher = eventPublisher;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
	}

	@EventListener(ApplicationReadyEvent.class)
	public void bootstrapOnStartup() {
		if (!appProperties.provider().polling().enabled()) {
			return;
		}
		List<String> codes = appProperties.provider().trackedCompetitions();
		if (codes == null || codes.isEmpty()) {
			return;
		}
		String activeProvider = providerRegistry.activeProvider().providerName();
		Set<String> existingCodes = competitionRepository.findByProviderOrderByNameAsc(activeProvider).stream()
				.map(c -> c.getCode().toUpperCase())
				.collect(Collectors.toSet());
		List<String> missingCodes = codes.stream()
				.map(c -> c.trim().toUpperCase())
				.filter(c -> !c.isBlank() && !existingCodes.contains(c))
				.distinct()
				.toList();
		if (missingCodes.isEmpty()) {
			return;
		}
		log.info("Bootstrapping missing competitions {} from provider '{}'",
				missingCodes, activeProvider);
		for (String code : missingCodes) {
			try {
				syncCompetition(code);
			} catch (Exception ex) {
				log.warn("Bootstrap sync failed for competition {}: {}", code, ex.getMessage());
			}
		}
	}

	public SyncSummaryResponse syncCompetition(String competitionCode) {
		String normalizedCode = competitionCode.trim().toUpperCase();
		FootballDataProvider provider = providerRegistry.activeProvider();
		String providerName = provider.providerName();
		Instant startedAt = Instant.now();
		SyncLog syncLog = syncLogService.startLog(providerName, normalizedCode, "FULL_COMPETITION", startedAt);

		try {
			// Todas las llamadas HTTP externas ocurren fuera de transacciones DB para no retener conexiones HikariCP.
			ExternalCompetition extComp = provider.fetchCompetition(normalizedCode);
			List<ExternalMatch> extMatches = provider.fetchMatches(normalizedCode);
			List<ExternalStanding> extStandings = provider.fetchStandings(normalizedCode);

			PersistenceResult result = transactionTemplate.execute(status -> {
				Competition competition = upsertCompetition(providerName, extComp, startedAt);
				Season season = upsertSeason(providerName, competition, extComp.currentSeason(), startedAt);

				int matchesChanged = 0;
				for (ExternalMatch extMatch : extMatches) {
					if (upsertMatchAndNotify(providerName, competition, season, extMatch, startedAt)) {
						matchesChanged++;
					}
				}
				int standingsChanged = upsertStandingsAndNotify(providerName, competition, season, extStandings, startedAt);
				return new PersistenceResult(matchesChanged, standingsChanged);
			});

			int matchesChanged = result != null ? result.matchesChanged() : 0;
			int standingsChanged = result != null ? result.standingsChanged() : 0;
			syncLogService.markSuccess(syncLog.getId(), matchesChanged + standingsChanged, Instant.now());

			return new SyncSummaryResponse(
					providerName,
					normalizedCode,
					extMatches.size(),
					matchesChanged,
					standingsChanged,
					Instant.now()
			);
		} catch (RuntimeException ex) {
			syncLogService.markFailure(syncLog.getId(), ex.getMessage(), Instant.now());
			throw ex;
		}
	}

	public SyncSummaryResponse syncLiveMatches() {
		FootballDataProvider provider = providerRegistry.activeProvider();
		String providerName = provider.providerName();
		List<String> codes = appProperties.provider().trackedCompetitions();
		if (codes == null || codes.isEmpty()) {
			codes = List.of("PL");
		}
		Instant now = Instant.now();

		// 1. Consultar partidos actualmente en vivo en DB antes de la llamada HTTP.
		List<Match> dbLiveMatches = matchRepository.findByProviderAndStatusInOrderByUtcDateAsc(providerName, LIVE_STATUSES);

		// 2. Llamadas HTTP externas fuera de cualquier transacción DB.
		List<ExternalMatch> liveMatches = provider.fetchLiveMatches(codes);
		Map<String, ExternalMatch> incomingByExternalId = new LinkedHashMap<>();
		for (ExternalMatch m : liveMatches) {
			incomingByExternalId.put(m.externalId(), m);
		}

		// 3. Reconciliar partidos que estaban en IN_PLAY/PAUSED en DB pero desaparecieron de fetchLiveMatches().
		List<Long> expiredStaleLiveMatchIds = reconcileMissingLiveMatches(
				provider, dbLiveMatches, incomingByExternalId, now
		);

		// 4. Prefetch externo de competencias que aún no existen en DB (fuera de transacción).
		Set<String> existingCompCodes = competitionRepository.findAll().stream()
				.map(c -> c.getCode().toUpperCase())
				.collect(Collectors.toSet());
		Map<String, ExternalCompetition> fetchedCompetitions = new LinkedHashMap<>();
		for (ExternalMatch extMatch : incomingByExternalId.values()) {
			String compCode = extMatch.competitionCode().trim().toUpperCase();
			if (!existingCompCodes.contains(compCode) && !fetchedCompetitions.containsKey(compCode)) {
				fetchedCompetitions.put(compCode, provider.fetchCompetition(compCode));
			}
		}

		// 5. Transacción corta para persistir partidos y emitir eventos MatchUpdatedEvent tras el commit.
		LiveMatchesWriteResult writeResult = transactionTemplate.execute(status -> {
			Map<String, Competition> compCache = new HashMap<>();
			for (ExternalCompetition fetched : fetchedCompetitions.values()) {
				Competition saved = upsertCompetition(providerName, fetched, now);
				compCache.put(saved.getCode().toUpperCase(), saved);
			}

			int matchesChanged = 0;
			Set<String> touchedCompetitionCodes = new LinkedHashSet<>();

			for (ExternalMatch extMatch : incomingByExternalId.values()) {
				String compCode = extMatch.competitionCode().trim().toUpperCase();
				Competition comp = compCache.computeIfAbsent(
						compCode,
						c -> competitionRepository.findByCodeIgnoreCase(c).orElse(null)
				);
				if (comp == null) {
					continue;
				}
				Season season = upsertSeason(providerName, comp, extMatch.season(), now);
				if (upsertMatchAndNotify(providerName, comp, season, extMatch, now)) {
					matchesChanged++;
					touchedCompetitionCodes.add(comp.getCode());
				}
			}

			for (Long staleMatchId : expiredStaleLiveMatchIds) {
				Match stale = matchRepository.findWithDetailsById(staleMatchId).orElse(null);
				if (stale != null && LIVE_STATUSES.contains(stale.getStatus())) {
					boolean changed = stale.applyUpdate(
							stale.getMatchday(),
							MatchStatus.FINISHED,
							stale.getMinute(),
							stale.getHomeScore(),
							stale.getAwayScore(),
							stale.getHalfTimeHomeScore(),
							stale.getHalfTimeAwayScore(),
							stale.getUtcDate(),
							now
					);
					if (changed) {
						matchRepository.save(stale);
						List<MatchStatistic> stats = matchStatisticRepository.findByMatchId(stale.getId());
						eventPublisher.publishEvent(new MatchUpdatedEvent(
								stale.getCompetition().getCode(),
								dtoMapper.toMatch(stale, stats)
						));
						matchesChanged++;
						touchedCompetitionCodes.add(stale.getCompetition().getCode());
					}
				}
			}

			return new LiveMatchesWriteResult(matchesChanged, touchedCompetitionCodes);
		});

		int matchesChanged = writeResult != null ? writeResult.matchesChanged() : 0;
		Set<String> touchedCompetitionCodes = writeResult != null ? writeResult.touchedCompetitionCodes() : Set.of();

		// 6. Refrescar tablas de posiciones solo para competencias con cambios (HTTP fuera de transacción, upsert dentro).
		int standingsChanged = 0;
		for (String compCode : touchedCompetitionCodes) {
			List<ExternalStanding> extStandings;
			try {
				extStandings = provider.fetchStandings(compCode);
			} catch (RuntimeException ex) {
				log.warn("Standings refresh failed for {} after live update: {}", compCode, ex.getMessage());
				continue;
			}
			Integer updated = transactionTemplate.execute(status -> {
				Competition comp = competitionRepository.findByCodeIgnoreCase(compCode).orElse(null);
				if (comp == null) {
					return 0;
				}
				Season currentSeason = seasonRepository
						.findFirstByCompetitionIdAndProviderAndCurrentTrueOrderByStartDateDesc(comp.getId(), providerName)
						.or(() -> seasonRepository.findFirstByCompetitionIdAndCurrentTrueOrderByStartDateDesc(comp.getId()))
						.orElse(null);
				if (currentSeason == null) {
					return 0;
				}
				return upsertStandingsAndNotify(providerName, comp, currentSeason, extStandings, now);
			});
			standingsChanged += (updated != null ? updated : 0);
		}

		return new SyncSummaryResponse(
				providerName,
				"LIVE",
				incomingByExternalId.size(),
				matchesChanged,
				standingsChanged,
				Instant.now()
		);
	}

	public SyncSummaryResponse triggerSimulatorTick(boolean forceGoal) {
		if (!providerRegistry.isSimulatedMode()) {
			throw new IllegalArgumentException("Simulator tick is only available when app.provider.mode=simulated.");
		}
		providerRegistry.simulatedProvider().advanceSimulationTick(forceGoal);
		return syncLiveMatches();
	}

	private List<Long> reconcileMissingLiveMatches(
			FootballDataProvider provider,
			List<Match> dbLiveMatches,
			Map<String, ExternalMatch> incomingByExternalId,
			Instant now
	) {
		if (dbLiveMatches.isEmpty()) {
			return List.of();
		}
		List<Match> missingLiveMatches = dbLiveMatches.stream()
				.filter(m -> !incomingByExternalId.containsKey(m.getExternalId()))
				.toList();
		if (missingLiveMatches.isEmpty()) {
			return List.of();
		}

		List<Match> unresolvedAfterSingleLookup = new ArrayList<>();
		for (Match missing : missingLiveMatches) {
			try {
				Optional<ExternalMatch> refreshed = provider.fetchMatch(missing.getExternalId());
				if (refreshed.isPresent()) {
					incomingByExternalId.put(refreshed.get().externalId(), refreshed.get());
					continue;
				}
			} catch (RuntimeException ex) {
				log.warn("Single-match live reconciliation failed for {} ({}): {}",
						missing.getExternalId(), missing.getCompetition().getCode(), ex.getMessage());
			}
			unresolvedAfterSingleLookup.add(missing);
		}

		if (!unresolvedAfterSingleLookup.isEmpty()) {
			Set<String> unresolvedIds = unresolvedAfterSingleLookup.stream()
					.map(Match::getExternalId)
					.collect(Collectors.toSet());
			Set<String> affectedCompetitions = unresolvedAfterSingleLookup.stream()
					.map(m -> m.getCompetition().getCode())
					.collect(Collectors.toCollection(LinkedHashSet::new));

			for (String compCode : affectedCompetitions) {
				try {
					List<ExternalMatch> compMatches = provider.fetchMatches(compCode);
					for (ExternalMatch m : compMatches) {
						if (unresolvedIds.contains(m.externalId())) {
							incomingByExternalId.put(m.externalId(), m);
						}
					}
				} catch (RuntimeException ex) {
					log.warn("Competition live reconciliation failed for {}: {}", compCode, ex.getMessage());
				}
			}
		}

		Instant staleCutoff = now.minus(STALE_LIVE_FALLBACK_AGE);
		List<Long> expiredStaleIds = new ArrayList<>();
		for (Match missing : missingLiveMatches) {
			if (!incomingByExternalId.containsKey(missing.getExternalId())
					&& missing.getUtcDate() != null
					&& missing.getUtcDate().isBefore(staleCutoff)) {
				log.info("Finalizing stale live match {} ({}) absent from provider feed after >{}h",
						missing.getExternalId(), missing.getCompetition().getCode(), STALE_LIVE_FALLBACK_AGE.toHours());
				expiredStaleIds.add(missing.getId());
			}
		}
		return expiredStaleIds;
	}

	private Competition upsertCompetition(String provider, ExternalCompetition ext, Instant now) {
		Competition comp = competitionRepository.findByProviderAndExternalId(provider, ext.externalId())
				.or(() -> competitionRepository.findByCodeIgnoreCase(ext.code()))
				.orElse(null);

		if (comp == null) {
			comp = new Competition(provider, ext.externalId(), ext.code().toUpperCase(), ext.name(), ext.areaName(), ext.emblemUrl(), now);
		} else if (!provider.equals(comp.getProvider()) || !ext.externalId().equals(comp.getExternalId())) {
			comp.adoptProvider(provider, ext.externalId(), ext.name(), ext.areaName(), ext.emblemUrl(), now);
		} else {
			comp.updateDetails(ext.name(), ext.areaName(), ext.emblemUrl(), now);
		}
		return competitionRepository.save(comp);
	}

	private Season upsertSeason(String provider, Competition competition, ExternalSeason ext, Instant now) {
		Season season = seasonRepository.findByProviderAndExternalId(provider, ext.externalId()).orElse(null);
		if (season == null) {
			season = new Season(competition, provider, ext.externalId(), ext.startDate(), ext.endDate(), ext.currentMatchday(), true, now);
		} else {
			season.updateDetails(ext.startDate(), ext.endDate(), ext.currentMatchday(), true, now);
		}
		return seasonRepository.save(season);
	}

	private Team upsertTeam(String provider, ExternalTeam ext, Instant now) {
		Team team = teamRepository.findByProviderAndExternalId(provider, ext.externalId()).orElse(null);
		if (team == null) {
			team = new Team(provider, ext.externalId(), ext.name(), ext.shortName(), ext.tla(), ext.crestUrl(), now);
		} else {
			team.updateDetails(ext.name(), ext.shortName(), ext.tla(), ext.crestUrl(), now);
		}
		return teamRepository.save(team);
	}

	private boolean upsertMatchAndNotify(
			String provider,
			Competition competition,
			Season season,
			ExternalMatch ext,
			Instant now
	) {
		Team homeTeam = upsertTeam(provider, ext.homeTeam(), now);
		Team awayTeam = upsertTeam(provider, ext.awayTeam(), now);

		Match match = matchRepository.findByProviderAndExternalId(provider, ext.externalId()).orElse(null);
		boolean changed;

		if (match == null) {
			match = new Match(
					provider, ext.externalId(), competition, season, homeTeam, awayTeam,
					ext.matchday(), ext.status(), ext.minute(),
					ext.homeScore(), ext.awayScore(), ext.halfTimeHomeScore(), ext.halfTimeAwayScore(),
					ext.utcDate(), now
			);
			changed = true;
		} else {
			changed = match.applyUpdate(
					ext.matchday(), ext.status(), ext.minute(),
					ext.homeScore(), ext.awayScore(), ext.halfTimeHomeScore(), ext.halfTimeAwayScore(),
					ext.utcDate(), now
			);
		}

		match = matchRepository.save(match);
		List<MatchStatistic> savedStats = upsertMatchStatistics(match, homeTeam, awayTeam, ext.statistics(), now);

		if (changed) {
			eventPublisher.publishEvent(new MatchUpdatedEvent(
					competition.getCode(),
					dtoMapper.toMatch(match, savedStats)
			));
		}
		return changed;
	}

	private List<MatchStatistic> upsertMatchStatistics(
			Match match,
			Team homeTeam,
			Team awayTeam,
			List<ExternalMatchStat> extStats,
			Instant now
	) {
		if (extStats == null || extStats.isEmpty()) {
			return matchStatisticRepository.findByMatchId(match.getId());
		}
		List<MatchStatistic> result = new ArrayList<>();
		for (ExternalMatchStat s : extStats) {
			Team targetTeam = homeTeam.getExternalId().equals(s.teamExternalId()) ? homeTeam
					: (awayTeam.getExternalId().equals(s.teamExternalId()) ? awayTeam : null);
			if (targetTeam == null) {
				continue;
			}
			MatchStatistic stat = matchStatisticRepository.findByMatchIdAndTeamId(match.getId(), targetTeam.getId()).orElse(null);
			if (stat == null) {
				stat = new MatchStatistic(
						match, targetTeam, s.possessionPct(), s.shotsTotal(), s.shotsOnTarget(),
						s.corners(), s.fouls(), s.yellowCards(), s.redCards(), now
				);
			} else {
				stat.updateStats(
						s.possessionPct(), s.shotsTotal(), s.shotsOnTarget(),
						s.corners(), s.fouls(), s.yellowCards(), s.redCards(), now
				);
			}
			result.add(matchStatisticRepository.save(stat));
		}
		return result;
	}

	private int upsertStandingsAndNotify(
			String provider,
			Competition competition,
			Season season,
			List<ExternalStanding> extStandings,
			Instant now
	) {
		if (extStandings == null || extStandings.isEmpty()) {
			return 0;
		}
		int changedCount = 0;
		for (ExternalStanding ext : extStandings) {
			Team team = upsertTeam(provider, ext.team(), now);
			Standing standing = standingRepository.findBySeasonIdAndTeamId(season.getId(), team.getId()).orElse(null);
			String incomingForm = StandingZoneResolver.normalizeForm(ext.form());
			if (standing == null) {
				standing = new Standing(
						season, team, ext.position(), ext.groupName(), ext.groupOrder(),
						ext.playedGames(), ext.won(), ext.draw(), ext.lost(),
						ext.points(), ext.goalsFor(), ext.goalsAgainst(), ext.goalDifference(),
						incomingForm, ext.zoneCode(), ext.zoneLabel(), now
				);
				changedCount++;
			} else {
				String effectiveForm = incomingForm != null
						? incomingForm
						: StandingZoneResolver.normalizeForm(standing.getForm());
				if (standing.applyUpdate(
						ext.position(), ext.groupName(), ext.groupOrder(),
						ext.playedGames(), ext.won(), ext.draw(), ext.lost(),
						ext.points(), ext.goalsFor(), ext.goalsAgainst(), ext.goalDifference(),
						effectiveForm, ext.zoneCode(), ext.zoneLabel(), now
				)) {
					changedCount++;
				}
			}
			standingRepository.save(standing);
		}

		if (changedCount > 0) {
			List<StandingResponse> table = standingRepository.findBySeasonIdOrderByGroupOrderAscPositionAsc(season.getId())
					.stream()
					.map(dtoMapper::toStanding)
					.toList();
			eventPublisher.publishEvent(new StandingsUpdatedEvent(competition.getCode(), table));
		}
		return changedCount;
	}

	private record PersistenceResult(int matchesChanged, int standingsChanged) {}

	private record LiveMatchesWriteResult(int matchesChanged, Set<String> touchedCompetitionCodes) {}
}
