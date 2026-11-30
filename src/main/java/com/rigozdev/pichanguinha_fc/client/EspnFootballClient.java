package com.rigozdev.pichanguinha_fc.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalCompetition;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatch;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatchStat;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalSeason;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalStanding;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalTeam;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.exception.ExternalProviderException;
import com.rigozdev.pichanguinha_fc.exception.ResourceNotFoundException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Adaptador real hacia la API pública de ESPN Soccer (sin API key requerida).
 * Soporta Premier League (PL), CONMEBOL Libertadores (CLI), Primera División de Chile (CHI),
 * Liga Profesional Argentina (ARG), MLS (MLS), La Liga (PD), UEFA Champions League (CL),
 * Serie A (SA) y Bundesliga (BL1) con marcadores y estadísticas reales en tiempo real.
 */
@Component
public class EspnFootballClient implements FootballDataProvider {

	public static final String PROVIDER_NAME = "espn-live";
	private static final Pattern MINUTE_PATTERN = Pattern.compile("^(\\d+)");
	private static final Logger log = LoggerFactory.getLogger(EspnFootballClient.class);

	private static final Map<String, LeagueSpec> LEAGUES = Map.of(
			"PL", new LeagueSpec("PL", "eng.1", "England"),
			"CLI", new LeagueSpec("CLI", "conmebol.libertadores", "South America"),
			"CHI", new LeagueSpec("CHI", "chi.1", "Chile"),
			"ARG", new LeagueSpec("ARG", "arg.1", "Argentina"),
			"MLS", new LeagueSpec("MLS", "usa.1", "United States"),
			"PD", new LeagueSpec("PD", "esp.1", "Spain"),
			"CL", new LeagueSpec("CL", "uefa.champions", "Europe"),
			"SA", new LeagueSpec("SA", "ita.1", "Italy"),
			"BL1", new LeagueSpec("BL1", "ger.1", "Germany")
	);

	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
	private static final Duration READ_TIMEOUT = Duration.ofSeconds(15);
	private static final Duration SEASON_FORM_CACHE_TTL = Duration.ofMinutes(10);

	private final RestClient siteClient;
	private final RestClient standingsClient;
	private final boolean seasonFormFallbackEnabled;
	private final Map<String, Map<String, String>> latestTeamFormByLeague = new ConcurrentHashMap<>();
	private final Map<String, Instant> lastSeasonFormFetchByLeague = new ConcurrentHashMap<>();

	@Autowired
	public EspnFootballClient() {
		this(
				buildClient("https://site.api.espn.com/apis/site/v2/sports/soccer"),
				buildClient("https://site.api.espn.com/apis/v2/sports/soccer"),
				true
		);
	}

	private static RestClient buildClient(String baseUrl) {
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(CONNECT_TIMEOUT);
		factory.setReadTimeout(READ_TIMEOUT);
		return RestClient.builder()
				.requestFactory(factory)
				.baseUrl(baseUrl)
				.defaultHeader("Accept", "application/json")
				.defaultHeader("Accept-Encoding", "identity")
				.defaultHeader("User-Agent", "Mozilla/5.0")
				.build();
	}

	EspnFootballClient(RestClient siteClient, RestClient standingsClient) {
		this(siteClient, standingsClient, false);
	}

	EspnFootballClient(RestClient siteClient, RestClient standingsClient, boolean seasonFormFallbackEnabled) {
		this.siteClient = siteClient;
		this.standingsClient = standingsClient;
		this.seasonFormFallbackEnabled = seasonFormFallbackEnabled;
	}

	@Override
	public String providerName() {
		return PROVIDER_NAME;
	}

	@Override
	public ExternalCompetition fetchCompetition(String competitionCode) {
		LeagueSpec spec = resolveSpec(competitionCode);
		EspnScoreboardPayload payload = fetchScoreboard(spec.slug(), null);
		EspnLeague league = (payload != null && payload.leagues() != null && !payload.leagues().isEmpty())
				? payload.leagues().getFirst()
				: null;
		if (league == null) {
			throw new ExternalProviderException("ESPN returned no league metadata for " + spec.code());
		}
		String emblem = (league.logos() != null && !league.logos().isEmpty())
				? truncate(league.logos().getFirst().href(), 512)
				: null;
		return new ExternalCompetition(
				league.id() != null ? league.id() : spec.slug(),
				spec.code(),
				truncate(league.name() != null ? league.name() : spec.code(), 120),
				truncate(spec.areaName(), 80),
				emblem,
				mapSeason(spec.slug(), league.season())
		);
	}

