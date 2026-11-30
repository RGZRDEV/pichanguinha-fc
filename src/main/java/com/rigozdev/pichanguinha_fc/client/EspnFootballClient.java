package com.rigozdev.pichanguinha_fc.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalCompetition;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatch;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatchStat;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalSeason;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalStanding;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalTeam;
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
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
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

	@Override
	public Optional<ExternalMatchInsights> fetchMatchInsights(String competitionCode, String externalMatchId) {
		if (externalMatchId == null || externalMatchId.isBlank()) {
			return Optional.empty();
		}
		LeagueSpec spec = LEAGUES.get(competitionCode.trim().toUpperCase(Locale.ROOT));
		if (spec == null) {
			return Optional.empty();
		}
		EspnSummaryPayload summary;
		try {
			summary = siteClient.get()
					.uri("/{slug}/summary?event={eventId}", spec.slug(), externalMatchId.trim())
					.retrieve()
					.body(EspnSummaryPayload.class);
		} catch (RestClientException ex) {
			log.warn("ESPN match summary fetch failed for {}/{}: {}", spec.code(), externalMatchId, ex.getMessage());
			return Optional.empty();
		}
		if (summary == null) {
			return Optional.empty();
		}

		EspnBoxscoreTeam homeBox = findBoxscoreTeam(summary.boxscore(), "home", 0);
		EspnBoxscoreTeam awayBox = findBoxscoreTeam(summary.boxscore(), "away", 1);
		String homeTeamId = resolveTeamId(homeBox != null ? homeBox.team() : null, summary.rosters(), "home");
		String awayTeamId = resolveTeamId(awayBox != null ? awayBox.team() : null, summary.rosters(), "away");

		GameInfo gameInfo = mapGameInfo(summary.gameInfo());
		List<StatCategory> statCategories = buildStatCategories(homeBox, awayBox);
		List<TimelineEvent> events = mapKeyEvents(summary.keyEvents(), homeTeamId, awayTeamId);
		List<TeamLineup> lineups = mapLineups(summary.rosters());
		List<TeamRecentForm> recentForm = mapLastFiveGames(summary.lastFiveGames(), homeTeamId, awayTeamId);

		return Optional.of(new ExternalMatchInsights(gameInfo, statCategories, events, lineups, recentForm));
	}

	@Override
	public Optional<ExternalCompetitionLeaders> fetchCompetitionLeaders(String competitionCode) {
		LeagueSpec spec = LEAGUES.get(competitionCode.trim().toUpperCase(Locale.ROOT));
		if (spec == null) {
			return Optional.empty();
		}
		EspnLeagueStatisticsPayload payload;
		try {
			payload = siteClient.get()
					.uri("/{slug}/statistics", spec.slug())
					.retrieve()
					.body(EspnLeagueStatisticsPayload.class);
		} catch (RestClientException ex) {
			log.warn("ESPN league statistics fetch failed for {}: {}", spec.code(), ex.getMessage());
			return Optional.empty();
		}
		if (payload == null || payload.stats() == null || payload.stats().isEmpty()) {
			return Optional.empty();
		}

		List<PlayerLeader> topScorers = List.of();
		List<PlayerLeader> topAssists = List.of();
		for (EspnLeaderCategory cat : payload.stats()) {
			if (cat == null || cat.name() == null || cat.leaders() == null) {
				continue;
			}
			if ("goalsLeaders".equalsIgnoreCase(cat.name())) {
				topScorers = mapLeaders(cat.leaders(), true);
			} else if ("assistsLeaders".equalsIgnoreCase(cat.name())) {
				topAssists = mapLeaders(cat.leaders(), false);
			}
		}

		return Optional.of(new ExternalCompetitionLeaders(topScorers, topAssists));
	}

	private EspnBoxscoreTeam findBoxscoreTeam(EspnBoxscore boxscore, String side, int fallbackIdx) {
		if (boxscore == null || boxscore.teams() == null || boxscore.teams().isEmpty()) {
			return null;
		}
		for (EspnBoxscoreTeam bt : boxscore.teams()) {
			if (bt != null && side.equalsIgnoreCase(bt.homeAway())) {
				return bt;
			}
		}
		return boxscore.teams().size() > fallbackIdx ? boxscore.teams().get(fallbackIdx) : null;
	}

	private String resolveTeamId(EspnTeam boxTeam, List<EspnRoster> rosters, String side) {
		if (boxTeam != null && boxTeam.id() != null) {
			return boxTeam.id();
		}
		if (rosters != null) {
			for (EspnRoster r : rosters) {
				if (r != null && side.equalsIgnoreCase(r.homeAway()) && r.team() != null && r.team().id() != null) {
					return r.team().id();
				}
			}
		}
		return null;
	}

	private GameInfo mapGameInfo(EspnGameInfo info) {
		if (info == null) {
			return null;
		}
		String venue = info.venue() != null ? info.venue().fullName() : null;
		Integer attendance = (info.attendance() != null && info.attendance() > 0) ? info.attendance() : null;
		String referee = (info.officials() != null && !info.officials().isEmpty())
				? info.officials().getFirst().displayName()
				: null;
		if (venue == null && attendance == null && referee == null) {
			return null;
		}
		return new GameInfo(venue, attendance, referee);
	}

	private List<StatCategory> buildStatCategories(EspnBoxscoreTeam homeBox, EspnBoxscoreTeam awayBox) {
		if (homeBox == null || awayBox == null
				|| homeBox.statistics() == null || awayBox.statistics() == null
				|| homeBox.statistics().isEmpty() || awayBox.statistics().isEmpty()) {
			return List.of();
		}

		Map<String, String> h = indexBoxStats(homeBox.statistics());
		Map<String, String> a = indexBoxStats(awayBox.statistics());

		List<StatCategory> categories = new ArrayList<>();

		List<StatMetric> attack = new ArrayList<>();
		addPctMetric(attack, "possessionPct", "Posesión", h.get("possessionPct"), a.get("possessionPct"));
		addCountMetric(attack, "totalShots", "Remates totales", h.get("totalShots"), a.get("totalShots"));
		addCountMetric(attack, "shotsOnTarget", "Remates al arco", h.get("shotsOnTarget"), a.get("shotsOnTarget"));
		addRatioPctMetric(attack, "shotPct", "Precisión de disparo", h.get("shotPct"), a.get("shotPct"));
		addCountMetric(attack, "blockedShots", "Remates bloqueados", h.get("blockedShots"), a.get("blockedShots"));
		addCountMetric(attack, "wonCorners", "Tiros de esquina", h.get("wonCorners"), a.get("wonCorners"));
		addCountMetric(attack, "offsides", "Fueras de juego", h.get("offsides"), a.get("offsides"));
		Integer hPenShots = parseRoundedInt(h.get("penaltyKickShots"));
		Integer aPenShots = parseRoundedInt(a.get("penaltyKickShots"));
		if ((hPenShots != null && hPenShots > 0) || (aPenShots != null && aPenShots > 0)) {
			addFractionMetric(attack, "penalties", "Penales",
					h.get("penaltyKickGoals"), h.get("penaltyKickShots"),
					a.get("penaltyKickGoals"), a.get("penaltyKickShots"));
		}
		if (!attack.isEmpty()) {
			categories.add(new StatCategory("ATTACK", "Ataque", attack));
		}

		List<StatMetric> passing = new ArrayList<>();
		addFractionMetric(passing, "passes", "Pases precisos",
				h.get("accuratePasses"), h.get("totalPasses"),
				a.get("accuratePasses"), a.get("totalPasses"));
		addFractionMetric(passing, "crosses", "Centros precisos",
				h.get("accurateCrosses"), h.get("totalCrosses"),
				a.get("accurateCrosses"), a.get("totalCrosses"));
		addFractionMetric(passing, "longBalls", "Balones largos",
				h.get("accurateLongBalls"), h.get("totalLongBalls"),
				a.get("accurateLongBalls"), a.get("totalLongBalls"));
		if (!passing.isEmpty()) {
			categories.add(new StatCategory("PASSING", "Pases y distribución", passing));
		}

		List<StatMetric> defense = new ArrayList<>();
		addCountMetric(defense, "saves", "Atajadas", h.get("saves"), a.get("saves"));
		addFractionMetric(defense, "tackles", "Entradas efectivas",
				h.get("effectiveTackles"), h.get("totalTackles"),
				a.get("effectiveTackles"), a.get("totalTackles"));
		addCountMetric(defense, "interceptions", "Intercepciones", h.get("interceptions"), a.get("interceptions"));
		addCountMetric(defense, "clearances", "Despejes",
				h.getOrDefault("effectiveClearance", h.get("totalClearance")),
				a.getOrDefault("effectiveClearance", a.get("totalClearance")));
		if (!defense.isEmpty()) {
			categories.add(new StatCategory("DEFENSE", "Defensa y portería", defense));
		}

		List<StatMetric> discipline = new ArrayList<>();
		addCountMetric(discipline, "foulsCommitted", "Faltas cometidas", h.get("foulsCommitted"), a.get("foulsCommitted"));
		addCountMetric(discipline, "yellowCards", "Tarjetas amarillas", h.get("yellowCards"), a.get("yellowCards"));
		addCountMetric(discipline, "redCards", "Tarjetas rojas", h.get("redCards"), a.get("redCards"));
		if (!discipline.isEmpty()) {
			categories.add(new StatCategory("DISCIPLINE", "Disciplina", discipline));
		}

		return categories;
	}

	private static Map<String, String> indexBoxStats(List<EspnCompetitorStat> stats) {
		Map<String, String> map = new LinkedHashMap<>();
		for (EspnCompetitorStat s : stats) {
			if (s != null && s.name() != null && s.displayValue() != null) {
				map.put(s.name(), s.displayValue().trim());
			}
		}
		return map;
	}

	private static void addPctMetric(List<StatMetric> list, String key, String label, String rawH, String rawA) {
		Double hVal = parseDouble(rawH);
		Double aVal = parseDouble(rawA);
		if (hVal == null && aVal == null) return;
		double hv = hVal != null ? hVal : 50.0;
		double av = aVal != null ? aVal : 50.0;
		list.add(new StatMetric(key, label, Math.round(hv) + "%", Math.round(av) + "%", sharePct(hv, av)));
	}

	private static void addRatioPctMetric(List<StatMetric> list, String key, String label, String rawH, String rawA) {
		Double hVal = parseDouble(rawH);
		Double aVal = parseDouble(rawA);
		if (hVal == null && aVal == null) return;
		double hv = hVal != null ? (hVal <= 1.0 ? hVal * 100.0 : hVal) : 0.0;
		double av = aVal != null ? (aVal <= 1.0 ? aVal * 100.0 : aVal) : 0.0;
		list.add(new StatMetric(key, label, Math.round(hv) + "%", Math.round(av) + "%", sharePct(hv, av)));
	}

	private static void addCountMetric(List<StatMetric> list, String key, String label, String rawH, String rawA) {
		Integer hVal = parseRoundedInt(rawH);
		Integer aVal = parseRoundedInt(rawA);
		if (hVal == null && aVal == null) return;
		int hv = hVal != null ? hVal : 0;
		int av = aVal != null ? aVal : 0;
		list.add(new StatMetric(key, label, String.valueOf(hv), String.valueOf(av), sharePct(hv, av)));
	}

	private static void addFractionMetric(
			List<StatMetric> list,
			String key,
			String label,
			String rawHAcc,
			String rawHTot,
			String rawAAcc,
			String rawATot
	) {
		Integer hAcc = parseRoundedInt(rawHAcc);
		Integer hTot = parseRoundedInt(rawHTot);
		Integer aAcc = parseRoundedInt(rawAAcc);
		Integer aTot = parseRoundedInt(rawATot);
		if (hTot == null && aTot == null) return;
		int ha = hAcc != null ? hAcc : 0;
		int ht = hTot != null ? hTot : 0;
		int aa = aAcc != null ? aAcc : 0;
		int at = aTot != null ? aTot : 0;
		String hDisp = ht > 0 ? ha + "/" + ht + " (" + Math.round((ha * 100.0) / ht) + "%)" : String.valueOf(ha);
		String aDisp = at > 0 ? aa + "/" + at + " (" + Math.round((aa * 100.0) / at) + "%)" : String.valueOf(aa);
		list.add(new StatMetric(key, label, hDisp, aDisp, sharePct(ha, aa)));
	}

	private static double sharePct(double home, double away) {
		double total = home + away;
		return total <= 0 ? 50.0 : Math.round((home / total) * 1000.0) / 10.0;
	}

	private static Double parseDouble(String raw) {
		if (raw == null || raw.isBlank()) return null;
		try {
			return Double.parseDouble(raw.trim().replace("%", "").replace("+", ""));
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private List<TimelineEvent> mapKeyEvents(List<EspnKeyEvent> keyEvents, String homeTeamId, String awayTeamId) {
		if (keyEvents == null || keyEvents.isEmpty()) {
			return List.of();
		}
		List<TimelineEvent> result = new ArrayList<>();
		for (EspnKeyEvent ke : keyEvents) {
			if (ke == null || ke.type() == null || ke.type().text() == null) {
				continue;
			}
			String rawType = ke.type().text().trim();
			String lower = rawType.toLowerCase(Locale.ROOT);
			String mappedType;
			if (Boolean.TRUE.equals(ke.scoringPlay()) || lower.contains("goal")) {
				if (lower.contains("own goal")) {
					mappedType = "OWN_GOAL";
				} else if (lower.contains("penalty")) {
					mappedType = "PENALTY_GOAL";
				} else {
					mappedType = "GOAL";
				}
			} else if (lower.contains("second yellow")) {
				mappedType = "SECOND_YELLOW";
			} else if (lower.contains("red card") || Boolean.TRUE.equals(ke.redCard())) {
				mappedType = "RED_CARD";
			} else if (lower.contains("yellow card") || Boolean.TRUE.equals(ke.yellowCard())) {
				mappedType = "YELLOW_CARD";
			} else if (lower.contains("substitution")) {
				mappedType = "SUBSTITUTION";
			} else if (lower.contains("var")) {
				mappedType = "VAR";
			} else if (lower.equals("halftime")) {
				mappedType = "HALFTIME";
			} else if (lower.contains("end regular time") || lower.contains("full time")) {
				mappedType = "FULLTIME";
			} else {
				continue;
			}

			String teamId = ke.team() != null ? ke.team().id() : null;
			String side = "neutral";
			if (teamId != null && teamId.equals(homeTeamId)) {
				side = "home";
			} else if (teamId != null && teamId.equals(awayTeamId)) {
				side = "away";
			}

			String primary = null;
			String secondary = null;
			if (ke.participants() != null && !ke.participants().isEmpty()) {
				EspnParticipant p0 = ke.participants().get(0);
				if (p0 != null && p0.athlete() != null) {
					primary = p0.athlete().displayName();
				}
				if (ke.participants().size() > 1) {
					EspnParticipant p1 = ke.participants().get(1);
					if (p1 != null && p1.athlete() != null) {
						secondary = p1.athlete().displayName();
					}
				}
			}

			String clock = ke.clock() != null ? ke.clock().displayValue() : null;
			Integer period = ke.period() != null ? ke.period().number() : null;
			result.add(new TimelineEvent(mappedType, clock, period, side, primary, secondary, rawType));
		}
		return result;
	}

	private List<TeamLineup> mapLineups(List<EspnRoster> rosters) {
		if (rosters == null || rosters.isEmpty()) {
			return List.of();
		}
		List<TeamLineup> lineups = new ArrayList<>();
		for (EspnRoster roster : rosters) {
			if (roster == null || roster.roster() == null || roster.roster().isEmpty()) {
				continue;
			}
			String side = "away".equalsIgnoreCase(roster.homeAway()) ? "away" : "home";
			String teamName = roster.team() != null
					? nonBlank(roster.team().shortDisplayName(), roster.team().displayName())
					: side;
			List<LineupPlayer> starters = new ArrayList<>();
			List<LineupPlayer> substitutes = new ArrayList<>();
			for (EspnRosterEntry entry : roster.roster()) {
				if (entry == null || entry.athlete() == null || entry.athlete().displayName() == null) {
					continue;
				}
				LineupPlayer player = new LineupPlayer(
						entry.athlete().displayName(),
						entry.jersey(),
						entry.position() != null ? entry.position().abbreviation() : null,
						entry.formationPlace(),
						Boolean.TRUE.equals(entry.subbedIn()),
						Boolean.TRUE.equals(entry.subbedOut())
				);
				if (Boolean.TRUE.equals(entry.starter())) {
					starters.add(player);
				} else {
					substitutes.add(player);
				}
			}
			starters.sort(Comparator.comparingInt(p -> p.formationPlace() != null ? p.formationPlace() : 99));
			lineups.add(new TeamLineup(side, teamName, roster.formation(), starters, substitutes));
		}
		lineups.sort(Comparator.comparingInt(l -> "home".equals(l.side()) ? 0 : 1));
		return lineups;
	}

	private List<TeamRecentForm> mapLastFiveGames(
			List<EspnLastFiveTeam> lastFiveGames,
			String homeTeamId,
			String awayTeamId
	) {
		if (lastFiveGames == null || lastFiveGames.isEmpty()) {
			return List.of();
		}
		List<TeamRecentForm> forms = new ArrayList<>();
		for (int i = 0; i < lastFiveGames.size(); i++) {
			EspnLastFiveTeam entry = lastFiveGames.get(i);
			if (entry == null || entry.events() == null || entry.events().isEmpty()) {
				continue;
			}
			String teamId = entry.team() != null ? entry.team().id() : null;
			String side;
			if (teamId != null && teamId.equals(homeTeamId)) {
				side = "home";
			} else if (teamId != null && teamId.equals(awayTeamId)) {
				side = "away";
			} else {
				side = i == 0 ? "home" : "away";
			}
			String teamName = entry.team() != null
					? nonBlank(entry.team().shortDisplayName(), entry.team().displayName())
					: side;
			List<RecentMatchSummary> matches = new ArrayList<>();
			for (EspnLastFiveEvent ev : entry.events()) {
				if (ev == null) continue;
				String opp = ev.opponent() != null
						? nonBlank(ev.opponent().shortDisplayName(), ev.opponent().abbreviation())
						: "Rival";
				String res = ev.gameResult() != null ? ev.gameResult().trim().toUpperCase(Locale.ROOT) : "";
				boolean isHome = "vs".equalsIgnoreCase(ev.atVs());
				String teamPerspectiveScore = formatTeamPerspectiveScore(ev, isHome);
				String compName = (ev.leagueAbbreviation() != null && !ev.leagueAbbreviation().isBlank())
						? ev.leagueAbbreviation().trim()
						: null;
				matches.add(new RecentMatchSummary(opp, teamPerspectiveScore, res, isHome, compName));
			}
			if (!matches.isEmpty()) {
				forms.add(new TeamRecentForm(side, teamName, matches));
			}
		}
		forms.sort(Comparator.comparingInt(f -> "home".equals(f.side()) ? 0 : 1));
		return forms;
	}

	private static String formatTeamPerspectiveScore(EspnLastFiveEvent ev, boolean isHome) {
		Integer h = parseScore(ev.homeTeamScore());
		Integer a = parseScore(ev.awayTeamScore());
		if (h != null && a != null) {
			return isHome ? (h + "-" + a) : (a + "-" + h);
		}
		return ev.score();
	}

	private List<PlayerLeader> mapLeaders(List<EspnLeaderEntry> entries, boolean isGoals) {
		List<PlayerLeader> leaders = new ArrayList<>();
		int rank = 1;
		for (EspnLeaderEntry entry : entries) {
			if (rank > 15) break;
			if (entry == null || entry.athlete() == null || entry.athlete().displayName() == null) {
				continue;
			}
			EspnLeaderAthlete athlete = entry.athlete();
			String teamName = athlete.team() != null
					? nonBlank(athlete.team().shortDisplayName(), athlete.team().displayName())
					: "";
			String crestUrl = (athlete.team() != null && athlete.team().logos() != null && !athlete.team().logos().isEmpty())
					? athlete.team().logos().getFirst().href()
					: null;
			Map<String, EspnStat> statMap = indexStats(athlete.statistics());
			int appearances = statInt(statMap, "appearances", 0);
			int goals = statInt(statMap, "totalGoals", 0);
			int assists = statInt(statMap, "goalAssists", 0);
			int primaryVal = isGoals ? goals : assists;
			if (primaryVal <= 0 && entry.value() != null) {
				primaryVal = (int) Math.round(entry.value());
			}
			leaders.add(new PlayerLeader(
					rank++,
					athlete.displayName(),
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

	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnBoxscoreTeam(EspnTeam team, String homeAway, List<EspnCompetitorStat> statistics) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnBoxscore(List<EspnBoxscoreTeam> teams) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnVenue(String fullName) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnOfficial(String displayName) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnGameInfo(EspnVenue venue, Integer attendance, List<EspnOfficial> officials) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnEventType(String text) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnClock(String displayValue) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnPeriod(Integer number) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnAthleteRef(String displayName) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnParticipant(EspnAthleteRef athlete) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnKeyEvent(
			EspnEventType type,
			EspnClock clock,
			EspnPeriod period,
			EspnTeam team,
			Boolean scoringPlay,
			Boolean yellowCard,
			Boolean redCard,
			List<EspnParticipant> participants
	) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnPosition(String abbreviation) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnRosterEntry(
			EspnAthleteRef athlete,
			String jersey,
			Boolean starter,
			EspnPosition position,
			Integer formationPlace,
			Boolean subbedIn,
			Boolean subbedOut
	) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnRoster(EspnTeam team, String homeAway, String formation, List<EspnRosterEntry> roster) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnLastFiveEvent(
			String score,
			String homeTeamScore,
			String awayTeamScore,
			String gameResult,
			String atVs,
			String leagueAbbreviation,
			EspnTeam opponent
	) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnLastFiveTeam(EspnTeam team, List<EspnLastFiveEvent> events) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnSummaryPayload(
			EspnBoxscore boxscore,
			EspnGameInfo gameInfo,
			List<EspnKeyEvent> keyEvents,
			List<EspnRoster> rosters,
			List<EspnLastFiveTeam> lastFiveGames
	) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnLeaderAthlete(String displayName, EspnTeam team, List<EspnStat> statistics) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnLeaderEntry(Double value, String displayValue, EspnLeaderAthlete athlete) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnLeaderCategory(String name, String displayName, List<EspnLeaderEntry> leaders) {}
	@JsonIgnoreProperties(ignoreUnknown = true)
	record EspnLeagueStatisticsPayload(List<EspnLeaderCategory> stats) {}
}
