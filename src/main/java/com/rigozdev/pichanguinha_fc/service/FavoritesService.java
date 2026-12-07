package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.client.ProviderRegistry;
import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.dto.TeamResponse;
import com.rigozdev.pichanguinha_fc.entity.Match;
import com.rigozdev.pichanguinha_fc.entity.MatchStatistic;
import com.rigozdev.pichanguinha_fc.entity.Team;
import com.rigozdev.pichanguinha_fc.entity.UserFavoriteTeam;
import com.rigozdev.pichanguinha_fc.exception.ResourceNotFoundException;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchStatisticRepository;
import com.rigozdev.pichanguinha_fc.repository.TeamRepository;
import com.rigozdev.pichanguinha_fc.repository.UserFavoriteTeamRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FavoritesService {

	private static final int MAX_SEARCH_LIMIT = 50;
	private static final int MAX_QUERY_LENGTH = 80;

	private final UserFavoriteTeamRepository favoriteTeamRepository;
	private final TeamRepository teamRepository;
	private final MatchRepository matchRepository;
	private final MatchStatisticRepository matchStatisticRepository;
	private final ProviderRegistry providerRegistry;
	private final DtoMapper dtoMapper;

	public FavoritesService(
			UserFavoriteTeamRepository favoriteTeamRepository,
			TeamRepository teamRepository,
			MatchRepository matchRepository,
			MatchStatisticRepository matchStatisticRepository,
			ProviderRegistry providerRegistry,
			DtoMapper dtoMapper
	) {
		this.favoriteTeamRepository = favoriteTeamRepository;
		this.teamRepository = teamRepository;
		this.matchRepository = matchRepository;
		this.matchStatisticRepository = matchStatisticRepository;
		this.providerRegistry = providerRegistry;
		this.dtoMapper = dtoMapper;
	}

	@Transactional(readOnly = true)
	public List<TeamResponse> searchTeams(String query, int limit) {
		String cleanQuery = sanitizeQuery(query);
		int safeLimit = Math.max(1, Math.min(limit, MAX_SEARCH_LIMIT));
		String provider = activeProviderName();
		return teamRepository.searchByProvider(provider, cleanQuery, PageRequest.of(0, safeLimit)).stream()
				.map(dtoMapper::toTeam)
				.toList();
	}

	@Transactional(readOnly = true)
	public List<TeamResponse> getFavoriteTeams(UUID userId) {
		return favoriteTeamRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
				.map(UserFavoriteTeam::getTeam)
				.map(dtoMapper::toTeam)
				.toList();
	}

	@Transactional
	public TeamResponse addFavoriteTeam(UUID userId, Long teamId) {
		Team team = teamRepository.findById(teamId)
				.orElseThrow(() -> new ResourceNotFoundException("Team not found: " + teamId));
		if (!favoriteTeamRepository.existsByUserIdAndTeamId(userId, teamId)) {
			favoriteTeamRepository.save(new UserFavoriteTeam(userId, team, Instant.now()));
		}
		return dtoMapper.toTeam(team);
	}

	@Transactional
	public void removeFavoriteTeam(UUID userId, Long teamId) {
		favoriteTeamRepository.deleteByUserIdAndTeamId(userId, teamId);
	}

	@Transactional(readOnly = true)
	public List<MatchResponse> getFavoriteMatches(UUID userId) {
		List<Long> teamIds = favoriteTeamRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
				.map(fav -> fav.getTeam().getId())
				.toList();
		if (teamIds.isEmpty()) {
			return List.of();
		}

		List<Match> matches = matchRepository.findByProviderAndTeamIdsOrderByUtcDateAsc(
				activeProviderName(),
				teamIds
		);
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

	private String activeProviderName() {
		return providerRegistry.activeProvider().providerName();
	}

	private static String sanitizeQuery(String query) {
		if (query == null) {
			return null;
		}
		String trimmed = query.trim();
		if (trimmed.isEmpty()) {
			return null;
		}
		return trimmed.length() > MAX_QUERY_LENGTH
				? trimmed.substring(0, MAX_QUERY_LENGTH)
				: trimmed;
	}
}
