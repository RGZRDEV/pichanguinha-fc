package com.rigozdev.pichanguinha_fc.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalCompetition;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatch;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatchStat;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalSeason;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalStanding;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalTeam;
import com.rigozdev.pichanguinha_fc.config.AppProperties;
import com.rigozdev.pichanguinha_fc.dto.CompetitionLeadersResponse.PlayerLeader;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.GameInfo;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.LineupPlayer;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.RecentMatchSummary;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.StatCategory;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.StatMetric;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.TeamLineup;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.TeamRecentForm;
import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse.TimelineEvent;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.exception.ExternalProviderException;
import com.rigozdev.pichanguinha_fc.exception.ResourceNotFoundException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Adaptador oficial para API-Football v3 (api-sports.io / RapidAPI).
 * Soporta marcadores en vivo en 1 request (/fixtures?live=all), tablas multi-grupo con zonas,
 * Centro del Partido completo (/fixtures?id={id}: estadísticas + xG, eventos/VAR, alineaciones,
 * estadio/árbitro, últimos 5 partidos) y líderes de liga (goleadores y asistidores).
 */
@Component
public class ApiFootballClient implements FootballDataProvider {

	public static final String PROVIDER_NAME = "api-football";

	private static final Logger log = LoggerFactory.getLogger(ApiFootballClient.class);
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
	private static final Duration READ_TIMEOUT = Duration.ofSeconds(12);
	private static final Duration LEAGUE_CACHE_TTL = Duration.ofHours(6);
	private static final Duration TEAM_RECENT_FORM_TTL = Duration.ofMinutes(15);
	private static final int MATCH_WINDOW_DAYS_BACK = 7;
	private static final int MATCH_WINDOW_DAYS_AHEAD = 14;
	private static final Pattern ROUND_NUMBER_PATTERN = Pattern.compile("(\\d+)\\s*$");

	private static final Map<String, LeagueSpec> LEAGUES = Map.of(
			"PL", new LeagueSpec("PL", 39, "England"),
			"CLI", new LeagueSpec("CLI", 13, "South America"),
			"CHI", new LeagueSpec("CHI", 265, "Chile"),
			"ARG", new LeagueSpec("ARG", 128, "Argentina"),
			"MLS", new LeagueSpec("MLS", 253, "United States"),
			"PD", new LeagueSpec("PD", 140, "Spain"),
			"CL", new LeagueSpec("CL", 2, "Europe"),
			"SA", new LeagueSpec("SA", 135, "Italy"),
			"BL1", new LeagueSpec("BL1", 78, "Germany")
	);

	private static final Map<Integer, LeagueSpec> LEAGUES_BY_ID = buildLeaguesById();

	private final RestClient restClient;
	private final String apiKey;
	private final boolean rapidApiMode;
	private final String rapidApiHost;
	private final Clock clock;

	private final Map<String, CachedEntry<ResolvedLeague>> leagueCache = new ConcurrentHashMap<>();
	private final Map<Long, CachedEntry<List<RecentMatchSummary>>> recentFormCache = new ConcurrentHashMap<>();

	@Autowired
	public ApiFootballClient(AppProperties appProperties) {
		var cfg = appProperties.provider().apiFootball();
		this.apiKey = cfg != null && cfg.apiKey() != null ? cfg.apiKey().trim() : "";
		String baseUrl = cfg != null && cfg.baseUrl() != null && !cfg.baseUrl().isBlank()
				? cfg.baseUrl().trim()
				: "https://v3.football.api-sports.io";
		this.rapidApiMode = baseUrl.toLowerCase(Locale.ROOT).contains("rapidapi.com");
		this.rapidApiHost = extractHost(baseUrl, "api-football-v1.p.rapidapi.com");

		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(CONNECT_TIMEOUT);
		factory.setReadTimeout(READ_TIMEOUT);
		this.restClient = RestClient.builder()
				.requestFactory(factory)
				.baseUrl(baseUrl)
				.defaultHeader("Accept", "application/json")
				.build();
		this.clock = Clock.systemUTC();
	}

	// Package-private constructor for unit tests
	ApiFootballClient(RestClient restClient, String apiKey, Clock clock) {
		this.restClient = restClient;
		this.apiKey = apiKey != null ? apiKey : "";
		this.rapidApiMode = false;
		this.rapidApiHost = "";
		this.clock = clock;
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
		LeagueSpec spec = resolveSpec(competitionCode);
		return resolveLeagueMeta(spec).competition();
	}

