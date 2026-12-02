package com.rigozdev.pichanguinha_fc.client;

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
import com.rigozdev.pichanguinha_fc.exception.ResourceNotFoundException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Proveedor simulado para desarrollo y demostración en tiempo real sin consumir cuota externa.
 * Genera ligas realistas (Premier League, La Liga, Champions League, Serie A) con partidos EN VIVO
 * que avanzan minuto a minuto y disparan actualizaciones reales en PostgreSQL -> SSE -> React.
 */
@Component
public class SimulatedLiveProvider implements FootballDataProvider {

	public static final String PROVIDER_NAME = "simulated-live";

	private final Map<String, ExternalCompetition> competitions = new LinkedHashMap<>();
	private final Map<String, List<MutableMatch>> matchesByComp = new ConcurrentHashMap<>();
	private final Map<String, List<MutableStanding>> standingsByComp = new ConcurrentHashMap<>();
	private final Random random = new Random(42);

	public SimulatedLiveProvider() {
		seedPremierLeague();
		seedLaLiga();
		seedChampionsLeague();
		seedSerieA();
	}

	@Override
	public String providerName() {
		return PROVIDER_NAME;
	}

	@Override
	public boolean standingsIncludeLiveMatches() {
		return true;
	}

	@Override
	public ExternalCompetition fetchCompetition(String competitionCode) {
		ExternalCompetition comp = competitions.get(competitionCode.toUpperCase());
		if (comp == null) {
			throw new ResourceNotFoundException("Competition not available in simulator: " + competitionCode);
		}
		return comp;
	}

	@Override
	public List<ExternalMatch> fetchMatches(String competitionCode) {
		List<MutableMatch> list = matchesByComp.get(competitionCode.toUpperCase());
		if (list == null) {
			return List.of();
		}
		return list.stream().map(MutableMatch::toExternal).toList();
	}

	@Override
	public List<ExternalMatch> fetchLiveMatches(List<String> competitionCodes) {
		List<ExternalMatch> result = new ArrayList<>();
		for (String code : competitionCodes) {
			List<MutableMatch> list = matchesByComp.get(code.toUpperCase());
			if (list != null) {
				for (MutableMatch m : list) {
					if (m.status.isLive()) {
						result.add(m.toExternal());
					}
				}
			}
		}
		return result;
	}

	@Override
	public List<ExternalStanding> fetchStandings(String competitionCode) {
		String code = competitionCode.toUpperCase();
		List<MutableStanding> list = standingsByComp.get(code);
		if (list == null) {
			return List.of();
		}
		StandingRankMapper mapper = new StandingRankMapper(code, list.size());
		return list.stream()
				.sorted(Comparator.comparingInt(MutableStanding::points).reversed()
						.thenComparing(Comparator.comparingInt(MutableStanding::goalDifference).reversed())
						.thenComparing(Comparator.comparingInt(MutableStanding::goalsFor).reversed()))
				.map(mapper::map)
				.toList();
	}

