package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.dto.CompetitionResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.dto.StandingResponse;
import com.rigozdev.pichanguinha_fc.entity.Competition;
import com.rigozdev.pichanguinha_fc.entity.Match;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.entity.Season;
import com.rigozdev.pichanguinha_fc.exception.ResourceNotFoundException;
import com.rigozdev.pichanguinha_fc.repository.CompetitionRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchStatisticRepository;
import com.rigozdev.pichanguinha_fc.repository.SeasonRepository;
import com.rigozdev.pichanguinha_fc.repository.StandingRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class QueryService {

	private static final List<MatchStatus> LIVE_STATUSES = List.of(MatchStatus.IN_PLAY, MatchStatus.PAUSED);

	private final CompetitionRepository competitionRepository;
	private final SeasonRepository seasonRepository;
	private final MatchRepository matchRepository;
	private final MatchStatisticRepository matchStatisticRepository;
	private final StandingRepository standingRepository;
	private final DtoMapper dtoMapper;

	public QueryService(
			CompetitionRepository competitionRepository,
			SeasonRepository seasonRepository,
			MatchRepository matchRepository,
			MatchStatisticRepository matchStatisticRepository,
			StandingRepository standingRepository,
			DtoMapper dtoMapper
	) {
		this.competitionRepository = competitionRepository;
		this.seasonRepository = seasonRepository;
		this.matchRepository = matchRepository;
		this.matchStatisticRepository = matchStatisticRepository;
		this.standingRepository = standingRepository;
		this.dtoMapper = dtoMapper;
	}

	public List<CompetitionResponse> getCompetitions() {
		return competitionRepository.findAllByOrderByNameAsc().stream()
				.map(c -> {
					Season current = seasonRepository
							.findFirstByCompetitionIdAndCurrentTrueOrderByStartDateDesc(c.getId())
							.orElse(null);
					return dtoMapper.toCompetition(c, current);
				})
				.toList();
	}

	public List<MatchResponse> getMatchesByCompetition(String code, MatchStatus status, Integer matchday) {
		Competition comp = competitionRepository.findByCodeIgnoreCase(code)
				.orElseThrow(() -> new ResourceNotFoundException("Competition not found: " + code));

		List<Match> matches;
		if (status != null) {
			matches = matchRepository.findByCompetitionCodeIgnoreCaseAndStatusOrderByUtcDateAsc(comp.getCode(), status);
		} else if (matchday != null) {
			matches = matchRepository.findByCompetitionCodeIgnoreCaseAndMatchdayOrderByUtcDateAsc(comp.getCode(), matchday);
		} else {
			matches = matchRepository.findByCompetitionCodeIgnoreCaseOrderByUtcDateAsc(comp.getCode());
		}

		return matches.stream()
				.map(m -> dtoMapper.toMatch(m, matchStatisticRepository.findByMatchId(m.getId())))
				.toList();
	}

	public List<MatchResponse> getLiveMatches() {
		return matchRepository.findByStatusInOrderByUtcDateAsc(LIVE_STATUSES).stream()
				.map(m -> dtoMapper.toMatch(m, matchStatisticRepository.findByMatchId(m.getId())))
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
				.findFirstByCompetitionIdAndCurrentTrueOrderByStartDateDesc(comp.getId())
				.orElseThrow(() -> new ResourceNotFoundException("No active season found for competition: " + code));

		return standingRepository.findBySeasonIdOrderByGroupOrderAscPositionAsc(season.getId()).stream()
				.map(dtoMapper::toStanding)
				.toList();
	}

	public long countLiveMatches() {
		return matchRepository.countByStatusIn(LIVE_STATUSES);
	}
}