	@Override
	public List<ExternalMatch> fetchMatches(String competitionCode) {
		LeagueSpec spec = resolveSpec(competitionCode);
		ResolvedLeague meta = resolveLeagueMeta(spec);
		LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
		LocalDate from = today.minusDays(MATCH_WINDOW_DAYS_BACK);
		LocalDate to = today.plusDays(MATCH_WINDOW_DAYS_AHEAD);

		AfFixturesEnvelope envelope = executeGet(
				"/fixtures?league={leagueId}&season={season}&from={from}&to={to}",
				AfFixturesEnvelope.class,
				spec.leagueId(),
				meta.seasonYear(),
				from.toString(),
				to.toString()
		);
		if (envelope == null || envelope.response() == null) {
			return List.of();
		}
		List<ExternalMatch> matches = new ArrayList<>(envelope.response().size());
		for (AfFixtureItem item : envelope.response()) {
			ExternalMatch mapped = mapFixture(item, spec.code(), meta.competition().currentSeason());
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
		Set<Integer> trackedIds = new HashSet<>();
		for (String code : competitionCodes) {
			LeagueSpec spec = LEAGUES.get(normalizeCode(code));
			if (spec != null) {
				trackedIds.add(spec.leagueId());
			}
		}
		if (trackedIds.isEmpty()) {
			return List.of();
		}

		AfFixturesEnvelope envelope = executeGet("/fixtures?live=all", AfFixturesEnvelope.class);
		if (envelope == null || envelope.response() == null) {
			return List.of();
		}

		List<ExternalMatch> result = new ArrayList<>();
		for (AfFixtureItem item : envelope.response()) {
			if (item == null || item.league() == null || item.league().id() == null) {
				continue;
			}
			if (!trackedIds.contains(item.league().id())) {
				continue;
			}
			LeagueSpec spec = LEAGUES_BY_ID.get(item.league().id());
			if (spec == null) {
				continue;
			}
			ExternalSeason season = resolveSeasonForFixture(spec, item.league().season());
			ExternalMatch mapped = mapFixture(item, spec.code(), season);
			if (mapped != null) {
				result.add(mapped);
			}
		}
		return result;
	}

	@Override
	public Optional<ExternalMatch> fetchMatch(String externalMatchId) {
		if (externalMatchId == null || externalMatchId.isBlank()) {
			return Optional.empty();
		}
		AfFixturesEnvelope envelope = executeGet(
				"/fixtures?id={id}",
				AfFixturesEnvelope.class,
				externalMatchId.trim()
		);
		if (envelope == null || envelope.response() == null || envelope.response().isEmpty()) {
			return Optional.empty();
		}
		AfFixtureItem item = envelope.response().getFirst();
		LeagueSpec spec = item.league() != null && item.league().id() != null
				? LEAGUES_BY_ID.get(item.league().id())
				: null;
		String code = spec != null ? spec.code() : "UNKNOWN";
		ExternalSeason season = spec != null
				? resolveSeasonForFixture(spec, item.league() != null ? item.league().season() : null)
				: fallbackSeason(code, item.league() != null ? item.league().season() : null);
		return Optional.ofNullable(mapFixture(item, code, season));
	}

	@Override
	public List<ExternalStanding> fetchStandings(String competitionCode) {
		LeagueSpec spec = resolveSpec(competitionCode);
		ResolvedLeague meta = resolveLeagueMeta(spec);

		AfStandingsEnvelope envelope = executeGet(
				"/standings?league={leagueId}&season={season}",
				AfStandingsEnvelope.class,
				spec.leagueId(),
				meta.seasonYear()
		);
		if (envelope == null || envelope.response() == null || envelope.response().isEmpty()) {
			return List.of();
		}
		AfStandingsLeague leagueNode = envelope.response().getFirst().league();
		if (leagueNode == null || leagueNode.standings() == null || leagueNode.standings().isEmpty()) {
			return List.of();
		}

		List<List<AfStandingRow>> rawGroups = leagueNode.standings().stream()
				.filter(g -> g != null && !g.isEmpty())
				.toList();
		if (rawGroups.isEmpty()) {
			return List.of();
		}

		boolean multiGroup = rawGroups.size() > 1;
		Set<String> seenTeamIds = new HashSet<>();
		List<ExternalStanding> allStandings = new ArrayList<>();
		int groupOrder = 0;

		for (List<AfStandingRow> groupRows : rawGroups) {
			String rawGroup = groupRows.getFirst().group();
			String groupName = multiGroup
					? StandingZoneResolver.formatGroupName(spec.code(), rawGroup, null)
					: null;
			int groupSize = groupRows.size();

			for (AfStandingRow row : groupRows) {
				if (row == null || row.team() == null || row.team().id() == null) {
					continue;
				}
				ExternalTeam team = mapTeam(row.team());
				if (!seenTeamIds.add(team.externalId())) {
					continue;
				}
				AfStandingRecord all = row.all();
				int played = all != null && all.played() != null ? all.played() : 0;
				int won = all != null && all.win() != null ? all.win() : 0;
				int draw = all != null && all.draw() != null ? all.draw() : 0;
				int lost = all != null && all.lose() != null ? all.lose() : 0;
				int gf = all != null && all.goals() != null && all.goals().scored() != null ? all.goals().scored() : 0;
				int ga = all != null && all.goals() != null && all.goals().conceded() != null ? all.goals().conceded() : 0;
				int gd = row.goalsDiff() != null ? row.goalsDiff() : (gf - ga);
				int rank = row.rank() != null ? row.rank() : (allStandings.size() + 1);
				int points = row.points() != null ? row.points() : 0;

				// API-Football entrega `form` con el partido más reciente primero; invertimos a antiguo -> reciente.
				String normalizedForm = normalizeApiFootballForm(row.form());
				StandingZoneResolver.ResolvedZone zone = StandingZoneResolver.resolve(
						spec.code(), rank, groupSize, row.description()
				);

				allStandings.add(new ExternalStanding(
						rank,
						groupName,
						multiGroup ? groupOrder : 0,
						team,
						played,
						won,
						draw,
						lost,
						points,
						gf,
						ga,
						gd,
						normalizedForm,
						zone.zoneCode(),
						zone.zoneLabel()
				));
			}
			groupOrder++;
		}

		return allStandings;
	}

	@Override
	public Optional<ExternalMatchInsights> fetchMatchInsights(String competitionCode, String externalMatchId) {
		if (externalMatchId == null || externalMatchId.isBlank()) {
			return Optional.empty();
		}
		AfFixturesEnvelope envelope;
		try {
			envelope = executeGet("/fixtures?id={id}", AfFixturesEnvelope.class, externalMatchId.trim());
		} catch (ExternalProviderException ex) {
			log.warn("API-Football match detail fetch failed for {}/{}: {}", competitionCode, externalMatchId, ex.getMessage());
			return Optional.empty();
		}
		if (envelope == null || envelope.response() == null || envelope.response().isEmpty()) {
			return Optional.empty();
		}

		AfFixtureItem item = envelope.response().getFirst();
		Long homeTeamId = item.teams() != null && item.teams().home() != null ? item.teams().home().id() : null;
		Long awayTeamId = item.teams() != null && item.teams().away() != null ? item.teams().away().id() : null;
		String homeName = item.teams() != null && item.teams().home() != null
				? nonBlank(item.teams().home().name(), "Local")
				: "Local";
		String awayName = item.teams() != null && item.teams().away() != null
				? nonBlank(item.teams().away().name(), "Visita")
				: "Visita";

		GameInfo venueInfo = mapVenueInfo(item.fixture());
		List<StatCategory> statCategories = mapStatCategories(item.statistics(), homeTeamId, awayTeamId);
		List<TimelineEvent> events = mapTimelineEvents(item.events(), homeTeamId, awayTeamId);
		List<TeamLineup> lineups = mapLineups(item.lineups(), item.events(), homeTeamId, awayTeamId);
		List<TeamRecentForm> recentForm = buildRecentForm(homeTeamId, homeName, awayTeamId, awayName);

		return Optional.of(new ExternalMatchInsights(
				venueInfo,
				statCategories,
				events,
				lineups,
				recentForm
		));
	}

	@Override
	public Optional<ExternalCompetitionLeaders> fetchCompetitionLeaders(String competitionCode) {
		LeagueSpec spec = LEAGUES.get(normalizeCode(competitionCode));
		if (spec == null) {
			return Optional.empty();
		}
		try {
			ResolvedLeague meta = resolveLeagueMeta(spec);
			List<PlayerLeader> topScorers = fetchPlayerLeaders(
					"/players/topscorers?league={leagueId}&season={season}",
					spec.leagueId(),
					meta.seasonYear(),
					false
			);
			List<PlayerLeader> topAssists = fetchPlayerLeaders(
					"/players/topassists?league={leagueId}&season={season}",
					spec.leagueId(),
					meta.seasonYear(),
					true
			);
			return Optional.of(new ExternalCompetitionLeaders(topScorers, topAssists));
		} catch (ExternalProviderException ex) {
			log.warn("API-Football leaders fetch failed for {}: {}", spec.code(), ex.getMessage());
			return Optional.empty();
		}
	}

	private List<PlayerLeader> fetchPlayerLeaders(
			String uriTemplate,
			int leagueId,
			int seasonYear,
			boolean assistsMode
	) {
		AfTopPlayersEnvelope envelope = executeGet(uriTemplate, AfTopPlayersEnvelope.class, leagueId, seasonYear);
		if (envelope == null || envelope.response() == null) {
			return List.of();
		}
		List<PlayerLeader> leaders = new ArrayList<>();
		int rank = 1;
		for (AfTopPlayerItem item : envelope.response()) {
			if (leaders.size() >= 15 || item == null || item.player() == null) {
				break;
			}
			AfPlayerStatBlock stat = (item.statistics() != null && !item.statistics().isEmpty())
					? item.statistics().getFirst()
					: null;
			int appearances = stat != null && stat.games() != null && stat.games().appearences() != null
					? stat.games().appearences()
					: 0;
			int goals = stat != null && stat.goals() != null && stat.goals().total() != null
					? stat.goals().total()
					: 0;
			int assists = stat != null && stat.goals() != null && stat.goals().assists() != null
					? stat.goals().assists()
					: 0;
			int primaryVal = assistsMode ? assists : goals;
			if (primaryVal <= 0) {
				continue;
			}
			String teamName = stat != null && stat.team() != null ? nonBlank(stat.team().name(), "-") : "-";
			String crestUrl = stat != null && stat.team() != null ? truncate(stat.team().logo(), 512) : null;
			leaders.add(new PlayerLeader(
					rank++,
					nonBlank(item.player().name(), "Jugador"),
					teamName,
					crestUrl,
					appearances,
					goals,
					assists,
					primaryVal
			));
		}
		return leaders;
	}

	private ResolvedLeague resolveLeagueMeta(LeagueSpec spec) {
		Instant now = clock.instant();
		CachedEntry<ResolvedLeague> cached = leagueCache.get(spec.code());
		if (cached != null && Duration.between(cached.cachedAt(), now).compareTo(LEAGUE_CACHE_TTL) < 0) {
			return cached.value();
		}

		AfLeaguesEnvelope envelope = executeGet(
				"/leagues?id={leagueId}&current=true",
				AfLeaguesEnvelope.class,
				spec.leagueId()
		);
		AfLeagueItem item = (envelope != null && envelope.response() != null && !envelope.response().isEmpty())
				? envelope.response().getFirst()
				: null;

		if (item == null) {
			AfLeaguesEnvelope fallbackEnvelope = executeGet(
					"/leagues?id={leagueId}",
					AfLeaguesEnvelope.class,
					spec.leagueId()
			);
			item = (fallbackEnvelope != null && fallbackEnvelope.response() != null && !fallbackEnvelope.response().isEmpty())
					? fallbackEnvelope.response().getFirst()
					: null;
		}
		if (item == null || item.league() == null) {
			throw new ExternalProviderException("API-Football returned no league metadata for " + spec.code());
		}

		AfSeason chosenSeason = pickCurrentSeason(item.seasons());
		int seasonYear = chosenSeason != null && chosenSeason.year() != null
				? chosenSeason.year()
				: LocalDate.now(clock.withZone(ZoneOffset.UTC)).getYear();
		LocalDate start = parseDateOrDefault(chosenSeason != null ? chosenSeason.start() : null, LocalDate.of(seasonYear, 1, 1));
		LocalDate end = parseDateOrDefault(chosenSeason != null ? chosenSeason.end() : null, LocalDate.of(seasonYear, 12, 31));

		ExternalSeason extSeason = new ExternalSeason(
				spec.leagueId() + "-" + seasonYear,
				start,
				end,
				null
		);
		String areaName = item.country() != null ? nonBlank(item.country().name(), spec.areaName()) : spec.areaName();
		ExternalCompetition extComp = new ExternalCompetition(
				String.valueOf(spec.leagueId()),
				spec.code(),
				truncate(nonBlank(item.league().name(), spec.code()), 120),
				truncate(areaName, 80),
				truncate(item.league().logo(), 512),
				extSeason
		);

		ResolvedLeague resolved = new ResolvedLeague(seasonYear, extComp);
		leagueCache.put(spec.code(), new CachedEntry<>(resolved, now));
		return resolved;
	}

	private ExternalSeason resolveSeasonForFixture(LeagueSpec spec, Integer fixtureSeasonYear) {
		CachedEntry<ResolvedLeague> cached = leagueCache.get(spec.code());
		if (cached != null) {
			ExternalSeason cachedSeason = cached.value().competition().currentSeason();
			if (fixtureSeasonYear == null || cached.value().seasonYear() == fixtureSeasonYear) {
				return cachedSeason;
			}
		}
		return fallbackSeason(String.valueOf(spec.leagueId()), fixtureSeasonYear);
	}

	private ExternalSeason fallbackSeason(String idPrefix, Integer seasonYear) {
		int year = seasonYear != null ? seasonYear : LocalDate.now(clock.withZone(ZoneOffset.UTC)).getYear();
		return new ExternalSeason(idPrefix + "-" + year, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), null);
	}