	@Override
	public Optional<ExternalMatchInsights> fetchMatchInsights(String competitionCode, String externalMatchId) {
		List<MutableMatch> list = matchesByComp.get(competitionCode.toUpperCase());
		if (list == null) {
			return Optional.empty();
		}
		MutableMatch match = list.stream()
				.filter(m -> m.externalId.equals(externalMatchId))
				.findFirst()
				.orElse(null);
		if (match == null) {
			return Optional.empty();
		}

		GameInfo info = new GameInfo("Estadio Simulado Arena", 52400, "M. Oliver");
		List<StatCategory> stats = List.of(
				new StatCategory("ATTACK", "Ataque", List.of(
						new StatMetric("possessionPct", "Posesión", match.homePossession + "%", (100 - match.homePossession) + "%", match.homePossession),
						new StatMetric("totalShots", "Remates totales", String.valueOf(match.homeShots), String.valueOf(match.awayShots), 55.0),
						new StatMetric("shotsOnTarget", "Remates al arco", String.valueOf(match.homeShotsOnTarget), String.valueOf(match.awayShotsOnTarget), 58.0),
						new StatMetric("wonCorners", "Tiros de esquina", String.valueOf(match.homeCorners), String.valueOf(match.awayCorners), 54.0)
				)),
				new StatCategory("DISCIPLINE", "Disciplina", List.of(
						new StatMetric("foulsCommitted", "Faltas cometidas", String.valueOf(match.homeFouls), String.valueOf(match.awayFouls), 48.0),
						new StatMetric("yellowCards", "Tarjetas amarillas", String.valueOf(match.homeYellow), String.valueOf(match.awayYellow), 45.0),
						new StatMetric("redCards", "Tarjetas rojas", String.valueOf(match.homeRed), String.valueOf(match.awayRed), 50.0)
				))
		);
		List<TimelineEvent> events = List.of(
				new TimelineEvent("GOAL", "23'", 1, "home", "B. Saka", "M. Ødegaard", "Goal"),
				new TimelineEvent("YELLOW_CARD", "41'", 1, "away", "V. van Dijk", null, "Yellow Card"),
				new TimelineEvent("HALFTIME", "45'", 1, "neutral", null, null, "Halftime"),
				new TimelineEvent("SUBSTITUTION", "64'", 2, "home", "L. Trossard", "G. Martinelli", "Substitution")
		);
		List<TeamLineup> lineups = List.of(
				new TeamLineup("home", match.homeTeam.shortName(), "4-3-3",
						List.of(
								new LineupPlayer("D. Raya", "1", "G", 1, false, false),
								new LineupPlayer("W. Saliba", "2", "D", 4, false, false),
								new LineupPlayer("M. Ødegaard", "8", "M", 8, false, false),
								new LineupPlayer("B. Saka", "7", "F", 10, false, false)
						),
						List.of(new LineupPlayer("L. Trossard", "19", "F", null, true, false))),
				new TeamLineup("away", match.awayTeam.shortName(), "4-2-3-1",
						List.of(
								new LineupPlayer("Alisson", "1", "G", 1, false, false),
								new LineupPlayer("V. van Dijk", "4", "D", 5, false, false),
								new LineupPlayer("A. Mac Allister", "10", "M", 8, false, false),
								new LineupPlayer("M. Salah", "11", "F", 11, false, false)
						),
						List.of(new LineupPlayer("C. Gakpo", "18", "F", null, false, false)))
		);
		List<TeamRecentForm> recentForm = List.of(
				new TeamRecentForm("home", match.homeTeam.shortName(), List.of(
						new RecentMatchSummary("CHE", "2-1", "W", true, "Premier League"),
						new RecentMatchSummary("TOT", "1-1", "D", false, "Premier League")
				)),
				new TeamRecentForm("away", match.awayTeam.shortName(), List.of(
						new RecentMatchSummary("MCI", "3-1", "W", true, "Premier League"),
						new RecentMatchSummary("NEW", "2-0", "W", false, "Premier League")
				))
		);
		return Optional.of(new ExternalMatchInsights(info, stats, events, lineups, recentForm));
	}

	@Override
	public Optional<ExternalCompetitionLeaders> fetchCompetitionLeaders(String competitionCode) {
		List<MutableStanding> standings = standingsByComp.get(competitionCode.toUpperCase());
		if (standings == null || standings.isEmpty()) {
			return Optional.empty();
		}
		ExternalTeam t1 = standings.get(0).team;
		ExternalTeam t2 = standings.size() > 1 ? standings.get(1).team : t1;
		return Optional.of(new ExternalCompetitionLeaders(
				List.of(
						new PlayerLeader(1, "Erling Haaland", t1.shortName(), t1.crestUrl(), 12, 11, 2, 11),
						new PlayerLeader(2, "Mohamed Salah", t2.shortName(), t2.crestUrl(), 12, 9, 5, 9)
				),
				List.of(
						new PlayerLeader(1, "Bukayo Saka", t1.shortName(), t1.crestUrl(), 12, 6, 8, 8),
						new PlayerLeader(2, "Cole Palmer", t2.shortName(), t2.crestUrl(), 12, 7, 6, 6)
				)
		));
	}