	@Override
	public List<ExternalMatch> fetchMatches(String competitionCode) {
		LeagueSpec spec = resolveSpec(competitionCode);
		EspnScoreboardPayload payload = fetchScoreboard(spec.slug(), null);
		if (payload == null || payload.events() == null) {
			return List.of();
		}
		EspnLeague league = (payload.leagues() != null && !payload.leagues().isEmpty())
				? payload.leagues().getFirst()
				: null;
		ExternalSeason season = mapSeason(spec.slug(), league != null ? league.season() : null);

		List<ExternalMatch> matches = new ArrayList<>();
		for (EspnEvent event : payload.events()) {
			ExternalMatch mapped = mapEvent(event, spec.code(), season);
			if (mapped != null) {
				matches.add(mapped);
			}
		}
		return matches;
	}

	@Override
	public List<ExternalMatch> fetchLiveMatches(List<String> competitionCodes) {
		if (competitionCodes == null || competitionCodes.isEmpty()) {
			return List.of();
		}
		List<ExternalMatch> result = new ArrayList<>();
		for (String code : competitionCodes) {
			LeagueSpec spec = LEAGUES.get(code.trim().toUpperCase());
			if (spec == null) {
				continue;
			}
			try {
				EspnScoreboardPayload payload = fetchScoreboard(spec.slug(), null);
				if (payload == null || payload.events() == null) {
					continue;
				}
				EspnLeague league = (payload.leagues() != null && !payload.leagues().isEmpty())
						? payload.leagues().getFirst()
						: null;
				ExternalSeason season = mapSeason(spec.slug(), league != null ? league.season() : null);
				for (EspnEvent event : payload.events()) {
					ExternalMatch mapped = mapEvent(event, spec.code(), season);
					if (mapped != null) {
						result.add(mapped);
					}
				}
			} catch (Exception ex) {
				log.warn("ESPN live fetch failed for {}: {}", code, ex.getMessage());
			}
		}
		return result;
	}

	@Override
	public List<ExternalStanding> fetchStandings(String competitionCode) {
		LeagueSpec spec = resolveSpec(competitionCode);
		EspnStandingsPayload payload;
		try {
			payload = standingsClient.get()
					.uri("/{slug}/standings", spec.slug())
					.retrieve()
					.body(EspnStandingsPayload.class);
		} catch (RestClientException ex) {
			log.warn("ESPN standings fetch failed for {}: {}", spec.code(), ex.getMessage());
			return List.of();
		}

		if (payload == null || payload.children() == null || payload.children().isEmpty()) {
			return List.of();
		}

		boolean multiGroup = payload.children().size() > 1;
		if (seasonFormFallbackEnabled && shouldRefreshSeasonForms(spec.code())) {
			refreshLeagueOnlySeasonForms(spec);
		}
		Map<String, String> cachedForms = latestTeamFormByLeague.getOrDefault(spec.code(), Map.of());
		Set<String> seenTeamIds = new HashSet<>();
		List<ExternalStanding> allStandings = new ArrayList<>();
		int groupIndex = 0;

		for (EspnStandingChild child : payload.children()) {
			if (child.standings() == null || child.standings().entries() == null || child.standings().entries().isEmpty()) {
				continue;
			}
			String groupName = multiGroup
					? StandingZoneResolver.formatGroupName(spec.code(), child.name(), child.abbreviation())
					: null;
			int groupOrder = multiGroup ? groupIndex : 0;
			groupIndex++;

			int groupSize = child.standings().entries().size();
			List<ExternalStanding> groupRows = new ArrayList<>(groupSize);
			int fallbackRank = 1;

			for (EspnStandingEntry entry : child.standings().entries()) {
				if (entry.team() == null || entry.team().id() == null) {
					continue;
				}
				if (!seenTeamIds.add(entry.team().id())) {
					continue;
				}
				Map<String, EspnStat> statMap = indexStats(entry.stats());
				int rank = statInt(statMap, "rank", fallbackRank);
				fallbackRank++;

				String logo = (entry.team().logos() != null && !entry.team().logos().isEmpty())
						? truncate(entry.team().logos().getFirst().href(), 512)
						: null;
				ExternalTeam team = new ExternalTeam(
						entry.team().id(),
						truncate(nonBlank(entry.team().displayName(), entry.team().name()), 120),
						truncate(nonBlank(entry.team().shortDisplayName(), entry.team().displayName()), 80),
						truncate(entry.team().abbreviation(), 10),
						logo
				);
				String form = cachedForms.get(team.externalId());
				String noteDescription = entry.note() != null ? entry.note().description() : null;
				StandingZoneResolver.ResolvedZone zone = StandingZoneResolver.resolve(
						spec.code(), rank, groupSize, noteDescription
				);

				groupRows.add(new ExternalStanding(
						rank,
						groupName,
						groupOrder,
						team,
						statInt(statMap, "gamesPlayed", 0),
						statInt(statMap, "wins", 0),
						statInt(statMap, "ties", 0),
						statInt(statMap, "losses", 0),
						statInt(statMap, "points", 0),
						statInt(statMap, "pointsFor", 0),
						statInt(statMap, "pointsAgainst", 0),
						statInt(statMap, "pointDifferential", 0),
						form,
						zone.zoneCode(),
						zone.zoneLabel()
				));
			}

			groupRows.sort(Comparator.comparingInt(ExternalStanding::position)
					.thenComparing(Comparator.comparingInt(ExternalStanding::points).reversed())
					.thenComparing(Comparator.comparingInt(ExternalStanding::goalDifference).reversed())
					.thenComparing(Comparator.comparingInt(ExternalStanding::goalsFor).reversed()));
			allStandings.addAll(groupRows);
		}

		return allStandings;
	}

