package com.rigozdev.pichanguinha_fc.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalCompetition;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatch;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalSeason;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalStanding;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalTeam;
import com.rigozdev.pichanguinha_fc.config.AppProperties;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.exception.ExternalProviderException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class FootballDataOrgClient implements FootballDataProvider {

	public static final String PROVIDER_NAME = "football-data-org";
	private static final int FREE_TIER_MAX_CALLS_PER_MINUTE = 9;
	private static final long QUOTA_WINDOW_MS = 60_000L;
	private static final long MAX_QUOTA_WAIT_MS = 62_000L;
	private static final Duration COMPETITION_CACHE_TTL = Duration.ofHours(6);
	private static final int MATCH_WINDOW_DAYS_BACK = 7;
	private static final int MATCH_WINDOW_DAYS_AHEAD = 14;
	private static final Logger log = LoggerFactory.getLogger(FootballDataOrgClient.class);

	private final RestClient restClient;
	private final String apiKey;
	private final Clock clock;
	private final boolean waitForQuota;
	private final Deque<Long> callTimestamps = new ArrayDeque<>();
	private final Map<String, CachedCompetition> competitionCache = new ConcurrentHashMap<>();

	@Autowired
	public FootballDataOrgClient(AppProperties appProperties) {
		var cfg = appProperties.provider().footballData();
		this.apiKey = cfg != null && cfg.apiKey() != null ? cfg.apiKey().trim() : "";
		String baseUrl = cfg != null && cfg.baseUrl() != null && !cfg.baseUrl().isBlank()
				? cfg.baseUrl()
				: "https://api.football-data.org/v4";
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(5));
		factory.setReadTimeout(Duration.ofSeconds(12));
		this.restClient = RestClient.builder()
				.requestFactory(factory)
				.baseUrl(baseUrl)
				.defaultHeader("Accept", "application/json")
				.build();
		this.clock = Clock.systemUTC();
		this.waitForQuota = true;
	}

	// Package-private constructors for unit tests with custom RestClient / Clock
	FootballDataOrgClient(RestClient restClient, String apiKey) {
		this(restClient, apiKey, Clock.systemUTC(), false);
	}

	FootballDataOrgClient(RestClient restClient, String apiKey, Clock clock, boolean waitForQuota) {
		this.restClient = restClient;
		this.apiKey = apiKey != null ? apiKey : "";
		this.clock = clock;
		this.waitForQuota = waitForQuota;
	}

	@Override
	public String providerName() {
		return PROVIDER_NAME;
	}

	@Override
	public boolean standingsIncludeLiveMatches() {
		return true;
	}

	public boolean hasApiKey() {
		return !apiKey.isBlank();
	}

	@Override
	public ExternalCompetition fetchCompetition(String competitionCode) {
		String normalizedCode = normalizeCode(competitionCode);
		CachedCompetition cached = competitionCache.get(normalizedCode);
		Instant now = clock.instant();
		if (cached != null && Duration.between(cached.cachedAt(), now).compareTo(COMPETITION_CACHE_TTL) < 0) {
			return cached.competition();
		}

		FdCompetitionPayload payload = executeGet("/competitions/{code}", FdCompetitionPayload.class, normalizedCode);
		if (payload == null) {
			throw new ExternalProviderException("Empty competition payload for " + normalizedCode);
		}
		ExternalCompetition mapped = new ExternalCompetition(
				String.valueOf(payload.id()),
				normalizeCode(payload.code() != null ? payload.code() : normalizedCode),
				truncate(nonBlank(payload.name(), normalizedCode), 120),
				truncate(payload.area() != null ? nonBlank(payload.area().name(), "Unknown") : "Unknown", 80),
				truncate(payload.emblem(), 512),
				mapSeason(payload.currentSeason())
		);
		competitionCache.put(normalizedCode, new CachedCompetition(mapped, now));
		return mapped;
	}

	@Override
	public List<ExternalMatch> fetchMatches(String competitionCode) {
		String normalizedCode = normalizeCode(competitionCode);
		LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
		LocalDate dateFrom = today.minusDays(MATCH_WINDOW_DAYS_BACK);
		LocalDate dateTo = today.plusDays(MATCH_WINDOW_DAYS_AHEAD);

		FdMatchesEnvelope envelope = executeGet(
				"/competitions/{code}/matches?dateFrom={dateFrom}&dateTo={dateTo}",
				FdMatchesEnvelope.class,
				normalizedCode,
				dateFrom.toString(),
				dateTo.toString()
		);
		if (envelope == null || envelope.matches() == null) {
			return List.of();
		}
		return envelope.matches().stream()
				.map(m -> mapMatch(m, normalizedCode))
				.toList();
	}

	@Override
	public List<ExternalMatch> fetchLiveMatches(List<String> competitionCodes) {
		if (competitionCodes == null || competitionCodes.isEmpty()) {
			return List.of();
		}
		String codesParam = competitionCodes.stream()
				.map(FootballDataOrgClient::normalizeCode)
				.filter(c -> !c.isBlank())
				.distinct()
				.reduce((a, b) -> a + "," + b)
				.orElse("");
		if (codesParam.isBlank()) {
			return List.of();
		}
		FdMatchesEnvelope envelope = executeGet(
				"/matches?competitions={codes}&status=LIVE,IN_PLAY,PAUSED",
				FdMatchesEnvelope.class,
				codesParam
		);
		if (envelope == null || envelope.matches() == null) {
			return List.of();
		}
		String fallbackCode = normalizeCode(competitionCodes.getFirst());
		return envelope.matches().stream()
				.map(m -> mapMatch(m, m.competition() != null ? m.competition().code() : fallbackCode))
				.toList();
	}

	@Override
	public Optional<ExternalMatch> fetchMatch(String externalMatchId) {
		if (externalMatchId == null || externalMatchId.isBlank()) {
			return Optional.empty();
		}
		FdMatch match = executeGet("/matches/{id}", FdMatch.class, externalMatchId.trim());
		if (match == null) {
			return Optional.empty();
		}
		String compCode = match.competition() != null && match.competition().code() != null
				? normalizeCode(match.competition().code())
				: "UNKNOWN";
		return Optional.of(mapMatch(match, compCode));
	}

	@Override
	public List<ExternalStanding> fetchStandings(String competitionCode) {
		String normalizedCode = normalizeCode(competitionCode);
		FdStandingsEnvelope envelope = executeGet(
				"/competitions/{code}/standings",
				FdStandingsEnvelope.class,
				normalizedCode
		);
		if (envelope == null || envelope.standings() == null) {
			return List.of();
		}
		cacheCompetitionFromStandings(normalizedCode, envelope);

		List<FdStandingGroup> totalGroups = envelope.standings().stream()
				.filter(s -> s != null && "TOTAL".equalsIgnoreCase(s.type()) && s.table() != null && !s.table().isEmpty())
				.toList();
		if (totalGroups.isEmpty()) {
			return List.of();
		}

		boolean multiGroup = totalGroups.size() > 1;
		Set<String> seenTeamIds = new HashSet<>();
		List<ExternalStanding> allStandings = new ArrayList<>();
		int groupOrder = 0;

		for (FdStandingGroup group : totalGroups) {
			String rawGroupName = group.group() != null ? group.group().replace('_', ' ') : null;
			String formattedGroupName = multiGroup
					? StandingZoneResolver.formatGroupName(normalizedCode, rawGroupName, null)
					: null;
			int groupSize = group.table().size();

			for (FdStandingRow row : group.table()) {
				if (row == null || row.team() == null) {
					continue;
				}
				ExternalTeam team = mapTeam(row.team());
				if (!seenTeamIds.add(team.externalId())) {
					continue;
				}
				StandingZoneResolver.ResolvedZone zone = StandingZoneResolver.resolve(
						normalizedCode, row.position(), groupSize, null
				);
				allStandings.add(new ExternalStanding(
						row.position(),
						formattedGroupName,
						multiGroup ? groupOrder : 0,
						team,
						row.playedGames(),
						row.won(),
						row.draw(),
						row.lost(),
						row.points(),
						row.goalsFor(),
						row.goalsAgainst(),
						row.goalDifference(),
						StandingZoneResolver.normalizeForm(row.form()),
						zone.zoneCode(),
						zone.zoneLabel()
				));
			}
			groupOrder++;
		}

		return allStandings;
	}

	private void cacheCompetitionFromStandings(String normalizedCode, FdStandingsEnvelope envelope) {
		if (envelope.competition() == null || envelope.season() == null) {
			return;
		}
		FdCompetitionRef ref = envelope.competition();
		String areaName = envelope.area() != null ? nonBlank(envelope.area().name(), "Unknown") : "Unknown";
		ExternalCompetition mapped = new ExternalCompetition(
				String.valueOf(ref.id()),
				normalizeCode(ref.code() != null ? ref.code() : normalizedCode),
				truncate(nonBlank(ref.name(), normalizedCode), 120),
				truncate(areaName, 80),
				truncate(ref.emblem(), 512),
				mapSeason(envelope.season())
		);
		competitionCache.put(normalizedCode, new CachedCompetition(mapped, clock.instant()));
	}

	private <T> T executeGet(String uriTemplate, Class<T> responseType, Object... uriVars) {
		if (apiKey.isBlank()) {
			throw new ExternalProviderException("FOOTBALL_DATA_API_KEY is not configured.");
		}
		enforceQuota();
		try {
			return restClient.get()
					.uri(uriTemplate, uriVars)
					.header("X-Auth-Token", apiKey)
					.retrieve()
					.body(responseType);
		} catch (RestClientException ex) {
			log.warn("football-data.org request failed for {}: {}", uriTemplate, ex.getMessage());
			throw new ExternalProviderException("Failed to fetch data from football-data.org: " + ex.getMessage(), ex);
		}
	}

	private synchronized void enforceQuota() {
		long now = clock.millis();
		pruneExpiredQuotaEntries(now);

		if (callTimestamps.size() >= FREE_TIER_MAX_CALLS_PER_MINUTE) {
			if (!waitForQuota) {
				throw new ExternalProviderException("Local rate-limit guard triggered for football-data.org free tier.");
			}
			Long oldest = callTimestamps.peekFirst();
			long sleepMs = oldest != null ? Math.max(250L, (oldest + QUOTA_WINDOW_MS) - now + 250L) : 1_000L;
			if (sleepMs > MAX_QUOTA_WAIT_MS) {
				throw new ExternalProviderException("Local rate-limit guard triggered for football-data.org free tier.");
			}
			log.info("Pacing football-data.org request by {}ms to respect 10 req/min free-tier quota.", sleepMs);
			try {
				Thread.sleep(sleepMs);
			} catch (InterruptedException ie) {
				Thread.currentThread().interrupt();
				throw new ExternalProviderException("Interrupted while waiting for football-data.org quota slot.", ie);
			}
			now = clock.millis();
			pruneExpiredQuotaEntries(now);
		}

		callTimestamps.addLast(now);
	}

	private void pruneExpiredQuotaEntries(long now) {
		while (!callTimestamps.isEmpty() && now - callTimestamps.peekFirst() >= QUOTA_WINDOW_MS) {
			callTimestamps.pollFirst();
		}
	}

	private ExternalSeason mapSeason(FdSeason season) {
		LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
		if (season == null) {
			return new ExternalSeason("season-" + today.getYear(), today.minusMonths(3), today.plusMonths(6), 1);
		}
		return new ExternalSeason(
				String.valueOf(season.id()),
				season.startDate() != null ? LocalDate.parse(season.startDate()) : today.minusMonths(3),
				season.endDate() != null ? LocalDate.parse(season.endDate()) : today.plusMonths(6),
				season.currentMatchday()
		);
	}

	private ExternalTeam mapTeam(FdTeam team) {
		if (team == null) {
			return new ExternalTeam("unknown", "Unknown", "Unknown", "UNK", null);
		}
		String fullName = truncate(nonBlank(team.name(), "Unknown"), 120);
		String shortName = truncate(nonBlank(team.shortName(), fullName), 80);
		return new ExternalTeam(
				String.valueOf(team.id()),
				fullName,
				shortName,
				truncate(team.tla(), 10),
				truncate(team.crest(), 512)
		);
	}

	private ExternalMatch mapMatch(FdMatch match, String fallbackCompCode) {
		String compCode = match.competition() != null && match.competition().code() != null
				? normalizeCode(match.competition().code())
				: normalizeCode(fallbackCompCode);
		Integer homeScore = match.score() != null && match.score().fullTime() != null ? match.score().fullTime().home() : null;
		Integer awayScore = match.score() != null && match.score().fullTime() != null ? match.score().fullTime().away() : null;
		Integer htHome = match.score() != null && match.score().halfTime() != null ? match.score().halfTime().home() : null;
		Integer htAway = match.score() != null && match.score().halfTime() != null ? match.score().halfTime().away() : null;

		return new ExternalMatch(
				String.valueOf(match.id()),
				compCode,
				mapSeason(match.season()),
				mapTeam(match.homeTeam()),
				mapTeam(match.awayTeam()),
				match.matchday(),
				MatchStatus.fromExternal(match.status()),
				match.minute(),
				homeScore,
				awayScore,
				htHome,
				htAway,
				match.utcDate() != null ? Instant.parse(match.utcDate()) : clock.instant(),
				List.of()
		);
	}

	private static String normalizeCode(String code) {
		return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
	}

	private static String nonBlank(String value, String fallback) {
		return (value != null && !value.isBlank()) ? value.trim() : fallback;
	}

	private static String truncate(String value, int maxLen) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
	}

	private record CachedCompetition(ExternalCompetition competition, Instant cachedAt) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record FdArea(String name) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record FdSeason(long id, String startDate, String endDate, Integer currentMatchday) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record FdCompetitionPayload(long id, String code, String name, String emblem, FdArea area, FdSeason currentSeason) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record FdCompetitionRef(long id, String code, String name, String emblem) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record FdTeam(long id, String name, String shortName, String tla, String crest) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record FdScorePair(Integer home, Integer away) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record FdScore(FdScorePair fullTime, FdScorePair halfTime) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record FdMatch(
			long id,
			FdCompetitionRef competition,
			FdSeason season,
			String utcDate,
			String status,
			Integer minute,
			Integer matchday,
			FdTeam homeTeam,
			FdTeam awayTeam,
			FdScore score
	) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record FdMatchesEnvelope(List<FdMatch> matches) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record FdStandingRow(
			int position,
			FdTeam team,
			int playedGames,
			int won,
			int draw,
			int lost,
			int points,
			int goalsFor,
			int goalsAgainst,
			int goalDifference,
			String form
	) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record FdStandingGroup(String stage, String type, String group, List<FdStandingRow> table) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record FdStandingsEnvelope(
			FdArea area,
			FdCompetitionRef competition,
			FdSeason season,
			List<FdStandingGroup> standings
	) {}
}
