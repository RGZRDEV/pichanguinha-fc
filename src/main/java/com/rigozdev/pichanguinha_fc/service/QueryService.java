package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.client.ProviderRegistry;
import com.rigozdev.pichanguinha_fc.dto.CompetitionResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.dto.StandingResponse;
import com.rigozdev.pichanguinha_fc.entity.Competition;
import com.rigozdev.pichanguinha_fc.entity.Match;
import com.rigozdev.pichanguinha_fc.entity.MatchStatistic;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.entity.Season;
import com.rigozdev.pichanguinha_fc.exception.ResourceNotFoundException;
import com.rigozdev.pichanguinha_fc.repository.CompetitionRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchStatisticRepository;
import com.rigozdev.pichanguinha_fc.repository.SeasonRepository;
import com.rigozdev.pichanguinha_fc.repository.StandingRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class QueryService {

	private static final List<MatchStatus> LIVE_STATUSES = List.of(MatchStatus.IN_PLAY, MatchStatus.PAUSED);

	private final ProviderRegistry providerRegistry;
	private final CompetitionRepository competitionRepository;
	private final SeasonRepository seasonRepository;
	private final MatchRepository matchRepository;
	private final MatchStatisticRepository matchStatisticRepository;
	private final StandingRepository standingRepository;
	private final DtoMapper dtoMapper;
	private final StandingsReconciliationService standingsReconciliationService;

	public QueryService(
			ProviderRegistry providerRegistry,
			CompetitionRepository competitionRepository,
			SeasonRepository seasonRepository,
			MatchRepository matchRepository,
			MatchStatisticRepository matchStatisticRepository,
			StandingRepository standingRepository,
			DtoMapper dtoMapper,
			StandingsReconciliationService standingsReconciliationService
	) {
		this.providerRegistry = providerRegistry;
		this.competitionRepository = competitionRepository;
		this.seasonRepository = seasonRepository;
		this.matchRepository = matchRepository;
		this.matchStatisticRepository = matchStatisticRepository;
		this.standingRepository = standingRepository;
		this.dtoMapper = dtoMapper;
		this.standingsReconciliationService = standingsReconciliationService;
	}

	public List<CompetitionResponse> getCompetitions() {
		String activeProvider = activeProviderName();
		List<Competition> competitions = competitionRepository.findByProviderOrderByNameAsc(activeProvider);
		if (competitions.isEmpty()) {
			return List.of();
		}
		List<Long> competitionIds = competitions.stream().map(Competition::getId).toList();
		Map<Long, Season> currentSeasonByCompId = new HashMap<>();
		for (Season season : seasonRepository.findByCompetitionIdInAndProviderAndCurrentTrueOrderByStartDateDesc(
				competitionIds, activeProvider)) {
			currentSeasonByCompId.putIfAbsent(season.getCompetition().getId(), season);
		}
		return competitions.stream()
				.map(c -> dtoMapper.toCompetition(c, currentSeasonByCompId.get(c.getId())))
				.toList();
	}

	public List<MatchResponse> getMatchesByCompetition(String code, MatchStatus status, Integer matchday) {
		Competition comp = competitionRepository.findByCodeIgnoreCase(code)
				.orElseThrow(() -> new ResourceNotFoundException("Competition not found: " + code));
		String provider = comp.getProvider();

		List<Match> matches;
		if (status != null && matchday != null) {
			matches = matchRepository.findByProviderAndCompetitionCodeIgnoreCaseAndStatusAndMatchdayOrderByUtcDateAsc(
					provider, comp.getCode(), status, matchday);
		} else if (status != null) {
			matches = matchRepository.findByProviderAndCompetitionCodeIgnoreCaseAndStatusOrderByUtcDateAsc(
					provider, comp.getCode(), status);
		} else if (matchday != null) {
			matches = matchRepository.findByProviderAndCompetitionCodeIgnoreCaseAndMatchdayOrderByUtcDateAsc(
					provider, comp.getCode(), matchday);
		} else {
			matches = matchRepository.findByProviderAndCompetitionCodeIgnoreCaseOrderByUtcDateAsc(
					provider, comp.getCode());
		}

		return mapMatchesWithStatistics(matches);
	}

	public List<MatchResponse> getLiveMatches() {
		return mapMatchesWithStatistics(
				matchRepository.findByProviderAndStatusInOrderByUtcDateAsc(activeProviderName(), LIVE_STATUSES)
		);
	}

	private List<MatchResponse> mapMatchesWithStatistics(List<Match> matches) {
		if (matches.isEmpty()) {
			return List.of();
		}
		List<Long> matchIds = matches.stream().map(Match::getId).toList();
		Map<Long, List<MatchStatistic>> statsByMatchId = matchStatisticRepository.findByMatchIdIn(matchIds).stream()
				.collect(Collectors.groupingBy(s -> s.getMatch().getId()));
		return matches.stream()
				.map(m -> dtoMapper.toMatch(m, statsByMatchId.getOrDefault(m.getId(), List.of())))
				.toList();
	}

	public MatchResponse getMatchById(Long matchId) {
		Match match = matchRepository.findWithDetailsById(matchId)
				.orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
		return dtoMapper.toMatch(match, matchStatisticRepository.findByMatchId(match.getId()));
	}

	public List<StandingResponse> getStandingsByCompetition(String code) {
		Competition comp = competitionRepository.findByCodeIgnoreCase(code)
				.orElseThrow(() -> new ResourceNotFoundException("Competition not found: " + code));
		Season season = seasonRepository
				.findFirstByCompetitionIdAndProviderAndCurrentTrueOrderByStartDateDesc(comp.getId(), comp.getProvider())
				.orElseThrow(() -> new ResourceNotFoundException("No active season found for competition: " + code));

		List<StandingResponse> rawTable = standingRepository.findBySeasonIdOrderByGroupOrderAscPositionAsc(season.getId()).stream()
				.map(dtoMapper::toStanding)
				.toList();
		return standingsReconciliationService.reconcile(season.getId(), comp.getCode(), rawTable);
	}

	public long countLiveMatches() {
		return matchRepository.countByProviderAndStatusIn(activeProviderName(), LIVE_STATUSES);
	}

	private String activeProviderName() {
		return providerRegistry.activeProvider().providerName();
	}
}