	private boolean shouldRefreshSeasonForms(String competitionCode) {
		Instant lastFetch = lastSeasonFormFetchByLeague.get(competitionCode);
		return lastFetch == null || Duration.between(lastFetch, Instant.now()).compareTo(SEASON_FORM_CACHE_TTL) >= 0;
	}

	private void refreshLeagueOnlySeasonForms(LeagueSpec spec) {
		lastSeasonFormFetchByLeague.put(spec.code(), Instant.now());
		int year = LocalDate.now(ZoneOffset.UTC).getYear();
		try {
			EspnScoreboardPayload seasonPayload = siteClient.get()
					.uri("/{slug}/scoreboard?dates={year}&limit=500", spec.slug(), year)
					.retrieve()
					.body(EspnScoreboardPayload.class);
			Map<String, String> computed = computeLeagueOnlyForms(seasonPayload);
			if (!computed.isEmpty()) {
				latestTeamFormByLeague.put(spec.code(), computed);
				log.debug("Computed pure league-only forms for {} ({} teams, year={})",
						spec.code(), computed.size(), year);
			}
		} catch (RestClientException ex) {
			log.warn("ESPN seasonal form computation failed for {}: {}", spec.code(), ex.getMessage());
		}
	}

	/**
	 * Calcula la racha real de los últimos 5 partidos EXCLUSIVAMENTE de esta liga a partir
	 * de los encuentros finalizados ("post") de la temporada activa ordenados cronológicamente.
	 * Esto evita la contaminación de ESPN competitor.form (que mezcla copas y torneos internacionales).
	 */
	private Map<String, String> computeLeagueOnlyForms(EspnScoreboardPayload payload) {
		if (payload == null || payload.events() == null || payload.events().isEmpty()) {
			return Map.of();
		}

		Instant seasonStart = null;
		if (payload.leagues() != null && !payload.leagues().isEmpty()) {
			EspnSeason season = payload.leagues().getFirst().season();
			if (season != null && season.startDate() != null && !season.startDate().isBlank()) {
				seasonStart = parseInstantOrNull(season.startDate());
			}
		}

		record TimedEvent(Instant kickoff, EspnEvent event) {}
		List<TimedEvent> finishedEvents = new ArrayList<>();
		for (EspnEvent event : payload.events()) {
			if (event == null || event.status() == null || event.status().type() == null) {
				continue;
			}
			if (!"post".equalsIgnoreCase(event.status().type().state())) {
				continue;
			}
			Instant kickoff = parseInstantOrNull(event.date());
			if (kickoff == null) {
				continue;
			}
			if (seasonStart != null && kickoff.isBefore(seasonStart)) {
				continue;
			}
			finishedEvents.add(new TimedEvent(kickoff, event));
		}

		finishedEvents.sort(Comparator.comparing(TimedEvent::kickoff));

		Map<String, Deque<Character>> historyByTeam = new HashMap<>();
		for (TimedEvent timed : finishedEvents) {
			EspnEvent event = timed.event();
			if (event.competitions() == null || event.competitions().isEmpty()) {
				continue;
			}
			List<EspnCompetitor> competitors = event.competitions().getFirst().competitors();
			if (competitors == null || competitors.size() < 2) {
				continue;
			}
			EspnCompetitor c0 = competitors.get(0);
			EspnCompetitor c1 = competitors.get(1);
			if (c0.team() == null || c0.team().id() == null || c1.team() == null || c1.team().id() == null) {
				continue;
			}
			Integer s0 = parseScore(c0.score());
			Integer s1 = parseScore(c1.score());
			if (s0 == null || s1 == null) {
				continue;
			}
			char r0 = s0 > s1 ? 'W' : (s0.equals(s1) ? 'D' : 'L');
			char r1 = s1 > s0 ? 'W' : (s1.equals(s0) ? 'D' : 'L');

			appendResult(historyByTeam, c0.team().id(), r0);
			appendResult(historyByTeam, c1.team().id(), r1);
		}

		Map<String, String> forms = new ConcurrentHashMap<>();
		for (var entry : historyByTeam.entrySet()) {
			StringBuilder raw = new StringBuilder(entry.getValue().size());
			for (char ch : entry.getValue()) {
				raw.append(ch);
			}
			String normalized = StandingZoneResolver.normalizeForm(raw.toString());
			if (normalized != null) {
				forms.put(entry.getKey(), normalized);
			}
		}
		return forms;
	}

