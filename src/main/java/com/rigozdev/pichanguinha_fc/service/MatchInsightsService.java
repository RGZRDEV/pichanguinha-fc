package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.client.FootballDataProvider.ExternalCompetitionLeaders;
import com.rigozdev.pichanguinha_fc.client.FootballDataProvider.ExternalMatchInsights;
import com.rigozdev.pichanguinha_fc.client.ProviderRegistry;
import com.rigozdev.pichanguinha_fc.dto.CompetitionLeadersResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.StatCategory;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.StatMetric;
import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchStatisticResponse;
import com.rigozdev.pichanguinha_fc.entity.Competition;
import com.rigozdev.pichanguinha_fc.entity.Match;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.exception.ResourceNotFoundException;
import com.rigozdev.pichanguinha_fc.repository.CompetitionRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchStatisticRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class MatchInsightsService {

	private static final Duration LIVE_DETAIL_TTL = Duration.ofSeconds(20);
	private static final Duration UPCOMING_DETAIL_TTL = Duration.ofMinutes(5);
	private static final Duration FINISHED_DETAIL_TTL = Duration.ofHours(6);
	private static final Duration LEADERS_TTL = Duration.ofMinutes(15);
	private static final int MAX_CACHE_ENTRIES = 256;

	private final MatchRepository matchRepository;
	private final MatchStatisticRepository matchStatisticRepository;
	private final CompetitionRepository competitionRepository;
	private final ProviderRegistry providerRegistry;
	private final DtoMapper dtoMapper;

	private final Map<Long, CachedEntry<MatchDetailResponse>> detailCache = new ConcurrentHashMap<>();
	private final Map<String, CachedEntry<CompetitionLeadersResponse>> leadersCache = new ConcurrentHashMap<>();

	public MatchInsightsService(
			MatchRepository matchRepository,
			MatchStatisticRepository matchStatisticRepository,
			CompetitionRepository competitionRepository,
			ProviderRegistry providerRegistry,
			DtoMapper dtoMapper
	) {
		this.matchRepository = matchRepository;
		this.matchStatisticRepository = matchStatisticRepository;
		this.competitionRepository = competitionRepository;
		this.providerRegistry = providerRegistry;
		this.dtoMapper = dtoMapper;
	}

	public MatchDetailResponse getMatchDetail(Long matchId) {
		Match match = matchRepository.findWithDetailsById(matchId)
				.orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));

		Instant now = Instant.now();
		Duration ttl = resolveDetailTtl(match.getStatus());
		CachedEntry<MatchDetailResponse> cached = detailCache.get(matchId);
		if (cached != null && Duration.between(cached.cachedAt(), now).compareTo(ttl) < 0) {
			return cached.value();
		}

		MatchResponse matchDto = dtoMapper.toMatch(match, matchStatisticRepository.findByMatchId(match.getId()));
		Optional<ExternalMatchInsights> external = providerRegistry.activeProvider()
				.fetchMatchInsights(match.getCompetition().getCode(), match.getExternalId());

		List<StatCategory> statCategories = external
				.map(ExternalMatchInsights::statCategories)
				.filter(list -> list != null && !list.isEmpty())
				.orElseGet(() -> buildFallbackCategories(matchDto));

		MatchDetailResponse response = new MatchDetailResponse(
				matchDto,
				external.map(ExternalMatchInsights::venueInfo).orElse(null),
				statCategories,
				external.map(ExternalMatchInsights::events).orElse(List.of()),
				external.map(ExternalMatchInsights::lineups).orElse(List.of()),
				external.map(ExternalMatchInsights::recentForm).orElse(List.of()),
				now
		);

		evictIfOversized(detailCache, now, FINISHED_DETAIL_TTL);
		detailCache.put(matchId, new CachedEntry<>(response, now));
		return response;
	}

	public CompetitionLeadersResponse getCompetitionLeaders(String competitionCode) {
		Competition comp = competitionRepository.findByCodeIgnoreCase(competitionCode)
				.orElseThrow(() -> new ResourceNotFoundException("Competition not found: " + competitionCode));

		String key = comp.getCode().toUpperCase(Locale.ROOT);
		Instant now = Instant.now();
		CachedEntry<CompetitionLeadersResponse> cached = leadersCache.get(key);
		if (cached != null && Duration.between(cached.cachedAt(), now).compareTo(LEADERS_TTL) < 0) {
			return cached.value();
		}

		Optional<ExternalCompetitionLeaders> external = providerRegistry.activeProvider()
				.fetchCompetitionLeaders(key);

		CompetitionLeadersResponse response = new CompetitionLeadersResponse(
				comp.getCode(),
				comp.getName(),
				external.map(ExternalCompetitionLeaders::topScorers).orElse(List.of()),
				external.map(ExternalCompetitionLeaders::topAssists).orElse(List.of()),
				now
		);

		leadersCache.put(key, new CachedEntry<>(response, now));
		return response;
	}

	private Duration resolveDetailTtl(MatchStatus status) {
		if (status == null) {
			return UPCOMING_DETAIL_TTL;
		}
		if (status.isLive()) {
			return LIVE_DETAIL_TTL;
		}
		if (status == MatchStatus.FINISHED) {
			return FINISHED_DETAIL_TTL;
		}
		return UPCOMING_DETAIL_TTL;
	}

	private List<StatCategory> buildFallbackCategories(MatchResponse match) {
		if (match.statistics() == null || match.statistics().size() < 2) {
			return List.of();
		}
		MatchStatisticResponse home = match.statistics().stream()
				.filter(s -> s.teamId().equals(match.homeTeam().id()))
				.findFirst()
				.orElse(null);
		MatchStatisticResponse away = match.statistics().stream()
				.filter(s -> s.teamId().equals(match.awayTeam().id()))
				.findFirst()
				.orElse(null);
		if (home == null || away == null) {
			return List.of();
		}

		List<StatCategory> categories = new ArrayList<>();
		List<StatMetric> attack = new ArrayList<>();
		if (home.possessionPct() != null || away.possessionPct() != null) {
			int hp = home.possessionPct() != null ? home.possessionPct() : 50;
			int ap = away.possessionPct() != null ? away.possessionPct() : 50;
			attack.add(new StatMetric("possessionPct", "Posesión", hp + "%", ap + "%", pct(hp, ap)));
		}
		addBasicInt(attack, "totalShots", "Remates totales", home.shotsTotal(), away.shotsTotal());
		addBasicInt(attack, "shotsOnTarget", "Remates al arco", home.shotsOnTarget(), away.shotsOnTarget());
		addBasicInt(attack, "wonCorners", "Tiros de esquina", home.corners(), away.corners());
		if (!attack.isEmpty()) {
			categories.add(new StatCategory("ATTACK", "Ataque", attack));
		}

		List<StatMetric> discipline = new ArrayList<>();
		addBasicInt(discipline, "foulsCommitted", "Faltas cometidas", home.fouls(), away.fouls());
		addBasicInt(discipline, "yellowCards", "Tarjetas amarillas", home.yellowCards(), away.yellowCards());
		addBasicInt(discipline, "redCards", "Tarjetas rojas", home.redCards(), away.redCards());
		if (!discipline.isEmpty()) {
			categories.add(new StatCategory("DISCIPLINE", "Disciplina", discipline));
		}
		return categories;
	}

	private static void addBasicInt(List<StatMetric> list, String key, String label, Integer h, Integer a) {
		if (h == null && a == null) return;
		int hv = h != null ? h : 0;
		int av = a != null ? a : 0;
		list.add(new StatMetric(key, label, String.valueOf(hv), String.valueOf(av), pct(hv, av)));
	}

	private static double pct(int h, int a) {
		int total = h + a;
		return total <= 0 ? 50.0 : Math.round((h * 1000.0) / total) / 10.0;
	}

	private static <K, V> void evictIfOversized(Map<K, CachedEntry<V>> cache, Instant now, Duration maxAge) {
		if (cache.size() >= MAX_CACHE_ENTRIES) {
			cache.entrySet().removeIf(e -> Duration.between(e.getValue().cachedAt(), now).compareTo(maxAge) >= 0);
			if (cache.size() >= MAX_CACHE_ENTRIES) {
				cache.clear();
			}
		}
	}

	private record CachedEntry<T>(T value, Instant cachedAt) {}
}