	private ExternalMatch mapFixture(AfFixtureItem item, String competitionCode, ExternalSeason season) {
		if (item == null || item.fixture() == null || item.fixture().id() == null
				|| item.teams() == null || item.teams().home() == null || item.teams().away() == null) {
			return null;
		}
		AfFixtureMeta f = item.fixture();
		MatchStatus status = mapStatus(f.status() != null ? f.status().shortCode() : null);
		Integer minute = f.status() != null ? f.status().elapsed() : null;
		Integer homeScore = item.goals() != null ? item.goals().home() : null;
		Integer awayScore = item.goals() != null ? item.goals().away() : null;
		Integer htHome = item.score() != null && item.score().halftime() != null ? item.score().halftime().home() : null;
		Integer htAway = item.score() != null && item.score().halftime() != null ? item.score().halftime().away() : null;
		Instant utcDate = parseInstantOrNow(f.date());
		Integer matchday = parseMatchday(item.league() != null ? item.league().round() : null);

		List<ExternalMatchStat> basicStats = mapBasicMatchStats(
				item.statistics(),
				item.teams().home().id(),
				item.teams().away().id()
		);

		return new ExternalMatch(
				String.valueOf(f.id()),
				competitionCode,
				season,
				mapTeam(item.teams().home()),
				mapTeam(item.teams().away()),
				matchday,
				status,
				minute,
				homeScore,
				awayScore,
				htHome,
				htAway,
				utcDate,
				basicStats
		);
	}