	private static void appendResult(Map<String, Deque<Character>> historyByTeam, String teamId, char result) {
		Deque<Character> deque = historyByTeam.computeIfAbsent(teamId, k -> new ArrayDeque<>(5));
		if (deque.size() == 5) {
			deque.pollFirst();
		}
		deque.addLast(result);
	}

	private EspnScoreboardPayload fetchScoreboard(String slug, String dates) {
		try {
			if (dates != null && !dates.isBlank()) {
				return siteClient.get()
						.uri("/{slug}/scoreboard?dates={dates}", slug, dates)
						.retrieve()
						.body(EspnScoreboardPayload.class);
			}
			return siteClient.get()
					.uri("/{slug}/scoreboard", slug)
					.retrieve()
					.body(EspnScoreboardPayload.class);
		} catch (RestClientException ex) {
			log.warn("ESPN scoreboard error for {}: {}", slug, ex.getMessage());
			throw new ExternalProviderException("Failed to fetch ESPN scoreboard for " + slug + ": " + ex.getMessage(), ex);
		}
	}

	private LeagueSpec resolveSpec(String competitionCode) {
		LeagueSpec spec = LEAGUES.get(competitionCode.trim().toUpperCase());
		if (spec == null) {
			throw new ResourceNotFoundException("Competition code not mapped in ESPN provider: " + competitionCode);
		}
		return spec;
	}

	private ExternalSeason mapSeason(String slug, EspnSeason season) {
		int year = (season != null && season.year() != null) ? season.year() : LocalDate.now(ZoneOffset.UTC).getYear();
		LocalDate start = parseDateOrDefault(season != null ? season.startDate() : null, LocalDate.of(year, 1, 1));
		LocalDate end = parseDateOrDefault(season != null ? season.endDate() : null, LocalDate.of(year, 12, 31));
		return new ExternalSeason(slug + "-" + year, start, end, null);
	}

