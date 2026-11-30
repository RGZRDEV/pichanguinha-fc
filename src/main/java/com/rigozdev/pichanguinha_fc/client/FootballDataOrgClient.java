package com.rigozdev.pichanguinha_fc.client;

import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalCompetition;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatch;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalSeason;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalStanding;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalTeam;
import com.rigozdev.pichanguinha_fc.config.AppProperties;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.exception.ExternalProviderException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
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
	private static final Logger log = LoggerFactory.getLogger(FootballDataOrgClient.class);

	private final RestClient restClient;
	private final String apiKey;
	private final Deque<Long> callTimestamps = new ArrayDeque<>();

	@Autowired
	public FootballDataOrgClient(AppProperties appProperties) {
		var cfg = appProperties.provider().footballData();
		this.apiKey = cfg != null && cfg.apiKey() != null ? cfg.apiKey().trim() : "";
		String baseUrl = cfg != null && cfg.baseUrl() != null && !cfg.baseUrl().isBlank()
				? cfg.baseUrl()
				: "https://api.football-data.org/v4";
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(5));
		factory.setReadTimeout(Duration.ofSeconds(10));
		this.restClient = RestClient.builder()
				.requestFactory(factory)
				.baseUrl(baseUrl)
				.defaultHeader("Accept", "application/json")
				.build();
	}

	// Package-private constructor for unit tests with custom RestClient
	FootballDataOrgClient(RestClient restClient, String apiKey) {
		this.restClient = restClient;
		this.apiKey = apiKey != null ? apiKey : "";
	}

	@Override
	public String providerName() {
		return PROVIDER_NAME;
	}

	public boolean hasApiKey() {
		return !apiKey.isBlank();
	}

	@Override
	public ExternalCompetition fetchCompetition(String competitionCode) {
		FdCompetitionPayload payload = executeGet("/competitions/{code}", FdCompetitionPayload.class, competitionCode);
		if (payload == null) {
			throw new ExternalProviderException("Empty competition payload for " + competitionCode);
		}
		return new ExternalCompetition(
				String.valueOf(payload.id()),
				payload.code(),
				payload.name(),
				payload.area() != null ? payload.area().name() : "Unknown",
				payload.emblem(),
				mapSeason(payload.currentSeason())
		);
	}

	@Override
	public List<ExternalMatch> fetchMatches(String competitionCode) {
		FdMatchesEnvelope envelope = executeGet("/competitions/{code}/matches", FdMatchesEnvelope.class, competitionCode);
		if (envelope == null || envelope.matches() == null) {
			return List.of();
		}
		return envelope.matches().stream()
				.map(m -> mapMatch(m, competitionCode))
				.toList();
	}

	@Override
	public List<ExternalMatch> fetchLiveMatches(List<String> competitionCodes) {
		if (competitionCodes == null || competitionCodes.isEmpty()) {
			return List.of();
		}
		String codesParam = String.join(",", competitionCodes);
		FdMatchesEnvelope envelope = executeGet(
				"/matches?competitions={codes}&status=LIVE,IN_PLAY,PAUSED",
				FdMatchesEnvelope.class,
				codesParam
		);
		if (envelope == null || envelope.matches() == null) {
			return List.of();
		}
		return envelope.matches().stream()
				.map(m -> mapMatch(m, m.competition() != null ? m.competition().code() : competitionCodes.getFirst()))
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
				? match.competition().code()
				: "UNKNOWN";
		return Optional.of(mapMatch(match, compCode));
	}

	@Override
	public List<ExternalStanding> fetchStandings(String competitionCode) {
		FdStandingsEnvelope envelope = executeGet("/competitions/{code}/standings", FdStandingsEnvelope.class, competitionCode);
		if (envelope == null || envelope.standings() == null) {
			return List.of();
		}
		List<FdStandingRow> rows = envelope.standings().stream()
				.filter(s -> "TOTAL".equalsIgnoreCase(s.type()))
				.findFirst()
				.map(FdStandingGroup::table)
				.orElse(List.of());
		int groupSize = rows.size();
		return rows.stream()
				.map(row -> {
					StandingZoneResolver.ResolvedZone zone = StandingZoneResolver.resolve(
							competitionCode, row.position(), groupSize, null
					);
					return new ExternalStanding(
							row.position(),
							null,
							0,
							mapTeam(row.team()),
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
					);
				})
				.toList();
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
			throw new ExternalProviderException("Failed to fetch data from football-data.org", ex);
		}
	}

	private synchronized void enforceQuota() {
		long now = System.currentTimeMillis();
		while (!callTimestamps.isEmpty() && now - callTimestamps.peekFirst() >= 60_000L) {
			callTimestamps.pollFirst();
		}
		if (callTimestamps.size() >= FREE_TIER_MAX_CALLS_PER_MINUTE) {
			throw new ExternalProviderException("Local rate-limit guard triggered for football-data.org free tier.");
		}
		callTimestamps.addLast(now);
	}

	private ExternalSeason mapSeason(FdSeason season) {
		if (season == null) {
			LocalDate today = LocalDate.now();
			return new ExternalSeason("season-" + today.getYear(), today.minusMonths(3), today.plusMonths(6), 1);
		}
		return new ExternalSeason(
				String.valueOf(season.id()),
				season.startDate() != null ? LocalDate.parse(season.startDate()) : LocalDate.now().minusMonths(3),
				season.endDate() != null ? LocalDate.parse(season.endDate()) : LocalDate.now().plusMonths(6),
				season.currentMatchday()
		);
	}

	private ExternalTeam mapTeam(FdTeam team) {
		if (team == null) {
			return new ExternalTeam("unknown", "Unknown", "Unknown", "UNK", null);
		}
		String shortName = (team.shortName() != null && !team.shortName().isBlank()) ? team.shortName() : team.name();
		return new ExternalTeam(
				String.valueOf(team.id()),
				team.name(),
				shortName,
				team.tla(),
				team.crest()
		);
	}

	private ExternalMatch mapMatch(FdMatch match, String fallbackCompCode) {
		String compCode = match.competition() != null && match.competition().code() != null
				? match.competition().code()
				: fallbackCompCode;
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
				match.utcDate() != null ? Instant.parse(match.utcDate()) : Instant.now(),
				List.of()
		);
	}

	record FdArea(String name) {}
	record FdSeason(long id, String startDate, String endDate, Integer currentMatchday) {}
	record FdCompetitionPayload(long id, String code, String name, String emblem, FdArea area, FdSeason currentSeason) {}
	record FdCompetitionRef(long id, String code, String name) {}
	record FdTeam(long id, String name, String shortName, String tla, String crest) {}
	record FdScorePair(Integer home, Integer away) {}
	record FdScore(FdScorePair fullTime, FdScorePair halfTime) {}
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
	record FdMatchesEnvelope(List<FdMatch> matches) {}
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
	record FdStandingGroup(String type, List<FdStandingRow> table) {}
	record FdStandingsEnvelope(List<FdStandingGroup> standings) {}
}