	private ExternalTeam mapTeam(AfTeam team) {
		if (team == null) {
			return new ExternalTeam("unknown", "Unknown", "Unknown", "UNK", null);
		}
		String fullName = truncate(nonBlank(team.name(), "Unknown"), 120);
		String shortName = truncate(fullName, 80);
		String tla = truncate(deriveTla(team.code(), fullName), 10);
		return new ExternalTeam(
				team.id() != null ? String.valueOf(team.id()) : fullName,
				fullName,
				shortName,
				tla,
				truncate(team.logo(), 512)
		);
	}

	private List<ExternalMatchStat> mapBasicMatchStats(
			List<AfTeamStatistics> statsList,
			Long homeTeamId,
			Long awayTeamId
	) {
		if (statsList == null || statsList.size() < 2 || homeTeamId == null || awayTeamId == null) {
			return List.of();
		}
		List<ExternalMatchStat> mapped = new ArrayList<>(2);
		for (AfTeamStatistics ts : statsList) {
			if (ts == null || ts.team() == null || ts.team().id() == null || ts.statistics() == null) {
				continue;
			}
			Map<String, String> byType = indexTeamStats(ts.statistics());
			mapped.add(new ExternalMatchStat(
					String.valueOf(ts.team().id()),
					parseIntStat(byType.get("ball possession")),
					parseIntStat(byType.get("total shots")),
					parseIntStat(byType.get("shots on goal")),
					parseIntStat(byType.get("corner kicks")),
					parseIntStat(byType.get("fouls")),
					parseIntStat(byType.get("yellow cards")),
					parseIntStat(byType.get("red cards"))
			));
		}
		return mapped;
	}

	private GameInfo mapVenueInfo(AfFixtureMeta fixture) {
		if (fixture == null) {
			return null;
		}
		String venueName = null;
		if (fixture.venue() != null && fixture.venue().name() != null && !fixture.venue().name().isBlank()) {
			String city = fixture.venue().city();
			venueName = (city != null && !city.isBlank())
					? fixture.venue().name().trim() + ", " + city.trim()
					: fixture.venue().name().trim();
		}
		String referee = (fixture.referee() != null && !fixture.referee().isBlank())
				? fixture.referee().trim()
				: null;
		if (venueName == null && referee == null) {
			return null;
		}
		return new GameInfo(venueName, null, referee);
	}

