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
import com.rigozdev.pichanguinha_fc.entity.Season;
import com.rigozdev.pichanguinha_fc.entity.Standing;
import com.rigozdev.pichanguinha_fc.entity.SyncLog;
import com.rigozdev.pichanguinha_fc.entity.Team;
import com.rigozdev.pichanguinha_fc.repository.CompetitionRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchStatisticRepository;
import com.rigozdev.pichanguinha_fc.repository.SeasonRepository;
import com.rigozdev.pichanguinha_fc.repository.StandingRepository;
import com.rigozdev.pichanguinha_fc.repository.SyncLogRepository;
import com.rigozdev.pichanguinha_fc.repository.TeamRepository;
import com.rigozdev.pichanguinha_fc.service.LiveEvents.MatchUpdatedEvent;
import com.rigozdev.pichanguinha_fc.service.LiveEvents.StandingsUpdatedEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SyncService {

	private static final Logger log = LoggerFactory.getLogger(SyncService.class);

	private final ProviderRegistry providerRegistry;
	private final AppProperties appProperties;
	private final CompetitionRepository competitionRepository;
	private final SeasonRepository seasonRepository;
	private final TeamRepository teamRepository;
	private final MatchRepository matchRepository;
	private final MatchStatisticRepository matchStatisticRepository;
	private final StandingRepository standingRepository;
	private final SyncLogRepository syncLogRepository;
	private final DtoMapper dtoMapper;
	private final ApplicationEventPublisher eventPublisher;
	private final ObjectProvider<SyncService> selfProvider;

	public SyncService(
			ProviderRegistry providerRegistry,
			AppProperties appProperties,
			CompetitionRepository competitionRepository,
			SeasonRepository seasonRepository,
			TeamRepository teamRepository,
			MatchRepository matchRepository,
			MatchStatisticRepository matchStatisticRepository,
			StandingRepository standingRepository,
			SyncLogRepository syncLogRepository,
			DtoMapper dtoMapper,
			ApplicationEventPublisher eventPublisher,
			ObjectProvider<SyncService> selfProvider
	) {
		this.providerRegistry = providerRegistry;
		this.appProperties = appProperties;
		this.competitionRepository = competitionRepository;
		this.seasonRepository = seasonRepository;
		this.teamRepository = teamRepository;
		this.matchRepository = matchRepository;
		this.matchStatisticRepository = matchStatisticRepository;
		this.standingRepository = standingRepository;
		this.syncLogRepository = syncLogRepository;
		this.dtoMapper = dtoMapper;
		this.eventPublisher = eventPublisher;
		this.selfProvider = selfProvider;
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
		Set<String> existingCodes = competitionRepository.findAll().stream()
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
				missingCodes, providerRegistry.activeProvider().providerName());
		SyncService proxy = selfProvider.getObject();
		for (String code : missingCodes) {
			try {
				proxy.syncCompetition(code);
			} catch (Exception ex) {
				log.warn("Bootstrap sync failed for competition {}: {}", code, ex.getMessage());
			}
		}
	}

	@Transactional
	public SyncSummaryResponse syncCompetition(String competitionCode) {
		String normalizedCode = competitionCode.trim().toUpperCase();
		FootballDataProvider provider = providerRegistry.activeProvider();
		String providerName = provider.providerName();
		Instant startedAt = Instant.now();
		SyncLog syncLog = syncLogRepository.save(new SyncLog(providerName, normalizedCode, "FULL_COMPETITION", startedAt));

		try {
			ExternalCompetition extComp = provider.fetchCompetition(normalizedCode);
			Competition competition = upsertCompetition(providerName, extComp, startedAt);
			Season season = upsertSeason(providerName, competition, extComp.currentSeason(), startedAt);

			List<ExternalMatch> extMatches = provider.fetchMatches(normalizedCode);
			int matchesChanged = 0;
			for (ExternalMatch extMatch : extMatches) {
				if (upsertMatchAndNotify(providerName, competition, season, extMatch, startedAt)) {
					matchesChanged++;
				}
			}

			List<ExternalStanding> extStandings = provider.fetchStandings(normalizedCode);
			int standingsChanged = upsertStandingsAndNotify(providerName, competition, season, extStandings, startedAt);

			syncLog.markSuccess(matchesChanged + standingsChanged, Instant.now());
			syncLogRepository.save(syncLog);

			return new SyncSummaryResponse(
					providerName,
					normalizedCode,
					extMatches.size(),
					matchesChanged,
					standingsChanged,
					Instant.now()
			);
		} catch (RuntimeException ex) {
			syncLog.markFailure(ex.getMessage(), Instant.now());
			syncLogRepository.save(syncLog);
			throw ex;
		}
	}

	@Transactional
	public SyncSummaryResponse syncLiveMatches() {
		FootballDataProvider provider = providerRegistry.activeProvider();
		String providerName = provider.providerName();
		List<String> codes = appProperties.provider().trackedCompetitions();
		if (codes == null || codes.isEmpty()) {
			codes = List.of("PL");
		}
		Instant now = Instant.now();
		List<ExternalMatch> liveMatches = provider.fetchLiveMatches(codes);

		int matchesChanged = 0;
		int standingsChanged = 0;
		Map<String, Competition> touchedCompetitions = new HashMap<>();

		for (ExternalMatch extMatch : liveMatches) {
			Competition comp = competitionRepository.findByCodeIgnoreCase(extMatch.competitionCode()).orElse(null);
			if (comp == null) {
				ExternalCompetition fetched = provider.fetchCompetition(extMatch.competitionCode());
				comp = upsertCompetition(providerName, fetched, now);
			}
			Season season = upsertSeason(providerName, comp, extMatch.season(), now);
			if (upsertMatchAndNotify(providerName, comp, season, extMatch, now)) {
				matchesChanged++;
				touchedCompetitions.put(comp.getCode(), comp);
			}
		}

		for (Competition comp : touchedCompetitions.values()) {
			Season currentSeason = seasonRepository
					.findFirstByCompetitionIdAndCurrentTrueOrderByStartDateDesc(comp.getId())
					.orElse(null);
			if (currentSeason != null) {
				List<ExternalStanding> extStandings = provider.fetchStandings(comp.getCode());
				standingsChanged += upsertStandingsAndNotify(providerName, comp, currentSeason, extStandings, now);
			}
		}

		return new SyncSummaryResponse(providerName, "LIVE", liveMatches.size(), matchesChanged, standingsChanged, Instant.now());
	}

	@Transactional
	public SyncSummaryResponse triggerSimulatorTick(boolean forceGoal) {
		if (!providerRegistry.isSimulatedMode()) {
			throw new IllegalArgumentException("Simulator tick is only available when app.provider.mode=simulated.");
		}
		providerRegistry.simulatedProvider().advanceSimulationTick(forceGoal);
		return syncLiveMatches();
	}

	private Competition upsertCompetition(String provider, ExternalCompetition ext, Instant now) {
		Competition comp = competitionRepository.findByProviderAndExternalId(provider, ext.externalId())
				.or(() -> competitionRepository.findByCodeIgnoreCase(ext.code()))
				.orElse(null);

		if (comp == null) {
			comp = new Competition(provider, ext.externalId(), ext.code().toUpperCase(), ext.name(), ext.areaName(), ext.emblemUrl(), now);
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
}
