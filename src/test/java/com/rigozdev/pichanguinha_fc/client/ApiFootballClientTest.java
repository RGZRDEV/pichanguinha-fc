package com.rigozdev.pichanguinha_fc.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.entity.StandingZone;
import com.rigozdev.pichanguinha_fc.exception.ExternalProviderException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class ApiFootballClientTest {

	private static final String BASE = "https://v3.football.api-sports.io";
	private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-02T20:00:00Z"), ZoneOffset.UTC);

	@Test
	void cachesLeagueMetadataAndMapsWindowedMatchesIncludingBundesliga() {
		RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		ApiFootballClient client = new ApiFootballClient(builder.build(), "demo-pro-key", FIXED_CLOCK);

		server.expect(requestTo(BASE + "/leagues?id=78&current=true"))
				.andExpect(header("x-apisports-key", "demo-pro-key"))
				.andRespond(withSuccess("""
						{
						  "errors": [],
						  "response": [
						    {
						      "league": { "id": 78, "name": "Bundesliga", "logo": "https://media.api-sports.io/football/leagues/78.png" },
						      "country": { "name": "Germany" },
						      "seasons": [
						        { "year": 2026, "start": "2026-08-21", "end": "2027-05-15", "current": true }
						      ]
						    }
						  ]
						}
						""", MediaType.APPLICATION_JSON));

		server.expect(requestTo(BASE + "/fixtures?league=78&season=2026&from=2026-11-25&to=2026-12-16"))
				.andExpect(header("x-apisports-key", "demo-pro-key"))
				.andRespond(withSuccess("""
						{
						  "errors": [],
						  "response": [
						    {
						      "fixture": {
						        "id": 9001,
						        "date": "2026-12-02T19:30:00+00:00",
						        "status": { "short": "2H", "long": "Second Half", "elapsed": 64 }
						      },
						      "league": { "id": 78, "name": "Bundesliga", "season": 2026, "round": "Regular Season - 13" },
						      "teams": {
						        "home": { "id": 157, "name": "Bayern Munich", "logo": "https://media.api-sports.io/football/teams/157.png" },
						        "away": { "id": 165, "name": "Borussia Dortmund", "logo": "https://media.api-sports.io/football/teams/165.png" }
						      },
						      "goals": { "home": 2, "away": 1 },
						      "score": { "halftime": { "home": 1, "away": 1 }, "fulltime": { "home": null, "away": null } }
						    }
						  ]
						}
						""", MediaType.APPLICATION_JSON));

		var comp = client.fetchCompetition("BL1");
		var cachedComp = client.fetchCompetition("BL1");
		assertThat(comp.code()).isEqualTo("BL1");
		assertThat(comp.name()).isEqualTo("Bundesliga");
		assertThat(cachedComp).isEqualTo(comp);

		var matches = client.fetchMatches("BL1");
		assertThat(matches).hasSize(1);
		assertThat(matches.getFirst().status()).isEqualTo(MatchStatus.IN_PLAY);
		assertThat(matches.getFirst().matchday()).isEqualTo(13);
		assertThat(matches.getFirst().minute()).isEqualTo(64);
		assertThat(matches.getFirst().homeScore()).isEqualTo(2);
		assertThat(matches.getFirst().awayScore()).isEqualTo(1);
		assertThat(matches.getFirst().halfTimeHomeScore()).isEqualTo(1);

		server.verify();
	}

	@Test
	void fetchesAllLiveMatchesInSingleCallAndFiltersByTrackedLeagues() {
		RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		ApiFootballClient client = new ApiFootballClient(builder.build(), "demo-pro-key", FIXED_CLOCK);

		server.expect(requestTo(BASE + "/fixtures?live=all"))
				.andExpect(header("x-apisports-key", "demo-pro-key"))
				.andRespond(withSuccess("""
						{
						  "errors": [],
						  "response": [
						    {
						      "fixture": { "id": 1001, "date": "2026-12-02T19:30:00+00:00", "status": { "short": "1H", "elapsed": 32 } },
						      "league": { "id": 39, "name": "Premier League", "season": 2026, "round": "Regular Season - 13" },
						      "teams": {
						        "home": { "id": 50, "name": "Manchester City", "logo": "https://media.api-sports.io/football/teams/50.png" },
						        "away": { "id": 63, "name": "Leeds", "logo": "https://media.api-sports.io/football/teams/63.png" }
						      },
						      "goals": { "home": 1, "away": 0 },
						      "score": { "halftime": { "home": null, "away": null } }
						    },
						    {
						      "fixture": { "id": 2002, "date": "2026-12-02T19:30:00+00:00", "status": { "short": "HT", "elapsed": 45 } },
						      "league": { "id": 999, "name": "Untracked Cup", "season": 2026, "round": "Final" },
						      "teams": {
						        "home": { "id": 1, "name": "Team A", "logo": null },
						        "away": { "id": 2, "name": "Team B", "logo": null }
						      },
						      "goals": { "home": 0, "away": 0 },
						      "score": { "halftime": { "home": 0, "away": 0 } }
						    }
						  ]
						}
						""", MediaType.APPLICATION_JSON));

		var live = client.fetchLiveMatches(List.of("PL", "CHI"));
		assertThat(live).hasSize(1);
		assertThat(live.getFirst().competitionCode()).isEqualTo("PL");
		assertThat(live.getFirst().status()).isEqualTo(MatchStatus.IN_PLAY);
		assertThat(live.getFirst().homeScore()).isEqualTo(1);

		server.verify();
	}

	@Test
	void mapsMultiGroupStandingsReversesFormAndResolvesZones() {
		RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		ApiFootballClient client = new ApiFootballClient(builder.build(), "demo-pro-key", FIXED_CLOCK);

		server.expect(requestTo(BASE + "/leagues?id=253&current=true"))
				.andRespond(withSuccess("""
						{
						  "errors": [],
						  "response": [{
						    "league": { "id": 253, "name": "Major League Soccer", "logo": "https://media.api-sports.io/football/leagues/253.png" },
						    "country": { "name": "USA" },
						    "seasons": [{ "year": 2026, "start": "2026-02-20", "end": "2026-12-06", "current": true }]
						  }]
						}
						""", MediaType.APPLICATION_JSON));

		server.expect(requestTo(BASE + "/standings?league=253&season=2026"))
				.andRespond(withSuccess("""
						{
						  "errors": [],
						  "response": [{
						    "league": {
						      "standings": [
						        [
						          {
						            "rank": 1,
						            "team": { "id": 9568, "name": "Inter Miami", "logo": "https://media.api-sports.io/football/teams/9568.png" },
						            "points": 62,
						            "goalsDiff": 24,
						            "group": "Eastern Conference",
						            "form": "DLWWW",
						            "description": "MLS Cup Playoffs",
						            "all": { "played": 30, "win": 19, "draw": 5, "lose": 6, "goals": { "for": 64, "against": 40 } }
						          }
						        ],
						        [
						          {
						            "rank": 1,
						            "team": { "id": 1616, "name": "LAFC", "logo": "https://media.api-sports.io/football/teams/1616.png" },
						            "points": 58,
						            "goalsDiff": 19,
						            "group": "Western Conference",
						            "form": "WWLDW",
						            "description": "MLS Cup Playoffs",
						            "all": { "played": 30, "win": 17, "draw": 7, "lose": 6, "goals": { "for": 55, "against": 36 } }
						          }
						        ]
						      ]
						    }
						  }]
						}
						""", MediaType.APPLICATION_JSON));

		var standings = client.fetchStandings("MLS");
		assertThat(standings).hasSize(2);
		assertThat(standings.get(0).groupName()).isEqualTo("Conferencia Este");
		assertThat(standings.get(0).groupOrder()).isEqualTo(0);
		// API-Football "DLWWW" (reciente->antiguo) invertido a "W,W,W,L,D" (antiguo->reciente)
		assertThat(standings.get(0).form()).isEqualTo("W,W,W,L,D");
		assertThat(standings.get(0).zoneCode()).isEqualTo(StandingZone.PRIMARY_QUALIFICATION);
		assertThat(standings.get(1).groupName()).isEqualTo("Conferencia Oeste");
		assertThat(standings.get(1).groupOrder()).isEqualTo(1);

		server.verify();
	}

	@Test
	void mapsFullMatchInsightsAndCompetitionLeaders() {
		RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		ApiFootballClient client = new ApiFootballClient(builder.build(), "demo-pro-key", FIXED_CLOCK);

		server.expect(requestTo(BASE + "/fixtures?id=5555"))
				.andRespond(withSuccess("""
						{
						  "errors": [],
						  "response": [{
						    "fixture": {
						      "id": 5555,
						      "referee": "Michael Oliver",
						      "date": "2026-12-02T19:30:00+00:00",
						      "venue": { "name": "Etihad Stadium", "city": "Manchester" },
						      "status": { "short": "FT", "elapsed": 90 }
						    },
						    "league": { "id": 39, "name": "Premier League", "season": 2026, "round": "Regular Season - 13" },
						    "teams": {
						      "home": { "id": 50, "name": "Manchester City", "logo": "https://media.api-sports.io/football/teams/50.png" },
						      "away": { "id": 63, "name": "Leeds", "logo": "https://media.api-sports.io/football/teams/63.png" }
						    },
						    "goals": { "home": 2, "away": 0 },
						    "score": { "halftime": { "home": 1, "away": 0 } },
						    "events": [
						      {
						        "time": { "elapsed": 24, "extra": null },
						        "team": { "id": 50, "name": "Manchester City" },
						        "player": { "id": 1100, "name": "E. Haaland" },
						        "assist": { "id": 629, "name": "K. De Bruyne" },
						        "type": "Goal",
						        "detail": "Normal Goal"
						      },
						      {
						        "time": { "elapsed": 70, "extra": null },
						        "team": { "id": 50, "name": "Manchester City" },
						        "player": { "id": 629, "name": "K. De Bruyne" },
						        "assist": { "id": 631, "name": "P. Foden" },
						        "type": "subst",
						        "detail": "Substitution 1"
						      },
						      {
						        "time": { "elapsed": 81, "extra": 2 },
						        "team": { "id": 63, "name": "Leeds" },
						        "player": { "id": 777, "name": "L. Cooper" },
						        "assist": { "id": null, "name": null },
						        "type": "Var",
						        "detail": "Goal cancelled"
						      }
						    ],
						    "lineups": [
						      {
						        "team": { "id": 50, "name": "Manchester City" },
						        "formation": "4-3-3",
						        "startXI": [{ "player": { "id": 629, "name": "K. De Bruyne", "number": 17, "pos": "M" } }],
						        "substitutes": [{ "player": { "id": 631, "name": "P. Foden", "number": 47, "pos": "M" } }]
						      },
						      {
						        "team": { "id": 63, "name": "Leeds" },
						        "formation": "4-4-2",
						        "startXI": [{ "player": { "id": 777, "name": "L. Cooper", "number": 6, "pos": "D" } }],
						        "substitutes": []
						      }
						    ],
						    "statistics": [
						      {
						        "team": { "id": 50, "name": "Manchester City" },
						        "statistics": [
						          { "type": "Ball Possession", "value": "66%" },
						          { "type": "expected_goals", "value": "2.35" },
						          { "type": "Total Shots", "value": 16 },
						          { "type": "Total passes", "value": 612 },
						          { "type": "Goalkeeper Saves", "value": 2 },
						          { "type": "Fouls", "value": 8 }
						        ]
						      },
						      {
						        "team": { "id": 63, "name": "Leeds" },
						        "statistics": [
						          { "type": "Ball Possession", "value": "34%" },
						          { "type": "expected_goals", "value": "0.65" },
						          { "type": "Total Shots", "value": 6 },
						          { "type": "Total passes", "value": 310 },
						          { "type": "Goalkeeper Saves", "value": 5 },
						          { "type": "Fouls", "value": 14 }
						        ]
						      }
						    ]
						  }]
						}
						""", MediaType.APPLICATION_JSON));

		server.expect(requestTo(BASE + "/fixtures?team=50&last=5&status=FT-AET-PEN"))
				.andRespond(withSuccess("""
						{
						  "errors": [],
						  "response": [{
						    "fixture": { "id": 5550, "date": "2026-11-28T15:00:00+00:00", "status": { "short": "FT" } },
						    "league": { "id": 39, "name": "Premier League", "season": 2026 },
						    "teams": { "home": { "id": 50, "name": "Manchester City" }, "away": { "id": 42, "name": "Arsenal" } },
						    "goals": { "home": 2, "away": 1 }
						  }]
						}
						""", MediaType.APPLICATION_JSON));

		server.expect(requestTo(BASE + "/fixtures?team=63&last=5&status=FT-AET-PEN"))
				.andRespond(withSuccess("""
						{ "errors": [], "response": [] }
						""", MediaType.APPLICATION_JSON));

		var insightsOpt = client.fetchMatchInsights("PL", "5555");
		assertThat(insightsOpt).isPresent();
		var insights = insightsOpt.get();
		assertThat(insights.venueInfo().venueName()).isEqualTo("Etihad Stadium, Manchester");
		assertThat(insights.venueInfo().referee()).isEqualTo("Michael Oliver");
		assertThat(insights.statCategories()).hasSize(4);
		assertThat(insights.statCategories().getFirst().metrics())
				.anySatisfy(m -> {
					assertThat(m.key()).isEqualTo("expectedGoals");
					assertThat(m.homeDisplay()).isEqualTo("2.35");
				});
		assertThat(insights.events()).hasSize(3);
		assertThat(insights.events().get(0).type()).isEqualTo("GOAL");
		assertThat(insights.events().get(2).type()).isEqualTo("VAR");
		assertThat(insights.events().get(2).clock()).isEqualTo("81+2'");
		assertThat(insights.lineups()).hasSize(2);
		assertThat(insights.lineups().get(0).formation()).isEqualTo("4-3-3");
		assertThat(insights.lineups().get(0).starters().getFirst().subbedOut()).isTrue();
		assertThat(insights.lineups().get(0).substitutes().getFirst().subbedIn()).isTrue();
		assertThat(insights.recentForm()).hasSize(1);
		assertThat(insights.recentForm().getFirst().matches().getFirst().result()).isEqualTo("W");

		server.verify();
	}

	@Test
	void rejectsHttp200ErrorPayloadFromApiFootball() {
		RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		ApiFootballClient client = new ApiFootballClient(builder.build(), "bad-key", FIXED_CLOCK);

		server.expect(requestTo(BASE + "/leagues?id=39&current=true"))
				.andRespond(withSuccess("""
						{
						  "errors": { "token": "Error/Missing application key." },
						  "response": []
						}
						""", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client.fetchCompetition("PL"))
				.isInstanceOf(ExternalProviderException.class)
				.hasMessageContaining("Error/Missing application key");

		server.verify();
	}

	@Test
	void distinguishesMissedPenaltyFromPenaltyGoalInTimelineEvents() {
		RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		ApiFootballClient client = new ApiFootballClient(builder.build(), "demo-pro-key", FIXED_CLOCK);

		server.expect(requestTo(BASE + "/fixtures?id=7777"))
				.andRespond(withSuccess("""
						{
						  "errors": [],
						  "response": [{
						    "fixture": {
						      "id": 7777,
						      "date": "2026-12-06T20:00:00+00:00",
						      "status": { "short": "2H", "elapsed": 80 }
						    },
						    "league": { "id": 265, "name": "Primera División", "season": 2026, "round": "Regular Season - 29" },
						    "teams": {
						      "home": { "id": 2320, "name": "Cobresal" },
						      "away": { "id": 2315, "name": "Colo Colo" }
						    },
						    "goals": { "home": 1, "away": 0 },
						    "events": [
						      {
						        "time": { "elapsed": 40, "extra": null },
						        "team": { "id": 2315, "name": "Colo Colo" },
						        "player": { "id": 10, "name": "A. Vidal" },
						        "assist": { "id": null, "name": null },
						        "type": "Goal",
						        "detail": "Missed Penalty"
						      },
						      {
						        "time": { "elapsed": 76, "extra": null },
						        "team": { "id": 2320, "name": "Cobresal" },
						        "player": { "id": 20, "name": "A. Castillo" },
						        "assist": { "id": null, "name": null },
						        "type": "Goal",
						        "detail": "Penalty"
						      }
						    ],
						    "lineups": [],
						    "statistics": []
						  }]
						}
						""", MediaType.APPLICATION_JSON));
		server.expect(requestTo(BASE + "/fixtures?team=2320&last=5&status=FT-AET-PEN"))
				.andRespond(withSuccess("""
						{ "errors": [], "response": [] }
						""", MediaType.APPLICATION_JSON));
		server.expect(requestTo(BASE + "/fixtures?team=2315&last=5&status=FT-AET-PEN"))
				.andRespond(withSuccess("""
						{ "errors": [], "response": [] }
						""", MediaType.APPLICATION_JSON));

		var insights = client.fetchMatchInsights("CHI", "7777").orElseThrow();
		assertThat(insights.events()).hasSize(2);
		assertThat(insights.events().get(0).type()).isEqualTo("MISSED_PENALTY");
		assertThat(insights.events().get(0).detail()).isEqualTo("Missed Penalty");
		assertThat(insights.events().get(1).type()).isEqualTo("PENALTY_GOAL");

		server.verify();
	}
}