	private List<StatCategory> mapStatCategories(
			List<AfTeamStatistics> statsList,
			Long homeTeamId,
			Long awayTeamId
	) {
		if (statsList == null || statsList.size() < 2) {
			return List.of();
		}
		AfTeamStatistics homeBlock = findTeamStatBlock(statsList, homeTeamId, 0);
		AfTeamStatistics awayBlock = findTeamStatBlock(statsList, awayTeamId, 1);
		if (homeBlock == null || awayBlock == null) {
			return List.of();
		}

		Map<String, String> homeMap = indexTeamStats(homeBlock.statistics());
		Map<String, String> awayMap = indexTeamStats(awayBlock.statistics());

		List<StatCategory> categories = new ArrayList<>();
		addCategoryIfNonEmpty(categories, "ATTACK", "Ataque", Arrays.asList(
				metric(homeMap, awayMap, "ball possession", "possessionPct", "Posesión"),
				metric(homeMap, awayMap, "expected_goals", "expectedGoals", "Goles esperados (xG)"),
				metric(homeMap, awayMap, "total shots", "totalShots", "Remates totales"),
				metric(homeMap, awayMap, "shots on goal", "shotsOnTarget", "Remates al arco"),
				metric(homeMap, awayMap, "shots off goal", "shotsOffTarget", "Remates desviados"),
				metric(homeMap, awayMap, "blocked shots", "blockedShots", "Remates bloqueados"),
				metric(homeMap, awayMap, "shots insidebox", "shotsInsideBox", "Remates dentro del área"),
				metric(homeMap, awayMap, "shots outsidebox", "shotsOutsideBox", "Remates fuera del área"),
				metric(homeMap, awayMap, "corner kicks", "wonCorners", "Tiros de esquina")
		));

		addCategoryIfNonEmpty(categories, "PASSING", "Pases y distribución", Arrays.asList(
				metric(homeMap, awayMap, "total passes", "totalPasses", "Pases totales"),
				metric(homeMap, awayMap, "passes accurate", "accuratePasses", "Pases precisos"),
				metric(homeMap, awayMap, "passes %", "passAccuracyPct", "Precisión de pases")
		));

		addCategoryIfNonEmpty(categories, "DEFENSE", "Defensa y portería", Arrays.asList(
				metric(homeMap, awayMap, "goalkeeper saves", "saves", "Atajadas del portero"),
				metric(homeMap, awayMap, "offsides", "offsides", "Fueras de juego")
		));

		addCategoryIfNonEmpty(categories, "DISCIPLINE", "Disciplina", Arrays.asList(
				metric(homeMap, awayMap, "fouls", "foulsCommitted", "Faltas cometidas"),
				metric(homeMap, awayMap, "yellow cards", "yellowCards", "Tarjetas amarillas"),
				metric(homeMap, awayMap, "red cards", "redCards", "Tarjetas rojas")
		));

		return categories;
	}

	private List<TimelineEvent> mapTimelineEvents(
			List<AfEvent> events,
			Long homeTeamId,
			Long awayTeamId
	) {
		if (events == null || events.isEmpty()) {
			return List.of();
		}
		List<TimelineEvent> result = new ArrayList<>(events.size());
		for (AfEvent ev : events) {
			if (ev == null) {
				continue;
			}
			String normalizedType = mapEventType(ev.type(), ev.detail());
			if (normalizedType == null) {
				continue;
			}
			String side = resolveSide(ev.team() != null ? ev.team().id() : null, homeTeamId, awayTeamId);
			String clockLabel = formatEventClock(ev.time());
			Integer period = ev.time() != null && ev.time().elapsed() != null
					? (ev.time().elapsed() <= 45 ? 1 : 2)
					: null;
			String primary = ev.player() != null ? nonBlank(ev.player().name(), null) : null;
			String secondary = ev.assist() != null ? nonBlank(ev.assist().name(), null) : null;
			String detail = buildEventDetail(normalizedType, ev.detail(), ev.comments());

			result.add(new TimelineEvent(normalizedType, clockLabel, period, side, primary, secondary, detail));
		}
		return result;
	}

	private List<TeamLineup> mapLineups(
			List<AfLineup> lineups,
			List<AfEvent> events,
			Long homeTeamId,
			Long awayTeamId
	) {
		if (lineups == null || lineups.isEmpty()) {
			return List.of();
		}

		Set<Long> subbedOutIds = new HashSet<>();
		Set<Long> subbedInIds = new HashSet<>();
		if (events != null) {
			for (AfEvent ev : events) {
				if (ev != null && "subst".equalsIgnoreCase(ev.type())) {
					if (ev.player() != null && ev.player().id() != null) {
						subbedOutIds.add(ev.player().id());
					}
					if (ev.assist() != null && ev.assist().id() != null) {
						subbedInIds.add(ev.assist().id());
					}
				}
			}
		}

		List<TeamLineup> mapped = new ArrayList<>(lineups.size());
		for (int i = 0; i < lineups.size(); i++) {
			AfLineup lu = lineups.get(i);
			if (lu == null || lu.team() == null) {
				continue;
			}
			String side = resolveSide(lu.team().id(), homeTeamId, awayTeamId);
			if ("neutral".equals(side)) {
				side = i == 0 ? "home" : "away";
			}
			List<LineupPlayer> starters = mapLineupPlayers(lu.startXI(), subbedInIds, subbedOutIds);
			List<LineupPlayer> substitutes = mapLineupPlayers(lu.substitutes(), subbedInIds, subbedOutIds);

			mapped.add(new TeamLineup(
					side,
					nonBlank(lu.team().name(), side.equals("home") ? "Local" : "Visita"),
					nonBlank(lu.formation(), null),
					starters,
					substitutes
			));
		}
		mapped.sort(Comparator.comparingInt(l -> "home".equals(l.side()) ? 0 : 1));
		return mapped;
	}