	/**
	 * Avanza 1 minuto en todos los partidos en vivo y opcionalmente anota un gol para probar
	 * el pipeline completo (DB -> SSE -> React) de forma instantánea.
	 */
	public synchronized void advanceSimulationTick(boolean forceGoal) {
		boolean goalScored = false;
		for (var entry : matchesByComp.entrySet()) {
			String compCode = entry.getKey();
			for (MutableMatch match : entry.getValue()) {
				if (!match.status.isLive()) {
					continue;
				}
				if (match.minute == null) {
					match.minute = 1;
				}
				match.minute = match.minute >= 90 ? 12 : match.minute + 1;
				match.status = (match.minute == 45) ? MatchStatus.PAUSED : MatchStatus.IN_PLAY;

				boolean scoreNow = (forceGoal && !goalScored) || random.nextInt(100) < 18;
				if (scoreNow && match.status == MatchStatus.IN_PLAY) {
					boolean homeScores = random.nextBoolean();
					if (homeScores) {
						match.homeScore = (match.homeScore == null ? 0 : match.homeScore) + 1;
						match.homeShots++;
						match.homeShotsOnTarget++;
						applyGoalToStandings(compCode, match.homeTeam.externalId(), match.awayTeam.externalId());
					} else {
						match.awayScore = (match.awayScore == null ? 0 : match.awayScore) + 1;
						match.awayShots++;
						match.awayShotsOnTarget++;
						applyGoalToStandings(compCode, match.awayTeam.externalId(), match.homeTeam.externalId());
					}
					goalScored = true;
				} else if (random.nextBoolean()) {
					match.homeShots++;
					if (random.nextBoolean()) {
						match.homeCorners++;
					}
				} else {
					match.awayShots++;
					if (random.nextBoolean()) {
						match.awayCorners++;
					}
				}
			}
		}
	}

	private void applyGoalToStandings(String compCode, String scorerTeamExtId, String concededTeamExtId) {
		List<MutableStanding> table = standingsByComp.get(compCode);
		if (table == null) {
			return;
		}
		for (MutableStanding row : table) {
			if (row.team.externalId().equals(scorerTeamExtId)) {
				row.goalsFor++;
				row.goalDifference++;
			} else if (row.team.externalId().equals(concededTeamExtId)) {
				row.goalsAgainst++;
				row.goalDifference--;
			}
		}
	}