	private ExternalMatch mapEvent(EspnEvent event, String competitionCode, ExternalSeason season) {
		if (event == null || event.competitions() == null || event.competitions().isEmpty()) {
			return null;
		}
		EspnCompetitionBlock comp = event.competitions().getFirst();
		if (comp.competitors() == null || comp.competitors().size() < 2) {
			return null;
		}

		EspnCompetitor home = comp.competitors().stream()
				.filter(c -> "home".equalsIgnoreCase(c.homeAway()))
				.findFirst()
				.orElse(comp.competitors().get(0));
		EspnCompetitor away = comp.competitors().stream()
				.filter(c -> "away".equalsIgnoreCase(c.homeAway()))
				.findFirst()
				.orElse(comp.competitors().get(1));

		MatchStatus status = mapStatus(event.status());
		Integer minute = extractMinute(event.status(), status);
		boolean hasScore = status == MatchStatus.IN_PLAY || status == MatchStatus.PAUSED || status == MatchStatus.FINISHED;
		Integer homeScore = hasScore ? parseScore(home.score()) : null;
		Integer awayScore = hasScore ? parseScore(away.score()) : null;

		ExternalTeam homeTeam = mapCompetitorTeam(home.team());
		ExternalTeam awayTeam = mapCompetitorTeam(away.team());

		List<ExternalMatchStat> stats = new ArrayList<>();
		if (hasScore) {
			ExternalMatchStat homeStat = mapCompetitorStats(homeTeam.externalId(), home.statistics());
			ExternalMatchStat awayStat = mapCompetitorStats(awayTeam.externalId(), away.statistics());
			if (homeStat != null && awayStat != null) {
				stats.add(homeStat);
				stats.add(awayStat);
			}
		}

		Instant kickoff = parseInstantOrNow(event.date());
		return new ExternalMatch(
				event.id(),
				competitionCode,
				season,
				homeTeam,
				awayTeam,
				null,
				status,
				minute,
				homeScore,
				awayScore,
				null,
				null,
				kickoff,
				stats
		);
	}

	private ExternalTeam mapCompetitorTeam(EspnTeam t) {
		if (t == null) {
			return new ExternalTeam("unknown", "Unknown", "Unknown", "UNK", null);
		}
		return new ExternalTeam(
				t.id() != null ? t.id() : "unknown",
				truncate(nonBlank(t.displayName(), t.name()), 120),
				truncate(nonBlank(t.shortDisplayName(), t.displayName()), 80),
				truncate(t.abbreviation(), 10),
				t.logo()
		);
	}

	private ExternalMatchStat mapCompetitorStats(String teamExtId, List<EspnCompetitorStat> rawStats) {
		if (rawStats == null || rawStats.isEmpty()) {
			return null;
		}
		Map<String, String> byName = new LinkedHashMap<>();
		for (EspnCompetitorStat s : rawStats) {
			if (s.name() != null && s.displayValue() != null) {
				byName.put(s.name(), s.displayValue());
			}
		}
		Integer possession = parseRoundedInt(byName.get("possessionPct"));
		Integer shots = parseRoundedInt(byName.get("totalShots"));
		Integer onTarget = parseRoundedInt(byName.get("shotsOnTarget"));
		Integer corners = parseRoundedInt(byName.get("wonCorners"));
		Integer fouls = parseRoundedInt(byName.get("foulsCommitted"));
		Integer yellow = parseRoundedInt(byName.get("yellowCards"));
		Integer red = parseRoundedInt(byName.get("redCards"));

		if (possession == null && shots == null && onTarget == null && corners == null) {
			return null;
		}
		return new ExternalMatchStat(teamExtId, possession, shots, onTarget, corners, fouls, yellow, red);
	}

	private MatchStatus mapStatus(EspnStatus status) {
		if (status == null || status.type() == null) {
			return MatchStatus.SCHEDULED;
		}
		String state = status.type().state() != null ? status.type().state().toLowerCase() : "";
		String name = status.type().name() != null ? status.type().name().toUpperCase() : "";
		if (name.contains("POSTPONED")) {
			return MatchStatus.POSTPONED;
		}
		if (name.contains("CANCELED") || name.contains("CANCELLED")) {
			return MatchStatus.CANCELLED;
		}
		if (name.contains("HALFTIME")) {
			return MatchStatus.PAUSED;
		}
		return switch (state) {
			case "in" -> MatchStatus.IN_PLAY;
			case "post" -> MatchStatus.FINISHED;
			case "pre" -> MatchStatus.TIMED;
			default -> MatchStatus.SCHEDULED;
		};
	}