	private List<LineupPlayer> mapLineupPlayers(
			List<AfLineupPlayerWrapper> wrappers,
			Set<Long> subbedInIds,
			Set<Long> subbedOutIds
	) {
		if (wrappers == null || wrappers.isEmpty()) {
			return List.of();
		}
		List<LineupPlayer> players = new ArrayList<>(wrappers.size());
		int idx = 1;
		for (AfLineupPlayerWrapper wrapper : wrappers) {
			if (wrapper == null || wrapper.player() == null) {
				continue;
			}
			AfLineupPlayer p = wrapper.player();
			boolean in = p.id() != null && subbedInIds.contains(p.id());
			boolean out = p.id() != null && subbedOutIds.contains(p.id());
			players.add(new LineupPlayer(
					nonBlank(p.name(), "Jugador"),
					p.number() != null ? String.valueOf(p.number()) : null,
					nonBlank(p.pos(), null),
					idx++,
					in,
					out
			));
		}
		return players;
	}

	private List<TeamRecentForm> buildRecentForm(
			Long homeTeamId,
			String homeName,
			Long awayTeamId,
			String awayName
	) {
		List<TeamRecentForm> list = new ArrayList<>(2);
		if (homeTeamId != null) {
			List<RecentMatchSummary> homeMatches = fetchTeamRecentMatches(homeTeamId);
			if (!homeMatches.isEmpty()) {
				list.add(new TeamRecentForm("home", homeName, homeMatches));
			}
		}
		if (awayTeamId != null) {
			List<RecentMatchSummary> awayMatches = fetchTeamRecentMatches(awayTeamId);
			if (!awayMatches.isEmpty()) {
				list.add(new TeamRecentForm("away", awayName, awayMatches));
			}
		}
		return list;
	}

	private List<RecentMatchSummary> fetchTeamRecentMatches(Long teamId) {
		Instant now = clock.instant();
		CachedEntry<List<RecentMatchSummary>> cached = recentFormCache.get(teamId);
		if (cached != null && Duration.between(cached.cachedAt(), now).compareTo(TEAM_RECENT_FORM_TTL) < 0) {
			return cached.value();
		}
		try {
			AfFixturesEnvelope envelope = executeGet(
					"/fixtures?team={teamId}&last=5&status=FT-AET-PEN",
					AfFixturesEnvelope.class,
					teamId
			);
			if (envelope == null || envelope.response() == null) {
				return List.of();
			}
			List<RecentMatchSummary> summaries = new ArrayList<>();
			for (AfFixtureItem item : envelope.response()) {
				if (item == null || item.teams() == null || item.teams().home() == null || item.teams().away() == null) {
					continue;
				}
				boolean isHome = teamId.equals(item.teams().home().id());
				AfTeam opponent = isHome ? item.teams().away() : item.teams().home();
				Integer homeGoals = item.goals() != null ? item.goals().home() : null;
				Integer awayGoals = item.goals() != null ? item.goals().away() : null;
				if (homeGoals == null || awayGoals == null) {
					continue;
				}
				int teamScore = isHome ? homeGoals : awayGoals;
				int oppScore = isHome ? awayGoals : homeGoals;
				String res = teamScore > oppScore ? "W" : (teamScore < oppScore ? "L" : "D");
				String compName = item.league() != null ? nonBlank(item.league().name(), null) : null;
				summaries.add(new RecentMatchSummary(
						nonBlank(opponent.name(), "Rival"),
						teamScore + "-" + oppScore,
						res,
						isHome,
						compName
				));
			}
			recentFormCache.put(teamId, new CachedEntry<>(summaries, now));
			return summaries;
		} catch (ExternalProviderException ex) {
			log.debug("API-Football recent form lookup failed for team {}: {}", teamId, ex.getMessage());
			return List.of();
		}
	}

	private <T extends AfEnvelope> T executeGet(String uriTemplate, Class<T> responseType, Object... uriVars) {
		if (apiKey.isBlank()) {
			throw new ExternalProviderException("API_FOOTBALL_API_KEY is not configured.");
		}
		try {
			var spec = restClient.get().uri(uriTemplate, uriVars);
			if (rapidApiMode) {
				spec = spec.header("x-rapidapi-key", apiKey)
						.header("x-rapidapi-host", rapidApiHost);
			} else {
				spec = spec.header("x-apisports-key", apiKey);
			}
			ResponseEntity<T> entity = spec.retrieve().toEntity(responseType);
			checkRemainingQuotaHeader(entity.getHeaders().getFirst("x-ratelimit-requests-remaining"));
			T body = entity.getBody();
			validateEnvelopeErrors(uriTemplate, body);
			return body;
		} catch (RestClientException ex) {
			log.warn("API-Football request failed for {}: {}", uriTemplate, ex.getMessage());
			throw new ExternalProviderException("Failed to fetch data from API-Football: " + ex.getMessage(), ex);
		}
	}

	private void checkRemainingQuotaHeader(String remainingHeader) {
		if (remainingHeader == null || remainingHeader.isBlank()) {
			return;
		}
		try {
			int remaining = Integer.parseInt(remainingHeader.trim());
			if (remaining < 500) {
				log.warn("API-Football daily quota running low: {} requests remaining today.", remaining);
			}
		} catch (NumberFormatException ignored) {
			// Ignorar cabecera no numérica
		}
	}

	private void validateEnvelopeErrors(String uriTemplate, AfEnvelope envelope) {
		if (envelope == null || envelope.errors() == null) {
			return;
		}
		Object errors = envelope.errors();
		if (errors instanceof Collection<?> col && col.isEmpty()) {
			return;
		}
		if (errors instanceof Map<?, ?> map && map.isEmpty()) {
			return;
		}
		String detail = errors.toString();
		log.warn("API-Football returned error payload for {}: {}", uriTemplate, detail);
		throw new ExternalProviderException("API-Football error for " + uriTemplate + ": " + detail);
	}