	private void seedPremierLeague() {
		ExternalSeason season = new ExternalSeason("sim-pl-2026", LocalDate.of(2026, 8, 15), LocalDate.of(2027, 5, 23), 14);
		competitions.put("PL", new ExternalCompetition(
				"sim-comp-pl", "PL", "Premier League", "England",
				"https://crests.football-data.org/PL.png", season
		));

		ExternalTeam ars = new ExternalTeam("pl-ars", "Arsenal FC", "Arsenal", "ARS", "https://crests.football-data.org/57.png");
		ExternalTeam liv = new ExternalTeam("pl-liv", "Liverpool FC", "Liverpool", "LIV", "https://crests.football-data.org/64.png");
		ExternalTeam mci = new ExternalTeam("pl-mci", "Manchester City FC", "Man City", "MCI", "https://crests.football-data.org/65.png");
		ExternalTeam che = new ExternalTeam("pl-che", "Chelsea FC", "Chelsea", "CHE", "https://crests.football-data.org/61.png");
		ExternalTeam mun = new ExternalTeam("pl-mun", "Manchester United FC", "Man United", "MUN", "https://crests.football-data.org/66.png");
		ExternalTeam tot = new ExternalTeam("pl-tot", "Tottenham Hotspur FC", "Tottenham", "TOT", "https://crests.football-data.org/73.png");
		ExternalTeam avl = new ExternalTeam("pl-avl", "Aston Villa FC", "Aston Villa", "AVL", "https://crests.football-data.org/58.png");
		ExternalTeam newc = new ExternalTeam("pl-new", "Newcastle United FC", "Newcastle", "NEW", "https://crests.football-data.org/67.png");

		Instant now = Instant.now();
		matchesByComp.put("PL", new ArrayList<>(List.of(
				new MutableMatch("sim-pl-m1", "PL", season, ars, liv, 14, MatchStatus.IN_PLAY, 63, 2, 1, 1, 1, now.minus(75, ChronoUnit.MINUTES), 56, 13, 6, 7, 9, 1, 0, 10, 4, 4, 11, 2, 0),
				new MutableMatch("sim-pl-m2", "PL", season, mci, che, 14, MatchStatus.IN_PLAY, 38, 1, 1, 1, 1, now.minus(40, ChronoUnit.MINUTES), 61, 9, 4, 5, 6, 1, 0, 7, 3, 2, 8, 1, 0),
				new MutableMatch("sim-pl-m3", "PL", season, mun, tot, 14, MatchStatus.FINISHED, 90, 2, 0, 1, 0, now.minus(3, ChronoUnit.HOURS), 49, 14, 5, 6, 12, 2, 0, 11, 3, 5, 10, 3, 0),
				new MutableMatch("sim-pl-m4", "PL", season, avl, newc, 14, MatchStatus.TIMED, null, null, null, null, null, now.plus(2, ChronoUnit.HOURS), 50, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
		)));

		standingsByComp.put("PL", new ArrayList<>(List.of(
				new MutableStanding(liv, 14, 10, 3, 1, 33, 31, 11, "W,W,D,W,W"),
				new MutableStanding(ars, 14, 10, 2, 2, 32, 29, 12, "W,W,W,D,W"),
				new MutableStanding(mci, 14, 9, 3, 2, 30, 33, 15, "W,D,W,W,L"),
				new MutableStanding(che, 14, 8, 3, 3, 27, 27, 16, "W,W,L,D,W"),
				new MutableStanding(avl, 13, 7, 4, 2, 25, 22, 14, "D,W,W,D,W"),
				new MutableStanding(newc, 13, 6, 4, 3, 22, 20, 15, "W,L,W,D,W"),
				new MutableStanding(mun, 14, 6, 3, 5, 21, 19, 18, "W,L,D,W,L"),
				new MutableStanding(tot, 14, 5, 3, 6, 18, 21, 20, "L,W,L,D,L")
		)));
	}

	private void seedLaLiga() {
		ExternalSeason season = new ExternalSeason("sim-pd-2026", LocalDate.of(2026, 8, 16), LocalDate.of(2027, 5, 24), 14);
		competitions.put("PD", new ExternalCompetition(
				"sim-comp-pd", "PD", "La Liga", "Spain",
				"https://crests.football-data.org/PD.png", season
		));

		ExternalTeam rma = new ExternalTeam("pd-rma", "Real Madrid CF", "Real Madrid", "RMA", "https://crests.football-data.org/86.png");
		ExternalTeam bar = new ExternalTeam("pd-bar", "FC Barcelona", "Barcelona", "FCB", "https://crests.football-data.org/81.png");
		ExternalTeam atm = new ExternalTeam("pd-atm", "Club Atlético de Madrid", "Atleti", "ATM", "https://crests.football-data.org/78.png");
		ExternalTeam ath = new ExternalTeam("pd-ath", "Athletic Club", "Athletic", "ATH", "https://crests.football-data.org/77.png");

		Instant now = Instant.now();
		matchesByComp.put("PD", new ArrayList<>(List.of(
				new MutableMatch("sim-pd-m1", "PD", season, rma, bar, 14, MatchStatus.IN_PLAY, 71, 2, 2, 1, 1, now.minus(85, ChronoUnit.MINUTES), 48, 15, 7, 6, 11, 2, 0, 14, 6, 5, 9, 2, 0),
				new MutableMatch("sim-pd-m2", "PD", season, atm, ath, 14, MatchStatus.FINISHED, 90, 1, 0, 0, 0, now.minus(4, ChronoUnit.HOURS), 52, 11, 4, 4, 13, 3, 0, 8, 2, 3, 14, 2, 0)
		)));

		standingsByComp.put("PD", new ArrayList<>(List.of(
				new MutableStanding(bar, 14, 11, 2, 1, 35, 38, 12, "W,W,W,D,W"),
				new MutableStanding(rma, 14, 10, 3, 1, 33, 32, 13, "W,D,W,W,W"),
				new MutableStanding(atm, 14, 9, 3, 2, 30, 24, 10, "W,W,D,W,W"),
				new MutableStanding(ath, 14, 7, 4, 3, 25, 21, 15, "L,W,W,D,W")
		)));
	}

	private void seedChampionsLeague() {
		ExternalSeason season = new ExternalSeason("sim-cl-2026", LocalDate.of(2026, 9, 15), LocalDate.of(2027, 5, 30), 5);
		competitions.put("CL", new ExternalCompetition(
				"sim-comp-cl", "CL", "UEFA Champions League", "Europe",
				"https://crests.football-data.org/CL.png", season
		));

		ExternalTeam bay = new ExternalTeam("cl-bay", "FC Bayern München", "Bayern", "FCB", "https://crests.football-data.org/5.png");
		ExternalTeam psg = new ExternalTeam("cl-psg", "Paris Saint-Germain FC", "PSG", "PSG", "https://crests.football-data.org/524.png");
		ExternalTeam intm = new ExternalTeam("cl-int", "FC Internazionale Milano", "Inter", "INT", "https://crests.football-data.org/108.png");
		ExternalTeam bvb = new ExternalTeam("cl-bvb", "Borussia Dortmund", "Dortmund", "BVB", "https://crests.football-data.org/4.png");

		Instant now = Instant.now();
		matchesByComp.put("CL", new ArrayList<>(List.of(
				new MutableMatch("sim-cl-m1", "CL", season, bay, psg, 5, MatchStatus.IN_PLAY, 52, 3, 1, 2, 1, now.minus(65, ChronoUnit.MINUTES), 58, 16, 8, 8, 8, 1, 0, 9, 4, 3, 10, 2, 0),
				new MutableMatch("sim-cl-m2", "CL", season, intm, bvb, 5, MatchStatus.TIMED, null, null, null, null, null, now.plus(3, ChronoUnit.HOURS), 50, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
		)));

		standingsByComp.put("CL", new ArrayList<>(List.of(
				new MutableStanding(bay, 5, 4, 1, 0, 13, 15, 4, "W,W,D,W,W"),
				new MutableStanding(intm, 4, 3, 1, 0, 10, 9, 2, "W,W,W,D"),
				new MutableStanding(bvb, 4, 3, 0, 1, 9, 11, 6, "W,L,W,W"),
				new MutableStanding(psg, 5, 2, 1, 2, 7, 8, 9, "L,W,D,W,L")
		)));
	}

	private void seedSerieA() {
		ExternalSeason season = new ExternalSeason("sim-sa-2026", LocalDate.of(2026, 8, 22), LocalDate.of(2027, 5, 23), 13);
		competitions.put("SA", new ExternalCompetition(
				"sim-comp-sa", "SA", "Serie A", "Italy",
				"https://crests.football-data.org/SA.png", season
		));

		ExternalTeam nap = new ExternalTeam("sa-nap", "SSC Napoli", "Napoli", "NAP", "https://crests.football-data.org/113.png");
		ExternalTeam mil = new ExternalTeam("sa-mil", "AC Milan", "AC Milan", "MIL", "https://crests.football-data.org/98.png");
		ExternalTeam juv = new ExternalTeam("sa-juv", "Juventus FC", "Juventus", "JUV", "https://crests.football-data.org/109.png");
		ExternalTeam ata = new ExternalTeam("sa-ata", "Atalanta BC", "Atalanta", "ATA", "https://crests.football-data.org/102.png");

		Instant now = Instant.now();
		matchesByComp.put("SA", new ArrayList<>(List.of(
				new MutableMatch("sim-sa-m1", "SA", season, nap, mil, 13, MatchStatus.FINISHED, 90, 2, 1, 1, 0, now.minus(5, ChronoUnit.HOURS), 54, 12, 5, 6, 11, 2, 0, 10, 4, 4, 13, 3, 0),
				new MutableMatch("sim-sa-m2", "SA", season, juv, ata, 13, MatchStatus.TIMED, null, null, null, null, null, now.plus(4, ChronoUnit.HOURS), 50, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
		)));

		standingsByComp.put("SA", new ArrayList<>(List.of(
				new MutableStanding(nap, 13, 10, 2, 1, 32, 26, 9, "W,W,W,D,W"),
				new MutableStanding(ata, 12, 8, 2, 2, 26, 28, 14, "W,W,W,L,W"),
				new MutableStanding(juv, 12, 7, 4, 1, 25, 20, 8, "D,W,D,W,W"),
				new MutableStanding(mil, 13, 7, 2, 4, 23, 22, 16, "L,W,W,L,W")
		)));
	}

	private static final class StandingRankMapper {
		private final String competitionCode;
		private final int groupSize;
		private int rank = 1;

		StandingRankMapper(String competitionCode, int groupSize) {
			this.competitionCode = competitionCode;
			this.groupSize = groupSize;
		}

		ExternalStanding map(MutableStanding s) {
			int position = rank++;
			StandingZoneResolver.ResolvedZone zone = StandingZoneResolver.resolve(
					competitionCode, position, groupSize, null
			);
			return new ExternalStanding(
					position,
					null,
					0,
					s.team,
					s.playedGames,
					s.won,
					s.draw,
					s.lost,
					s.points,
					s.goalsFor,
					s.goalsAgainst,
					s.goalDifference,
					StandingZoneResolver.normalizeForm(s.form),
					zone.zoneCode(),
					zone.zoneLabel()
			);
		}
	}

	private static final class MutableStanding {
		final ExternalTeam team;
		int playedGames;
		int won;
		int draw;
		int lost;
		int points;
		int goalsFor;
		int goalsAgainst;
		int goalDifference;
		String form;

		MutableStanding(ExternalTeam team, int playedGames, int won, int draw, int lost, int points, int goalsFor, int goalsAgainst, String form) {
			this.team = team;
			this.playedGames = playedGames;
			this.won = won;
			this.draw = draw;
			this.lost = lost;
			this.points = points;
			this.goalsFor = goalsFor;
			this.goalsAgainst = goalsAgainst;
			this.goalDifference = goalsFor - goalsAgainst;
			this.form = form;
		}

		int points() { return points; }
		int goalDifference() { return goalDifference; }
		int goalsFor() { return goalsFor; }
	}

	private static final class MutableMatch {
		final String externalId;
		final String competitionCode;
		final ExternalSeason season;
		final ExternalTeam homeTeam;
		final ExternalTeam awayTeam;
		final Integer matchday;
		MatchStatus status;
		Integer minute;
		Integer homeScore;
		Integer awayScore;
		Integer halfTimeHomeScore;
		Integer halfTimeAwayScore;
		final Instant utcDate;
		int homePossession;
		int homeShots;
		int homeShotsOnTarget;
		int homeCorners;
		int homeFouls;
		int homeYellow;
		int homeRed;
		int awayShots;
		int awayShotsOnTarget;
		int awayCorners;
		int awayFouls;
		int awayYellow;
		int awayRed;

		MutableMatch(
				String externalId, String competitionCode, ExternalSeason season,
				ExternalTeam homeTeam, ExternalTeam awayTeam, Integer matchday,
				MatchStatus status, Integer minute, Integer homeScore, Integer awayScore,
				Integer halfTimeHomeScore, Integer halfTimeAwayScore, Instant utcDate,
				int homePossession, int homeShots, int homeShotsOnTarget, int homeCorners, int homeFouls, int homeYellow, int homeRed,
				int awayShots, int awayShotsOnTarget, int awayCorners, int awayFouls, int awayYellow, int awayRed
		) {
			this.externalId = externalId;
			this.competitionCode = competitionCode;
			this.season = season;
			this.homeTeam = homeTeam;
			this.awayTeam = awayTeam;
			this.matchday = matchday;
			this.status = status;
			this.minute = minute;
			this.homeScore = homeScore;
			this.awayScore = awayScore;
			this.halfTimeHomeScore = halfTimeHomeScore;
			this.halfTimeAwayScore = halfTimeAwayScore;
			this.utcDate = utcDate;
			this.homePossession = homePossession;
			this.homeShots = homeShots;
			this.homeShotsOnTarget = homeShotsOnTarget;
			this.homeCorners = homeCorners;
			this.homeFouls = homeFouls;
			this.homeYellow = homeYellow;
			this.homeRed = homeRed;
			this.awayShots = awayShots;
			this.awayShotsOnTarget = awayShotsOnTarget;
			this.awayCorners = awayCorners;
			this.awayFouls = awayFouls;
			this.awayYellow = awayYellow;
			this.awayRed = awayRed;
		}

		ExternalMatch toExternal() {
			List<ExternalMatchStat> stats = (status == MatchStatus.TIMED || status == MatchStatus.SCHEDULED)
					? List.of()
					: List.of(
							new ExternalMatchStat(homeTeam.externalId(), homePossession, homeShots, homeShotsOnTarget, homeCorners, homeFouls, homeYellow, homeRed),
							new ExternalMatchStat(awayTeam.externalId(), 100 - homePossession, awayShots, awayShotsOnTarget, awayCorners, awayFouls, awayYellow, awayRed)
					);
			return new ExternalMatch(
					externalId, competitionCode, season, homeTeam, awayTeam, matchday,
					status, minute, homeScore, awayScore, halfTimeHomeScore, halfTimeAwayScore,
					utcDate, stats
			);
		}
	}
}