	private Integer extractMinute(EspnStatus status, MatchStatus mappedStatus) {
		if (status == null) {
			return null;
		}
		if (mappedStatus == MatchStatus.FINISHED) {
			return 90;
		}
		if (mappedStatus == MatchStatus.PAUSED) {
			return 45;
		}
		if (!mappedStatus.isLive()) {
			return null;
		}
		if (status.displayClock() != null) {
			Matcher m = MINUTE_PATTERN.matcher(status.displayClock().trim());
			if (m.find()) {
				return Integer.parseInt(m.group(1));
			}
		}
		if (status.clock() != null && status.clock() > 0) {
			return (int) Math.round(status.clock() / 60.0);
		}
		return null;
	}

	private static Map<String, EspnStat> indexStats(List<EspnStat> stats) {
		Map<String, EspnStat> map = new LinkedHashMap<>();
		if (stats != null) {
			for (EspnStat s : stats) {
				if (s.name() != null) {
					map.put(s.name(), s);
				}
			}
		}
		return map;
	}

	private static int statInt(Map<String, EspnStat> map, String key, int defaultValue) {
		EspnStat stat = map.get(key);
		if (stat == null) {
			return defaultValue;
		}
		if (stat.value() != null) {
			return (int) Math.round(stat.value());
		}
		Integer parsed = parseRoundedInt(stat.displayValue());
		return parsed != null ? parsed : defaultValue;
	}

	private static Integer parseScore(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		try {
			return Integer.parseInt(raw.trim());
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private static Integer parseRoundedInt(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		try {
			return (int) Math.round(Double.parseDouble(raw.trim().replace("+", "")));
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private static LocalDate parseDateOrDefault(String iso, LocalDate fallback) {
		if (iso == null || iso.isBlank()) {
			return fallback;
		}
		try {
			return OffsetDateTime.parse(iso).atZoneSameInstant(ZoneOffset.UTC).toLocalDate();
		} catch (Exception ex) {
			try {
				return LocalDate.parse(iso.substring(0, Math.min(10, iso.length())));
			} catch (Exception ignored) {
				return fallback;
			}
		}
	}

	private static Instant parseInstantOrNow(String iso) {
		Instant parsed = parseInstantOrNull(iso);
		return parsed != null ? parsed : Instant.now();
	}

	private static Instant parseInstantOrNull(String iso) {
		if (iso == null || iso.isBlank()) {
			return null;
		}
		try {
			return OffsetDateTime.parse(iso).toInstant();
		} catch (Exception ex) {
			return null;
		}
	}

	private static String nonBlank(String primary, String fallback) {
		if (primary != null && !primary.isBlank()) {
			return primary;
		}
		return (fallback != null && !fallback.isBlank()) ? fallback : "Unknown";
	}

	private static String truncate(String value, int maxLen) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
	}

	private record LeagueSpec(String code, String slug, String areaName) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnLogo(String href) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnSeason(Integer year, String startDate, String endDate, String displayName) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnLeague(String id, String name, String slug, List<EspnLogo> logos, EspnSeason season) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnStatusType(String name, String state, Boolean completed, String detail) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnStatus(Double clock, String displayClock, Integer period, EspnStatusType type) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnTeam(String id, String name, String displayName, String shortDisplayName, String abbreviation, String logo, List<EspnLogo> logos) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnCompetitorStat(String name, String abbreviation, String displayValue) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnCompetitor(String homeAway, String score, String form, EspnTeam team, List<EspnCompetitorStat> statistics) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnCompetitionBlock(List<EspnCompetitor> competitors) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnEvent(String id, String date, String name, EspnStatus status, List<EspnCompetitionBlock> competitions) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnScoreboardPayload(List<EspnLeague> leagues, List<EspnEvent> events) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnStat(String name, Double value, String displayValue) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnStandingNote(String color, String description, Integer rank) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnStandingEntry(EspnTeam team, List<EspnStat> stats, EspnStandingNote note) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnStandingsBlock(List<EspnStandingEntry> entries) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnStandingChild(String name, String abbreviation, EspnStandingsBlock standings) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnStandingsPayload(List<EspnStandingChild> children) {}
}