	private static LeagueSpec resolveSpec(String competitionCode) {
		LeagueSpec spec = LEAGUES.get(normalizeCode(competitionCode));
		if (spec == null) {
			throw new ResourceNotFoundException("Competition code not mapped in API-Football provider: " + competitionCode);
		}
		return spec;
	}

	private static AfSeason pickCurrentSeason(List<AfSeason> seasons) {
		if (seasons == null || seasons.isEmpty()) {
			return null;
		}
		for (AfSeason s : seasons) {
			if (s != null && Boolean.TRUE.equals(s.current())) {
				return s;
			}
		}
		return seasons.stream()
				.filter(s -> s != null && s.year() != null)
				.max(Comparator.comparingInt(AfSeason::year))
				.orElse(seasons.getLast());
	}

	private static MatchStatus mapStatus(String shortCode) {
		if (shortCode == null || shortCode.isBlank()) {
			return MatchStatus.SCHEDULED;
		}
		return switch (shortCode.trim().toUpperCase(Locale.ROOT)) {
			case "1H", "2H", "ET", "P", "LIVE" -> MatchStatus.IN_PLAY;
			case "HT", "BT" -> MatchStatus.PAUSED;
			case "FT", "AET", "PEN" -> MatchStatus.FINISHED;
			case "PST" -> MatchStatus.POSTPONED;
			case "SUSP", "INT" -> MatchStatus.SUSPENDED;
			case "CANC", "ABD", "AWD", "WO" -> MatchStatus.CANCELLED;
			case "NS" -> MatchStatus.TIMED;
			default -> MatchStatus.SCHEDULED;
		};
	}

	private static String mapEventType(String rawType, String rawDetail) {
		if (rawType == null) {
			return null;
		}
		String type = rawType.trim().toLowerCase(Locale.ROOT);
		String detail = rawDetail != null ? rawDetail.trim().toLowerCase(Locale.ROOT) : "";
		return switch (type) {
			case "goal" -> {
				if (detail.contains("missed")) yield "MISSED_PENALTY";
				if (detail.contains("own goal")) yield "OWN_GOAL";
				if (detail.contains("penalty")) yield "PENALTY_GOAL";
				yield "GOAL";
			}
			case "card" -> {
				if (detail.contains("second yellow")) yield "SECOND_YELLOW";
				if (detail.contains("red")) yield "RED_CARD";
				yield "YELLOW_CARD";
			}
			case "subst" -> "SUBSTITUTION";
			case "var" -> "VAR";
			default -> null;
		};
	}

	private static String buildEventDetail(String normalizedType, String rawDetail, String comments) {
		if ("VAR".equals(normalizedType) && rawDetail != null && !rawDetail.isBlank()) {
			return rawDetail.trim();
		}
		if (comments != null && !comments.isBlank()) {
			return comments.trim();
		}
		return rawDetail != null && !rawDetail.isBlank() ? rawDetail.trim() : null;
	}

	private static String formatEventClock(AfEventTime time) {
		if (time == null || time.elapsed() == null) {
			return null;
		}
		if (time.extra() != null && time.extra() > 0) {
			return time.elapsed() + "+" + time.extra() + "'";
		}
		return time.elapsed() + "'";
	}

	private static String resolveSide(Long teamId, Long homeTeamId, Long awayTeamId) {
		if (teamId == null) {
			return "neutral";
		}
		if (teamId.equals(homeTeamId)) {
			return "home";
		}
		if (teamId.equals(awayTeamId)) {
			return "away";
		}
		return "neutral";
	}

	private static AfTeamStatistics findTeamStatBlock(List<AfTeamStatistics> statsList, Long teamId, int fallbackIndex) {
		if (teamId != null) {
			for (AfTeamStatistics block : statsList) {
				if (block != null && block.team() != null && teamId.equals(block.team().id())) {
					return block;
				}
			}
		}
		return fallbackIndex < statsList.size() ? statsList.get(fallbackIndex) : null;
	}

	private static Map<String, String> indexTeamStats(List<AfStatEntry> entries) {
		Map<String, String> map = new HashMap<>();
		if (entries == null) {
			return map;
		}
		for (AfStatEntry entry : entries) {
			if (entry == null || entry.type() == null || entry.value() == null) {
				continue;
			}
			String raw = String.valueOf(entry.value()).trim();
			if (!raw.isEmpty() && !"null".equalsIgnoreCase(raw)) {
				map.put(entry.type().trim().toLowerCase(Locale.ROOT), raw);
			}
		}
		return map;
	}

	private static StatMetric metric(
			Map<String, String> homeMap,
			Map<String, String> awayMap,
			String providerKey,
			String metricKey,
			String label
	) {
		String h = homeMap.get(providerKey);
		String a = awayMap.get(providerKey);
		if (h == null && a == null) {
			return null;
		}
		String hDisp = h != null ? h : "0";
		String aDisp = a != null ? a : "0";
		double hNum = parseNumericStat(hDisp);
		double aNum = parseNumericStat(aDisp);
		double total = hNum + aNum;
		double pct = total <= 0.0 ? 50.0 : Math.round((hNum * 1000.0) / total) / 10.0;
		return new StatMetric(metricKey, label, hDisp, aDisp, pct);
	}

	private static void addCategoryIfNonEmpty(List<StatCategory> target, String code, String label, List<StatMetric> candidates) {
		List<StatMetric> present = candidates.stream().filter(Objects::nonNull).toList();
		if (!present.isEmpty()) {
			target.add(new StatCategory(code, label, present));
		}
	}

	private static Integer parseIntStat(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String digits = raw.replace("%", "").trim();
		try {
			return (int) Math.round(Double.parseDouble(digits));
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private static double parseNumericStat(String raw) {
		if (raw == null || raw.isBlank()) {
			return 0.0;
		}
		try {
			return Double.parseDouble(raw.replace("%", "").trim());
		} catch (NumberFormatException ex) {
			return 0.0;
		}
	}

	private static Integer parseMatchday(String round) {
		if (round == null || round.isBlank()) {
			return null;
		}
		Matcher m = ROUND_NUMBER_PATTERN.matcher(round.trim());
		if (!m.find()) {
			return null;
		}
		try {
			return Integer.parseInt(m.group(1));
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private static String normalizeApiFootballForm(String rawForm) {
		if (rawForm == null || rawForm.isBlank()) {
			return null;
		}
		String reversed = new StringBuilder(rawForm.trim()).reverse().toString();
		return StandingZoneResolver.normalizeForm(reversed);
	}

	private static String deriveTla(String code, String fullName) {
		if (code != null && !code.isBlank()) {
			return code.trim().toUpperCase(Locale.ROOT);
		}
		String lettersOnly = fullName.replaceAll("[^A-Za-z]", "").toUpperCase(Locale.ROOT);
		return lettersOnly.length() >= 3 ? lettersOnly.substring(0, 3) : lettersOnly;
	}

	private Instant parseInstantOrNow(String iso) {
		if (iso == null || iso.isBlank()) {
			return clock.instant();
		}
		try {
			return OffsetDateTime.parse(iso).toInstant();
		} catch (Exception ex) {
			try {
				return Instant.parse(iso);
			} catch (Exception ignored) {
				return clock.instant();
			}
		}
	}

	private static LocalDate parseDateOrDefault(String isoDate, LocalDate fallback) {
		if (isoDate == null || isoDate.isBlank()) {
			return fallback;
		}
		try {
			return LocalDate.parse(isoDate.length() >= 10 ? isoDate.substring(0, 10) : isoDate);
		} catch (Exception ex) {
			return fallback;
		}
	}

	private static String extractHost(String baseUrl, String fallback) {
		try {
			String host = URI.create(baseUrl).getHost();
			return (host != null && !host.isBlank()) ? host : fallback;
		} catch (Exception ex) {
			return fallback;
		}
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

	private static Map<Integer, LeagueSpec> buildLeaguesById() {
		Map<Integer, LeagueSpec> byId = new LinkedHashMap<>();
		for (LeagueSpec spec : LEAGUES.values()) {
			byId.put(spec.leagueId(), spec);
		}
		return Map.copyOf(byId);
	}

	private record LeagueSpec(String code, int leagueId, String areaName) {}

	private record ResolvedLeague(int seasonYear, ExternalCompetition competition) {}

	private record CachedEntry<T>(T value, Instant cachedAt) {}

	private interface AfEnvelope {
		Object errors();
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfLeaguesEnvelope(Object errors, List<AfLeagueItem> response) implements AfEnvelope {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfLeagueItem(AfLeagueMeta league, AfCountry country, List<AfSeason> seasons) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfLeagueMeta(Integer id, String name, String logo, Integer season, String round) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfCountry(String name) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfSeason(Integer year, String start, String end, Boolean current) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfFixturesEnvelope(Object errors, List<AfFixtureItem> response) implements AfEnvelope {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfFixtureItem(
			AfFixtureMeta fixture,
			AfLeagueMeta league,
			AfTeamsPair teams,
			AfGoalsPair goals,
			AfScore score,
			List<AfEvent> events,
			List<AfLineup> lineups,
			List<AfTeamStatistics> statistics
	) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfFixtureMeta(Long id, String referee, String date, AfVenue venue, AfFixtureStatus status) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfVenue(String name, String city) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfFixtureStatus(
			@JsonProperty("short") String shortCode,
			@JsonProperty("long") String longDesc,
			Integer elapsed
	) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfTeamsPair(AfTeam home, AfTeam away) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfTeam(Long id, String name, String code, String logo) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfGoalsPair(Integer home, Integer away) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfScore(AfGoalsPair halftime, AfGoalsPair fulltime) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfEvent(
			AfEventTime time,
			AfTeam team,
			AfNamedRef player,
			AfNamedRef assist,
			String type,
			String detail,
			String comments
	) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfEventTime(Integer elapsed, Integer extra) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfNamedRef(Long id, String name) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfLineup(
			AfTeam team,
			String formation,
			List<AfLineupPlayerWrapper> startXI,
			List<AfLineupPlayerWrapper> substitutes
	) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfLineupPlayerWrapper(AfLineupPlayer player) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfLineupPlayer(Long id, String name, Integer number, String pos, String grid) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfTeamStatistics(AfTeam team, List<AfStatEntry> statistics) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfStatEntry(String type, Object value) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfStandingsEnvelope(Object errors, List<AfStandingsWrapper> response) implements AfEnvelope {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfStandingsWrapper(AfStandingsLeague league) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfStandingsLeague(List<List<AfStandingRow>> standings) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfStandingRow(
			Integer rank,
			AfTeam team,
			Integer points,
			Integer goalsDiff,
			String group,
			String form,
			String description,
			AfStandingRecord all
	) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfStandingRecord(Integer played, Integer win, Integer draw, Integer lose, AfStandingGoals goals) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfStandingGoals(
			@JsonProperty("for") Integer scored,
			@JsonProperty("against") Integer conceded
	) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfTopPlayersEnvelope(Object errors, List<AfTopPlayerItem> response) implements AfEnvelope {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfTopPlayerItem(AfTopPlayerMeta player, List<AfPlayerStatBlock> statistics) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfTopPlayerMeta(Long id, String name) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfPlayerStatBlock(AfTeam team, AfPlayerGames games, AfPlayerGoals goals) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfPlayerGames(Integer appearences) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AfPlayerGoals(Integer total, Integer assists) {}
}
