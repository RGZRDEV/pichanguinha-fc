package com.rigozdev.pichanguinha_fc.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.entity.StandingZone;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class EspnFootballClientTest {

	@Test
	void mapsCopaLibertadoresAndLiveMatchStatistics() {
		RestClient.Builder siteBuilder = RestClient.builder()
				.baseUrl("https://site.api.espn.com/apis/site/v2/sports/soccer");
		RestClient.Builder standingsBuilder = RestClient.builder()
				.baseUrl("https://site.api.espn.com/apis/v2/sports/soccer");

		MockRestServiceServer siteServer = MockRestServiceServer.bindTo(siteBuilder).build();
		MockRestServiceServer standingsServer = MockRestServiceServer.bindTo(standingsBuilder).build();

		EspnFootballClient client = new EspnFootballClient(siteBuilder.build(), standingsBuilder.build());

		siteServer.expect(requestTo("https://site.api.espn.com/apis/site/v2/sports/soccer/conmebol.libertadores/scoreboard"))
				.andRespond(withSuccess("""
						{
						  "leagues": [
						    {
						      "id": "783",
						      "name": "CONMEBOL Libertadores",
						      "slug": "conmebol.libertadores",
						      "logos": [{ "href": "https://a.espncdn.com/i/leaguelogos/soccer/500/783.png" }],
						      "season": {
						        "year": 2026,
						        "startDate": "2026-01-01T05:00Z",
						        "endDate": "2027-01-01T04:59Z"
						      }
						    }
						  ],
						  "events": [
						    {
						      "id": "401912519",
						      "date": "2026-11-28T20:00Z",
						      "name": "Estudiantes de La Plata at Palmeiras",
						      "status": {
						        "clock": 3900.0,
						        "displayClock": "65'",
						        "period": 2,
						        "type": { "name": "STATUS_IN_PROGRESS", "state": "in", "completed": false }
						      },
						      "competitions": [
						        {
						          "competitors": [
						            {
						              "homeAway": "home",
						              "score": "2",
						              "team": { "id": "2029", "displayName": "Palmeiras", "shortDisplayName": "Palmeiras", "abbreviation": "PAL", "logo": "https://a.espncdn.com/pal.png" },
						              "statistics": [
						                { "name": "possessionPct", "displayValue": "55.4" },
						                { "name": "totalShots", "displayValue": "14" },
						                { "name": "shotsOnTarget", "displayValue": "6" },
						                { "name": "wonCorners", "displayValue": "7" }
						              ]
						            },
						            {
						              "homeAway": "away",
						              "score": "1",
						              "team": { "id": "2030", "displayName": "Estudiantes de La Plata", "shortDisplayName": "Estudiantes", "abbreviation": "EST", "logo": "https://a.espncdn.com/est.png" },
						              "statistics": [
						                { "name": "possessionPct", "displayValue": "44.6" },
						                { "name": "totalShots", "displayValue": "9" },
						                { "name": "shotsOnTarget", "displayValue": "3" },
						                { "name": "wonCorners", "displayValue": "4" }
						              ]
						            }
						          ]
						        }
						      ]
						    }
						  ]
						}
						""", MediaType.APPLICATION_JSON));

		standingsServer.expect(requestTo("https://site.api.espn.com/apis/v2/sports/soccer/conmebol.libertadores/standings"))
				.andRespond(withSuccess("""
						{
						  "children": [
						    {
						      "name": "Group A",
						      "abbreviation": "Grp A",
						      "standings": {
						        "entries": [
						          {
						            "team": {
						              "id": "2029",
						              "displayName": "Palmeiras",
						              "shortDisplayName": "Palmeiras",
						              "abbreviation": "PAL",
						              "logos": [{ "href": "https://a.espncdn.com/pal.png" }]
						            },
						            "stats": [
						              { "name": "rank", "value": 1.0 },
						              { "name": "gamesPlayed", "value": 6.0 },
						              { "name": "wins", "value": 5.0 },
						              { "name": "ties", "value": 1.0 },
						              { "name": "losses", "value": 0.0 },
						              { "name": "points", "value": 16.0 },
						              { "name": "pointsFor", "value": 14.0 },
						              { "name": "pointsAgainst", "value": 4.0 },
						              { "name": "pointDifferential", "value": 10.0 }
						            ]
						          }
						        ]
						      }
						    }
						  ]
						}
						""", MediaType.APPLICATION_JSON));

		var comp = client.fetchCompetition("CLI");
		assertThat(comp.code()).isEqualTo("CLI");
		assertThat(comp.name()).isEqualTo("CONMEBOL Libertadores");
		assertThat(comp.areaName()).isEqualTo("South America");

		siteServer.reset();
		siteServer.expect(requestTo("https://site.api.espn.com/apis/site/v2/sports/soccer/conmebol.libertadores/scoreboard"))
				.andRespond(withSuccess("""
						{
						  "leagues": [{ "id": "783", "name": "CONMEBOL Libertadores", "slug": "conmebol.libertadores", "season": { "year": 2026 } }],
						  "events": [
						    {
						      "id": "401912519",
						      "date": "2026-11-28T20:00Z",
						      "name": "Estudiantes de La Plata at Palmeiras",
						      "status": { "clock": 3900.0, "displayClock": "65'", "period": 2, "type": { "name": "STATUS_IN_PROGRESS", "state": "in", "completed": false } },
						      "competitions": [
						        {
						          "competitors": [
						            {
						              "homeAway": "home",
						              "score": "2",
						              "team": { "id": "2029", "displayName": "Palmeiras", "shortDisplayName": "Palmeiras", "abbreviation": "PAL" },
						              "statistics": [{ "name": "possessionPct", "displayValue": "55.4" }, { "name": "totalShots", "displayValue": "14" }]
						            },
						            {
						              "homeAway": "away",
						              "score": "1",
						              "team": { "id": "2030", "displayName": "Estudiantes de La Plata", "shortDisplayName": "Estudiantes", "abbreviation": "EST" },
						              "statistics": [{ "name": "possessionPct", "displayValue": "44.6" }, { "name": "totalShots", "displayValue": "9" }]
						            }
						          ]
						        }
						      ]
						    }
						  ]
						}
						""", MediaType.APPLICATION_JSON));

		var liveMatches = client.fetchLiveMatches(List.of("CLI"));
		assertThat(liveMatches).hasSize(1);
		assertThat(liveMatches.getFirst().status()).isEqualTo(MatchStatus.IN_PLAY);
		assertThat(liveMatches.getFirst().minute()).isEqualTo(65);
		assertThat(liveMatches.getFirst().homeScore()).isEqualTo(2);
		assertThat(liveMatches.getFirst().statistics()).hasSize(2);

		var standings = client.fetchStandings("CLI");
		assertThat(standings).hasSize(1);
		assertThat(standings.getFirst().points()).isEqualTo(16);
		assertThat(standings.getFirst().team().shortName()).isEqualTo("Palmeiras");

		siteServer.verify();
		standingsServer.verify();
	}

	@Test
	void mapsChileArgentinaAndMlsAndTruncatesLongTeamAbbreviations() {
		RestClient.Builder siteBuilder = RestClient.builder()
				.baseUrl("https://site.api.espn.com/apis/site/v2/sports/soccer");
		RestClient.Builder standingsBuilder = RestClient.builder()
				.baseUrl("https://site.api.espn.com/apis/v2/sports/soccer");

		MockRestServiceServer siteServer = MockRestServiceServer.bindTo(siteBuilder).build();
		MockRestServiceServer standingsServer = MockRestServiceServer.bindTo(standingsBuilder).build();

		EspnFootballClient client = new EspnFootballClient(siteBuilder.build(), standingsBuilder.build());

		siteServer.expect(requestTo("https://site.api.espn.com/apis/site/v2/sports/soccer/chi.1/scoreboard"))
				.andRespond(withSuccess("""
						{
						  "leagues": [{ "id": "640", "name": "Chilean Primera División", "slug": "chi.1", "season": { "year": 2026 } }],
						  "events": []
						}
						""", MediaType.APPLICATION_JSON));
		siteServer.expect(requestTo("https://site.api.espn.com/apis/site/v2/sports/soccer/arg.1/scoreboard"))
				.andRespond(withSuccess("""
						{
						  "leagues": [{ "id": "745", "name": "Argentine Liga Profesional de Fútbol", "slug": "arg.1", "season": { "year": 2026 } }],
						  "events": []
						}
						""", MediaType.APPLICATION_JSON));
		siteServer.expect(requestTo("https://site.api.espn.com/apis/site/v2/sports/soccer/usa.1/scoreboard"))
				.andRespond(withSuccess("""
						{
						  "leagues": [{ "id": "770", "name": "MLS", "slug": "usa.1", "season": { "year": 2026 } }],
						  "events": []
						}
						""", MediaType.APPLICATION_JSON));

		standingsServer.expect(requestTo("https://site.api.espn.com/apis/v2/sports/soccer/chi.1/standings"))
				.andRespond(withSuccess("""
						{
						  "children": [
						    {
						      "name": "2026",
						      "abbreviation": "2026",
						      "standings": {
						        "entries": [
						          {
						            "team": {
						              "id": "9001",
						              "displayName": "Universidad de Concepción",
						              "shortDisplayName": "U. Concepción",
						              "abbreviation": "UDECONCEPCION",
						              "logos": [{ "href": "https://a.espncdn.com/udec.png" }]
						            },
						            "stats": [
						              { "name": "rank", "value": 1.0 },
						              { "name": "gamesPlayed", "value": 10.0 },
						              { "name": "wins", "value": 7.0 },
						              { "name": "ties", "value": 2.0 },
						              { "name": "losses", "value": 1.0 },
						              { "name": "points", "value": 23.0 },
						              { "name": "pointsFor", "value": 18.0 },
						              { "name": "pointsAgainst", "value": 8.0 },
						              { "name": "pointDifferential", "value": 10.0 }
						            ]
						          }
						        ]
						      }
						    }
						  ]
						}
						""", MediaType.APPLICATION_JSON));

		var chi = client.fetchCompetition("CHI");
		assertThat(chi.code()).isEqualTo("CHI");
		assertThat(chi.areaName()).isEqualTo("Chile");

		var arg = client.fetchCompetition("ARG");
		assertThat(arg.code()).isEqualTo("ARG");
		assertThat(arg.areaName()).isEqualTo("Argentina");

		var mls = client.fetchCompetition("MLS");
		assertThat(mls.code()).isEqualTo("MLS");
		assertThat(mls.areaName()).isEqualTo("United States");

		var chiStandings = client.fetchStandings("CHI");
		assertThat(chiStandings).hasSize(1);
		assertThat(chiStandings.getFirst().team().tla()).isEqualTo("UDECONCEPC");
		assertThat(chiStandings.getFirst().team().tla()).hasSize(10);

		siteServer.verify();
		standingsServer.verify();
	}

	@Test
	void sortsMultiGroupStandingsByRealRankAndMapsZones() {
		RestClient.Builder siteBuilder = RestClient.builder()
				.baseUrl("https://site.api.espn.com/apis/site/v2/sports/soccer");
		RestClient.Builder standingsBuilder = RestClient.builder()
				.baseUrl("https://site.api.espn.com/apis/v2/sports/soccer");

		MockRestServiceServer siteServer = MockRestServiceServer.bindTo(siteBuilder).build();
		MockRestServiceServer standingsServer = MockRestServiceServer.bindTo(standingsBuilder).build();

		EspnFootballClient client = new EspnFootballClient(siteBuilder.build(), standingsBuilder.build());

		standingsServer.expect(requestTo("https://site.api.espn.com/apis/v2/sports/soccer/arg.1/standings"))
				.andRespond(withSuccess("""
						{
						  "children": [
						    {
						      "name": "Group A",
						      "abbreviation": "Group A",
						      "standings": {
						        "entries": [
						          {
						            "team": { "id": "11", "displayName": "Boca Juniors", "shortDisplayName": "Boca", "abbreviation": "BOC" },
						            "stats": [
						              { "name": "rank", "value": 9.0 },
						              { "name": "gamesPlayed", "value": 16.0 },
						              { "name": "wins", "value": 5.0 },
						              { "name": "ties", "value": 5.0 },
						              { "name": "losses", "value": 6.0 },
						              { "name": "points", "value": 20.0 },
						              { "name": "pointsFor", "value": 18.0 },
						              { "name": "pointsAgainst", "value": 19.0 },
						              { "name": "pointDifferential", "value": -1.0 },
						              { "name": "overall", "displayValue": "5-5-6" }
						            ]
						          },
						          {
						            "team": { "id": "10", "displayName": "Rosario Central", "shortDisplayName": "Rosario", "abbreviation": "ROS" },
						            "stats": [
						              { "name": "rank", "value": 1.0 },
						              { "name": "gamesPlayed", "value": 16.0 },
						              { "name": "wins", "value": 11.0 },
						              { "name": "ties", "value": 3.0 },
						              { "name": "losses", "value": 2.0 },
						              { "name": "points", "value": 36.0 },
						              { "name": "pointsFor", "value": 28.0 },
						              { "name": "pointsAgainst", "value": 10.0 },
						              { "name": "pointDifferential", "value": 18.0 },
						              { "name": "overall", "displayValue": "11-3-2" }
						            ]
						          }
						        ]
						      }
						    },
						    {
						      "name": "Group B",
						      "abbreviation": "Group B",
						      "standings": {
						        "entries": [
						          {
						            "team": { "id": "20", "displayName": "River Plate", "shortDisplayName": "River", "abbreviation": "RIV" },
						            "stats": [
						              { "name": "rank", "value": 1.0 },
						              { "name": "gamesPlayed", "value": 16.0 },
						              { "name": "wins", "value": 10.0 },
						              { "name": "ties", "value": 4.0 },
						              { "name": "losses", "value": 2.0 },
						              { "name": "points", "value": 34.0 },
						              { "name": "pointsFor", "value": 26.0 },
						              { "name": "pointsAgainst", "value": 11.0 },
						              { "name": "pointDifferential", "value": 15.0 }
						            ]
						          }
						        ]
						      }
						    }
						  ]
						}
						""", MediaType.APPLICATION_JSON));

		var standings = client.fetchStandings("ARG");

		assertThat(standings).hasSize(3);
		// Group A sorted by real rank (1 before 9), not ESPN's alphabetical input order
		assertThat(standings.get(0).team().shortName()).isEqualTo("Rosario");
		assertThat(standings.get(0).position()).isEqualTo(1);
		assertThat(standings.get(0).groupName()).isEqualTo("Zona A");
		assertThat(standings.get(0).groupOrder()).isEqualTo(0);
		assertThat(standings.get(0).zoneCode()).isEqualTo(StandingZone.PRIMARY_QUALIFICATION);
		assertThat(standings.get(0).zoneLabel()).isEqualTo("Playoffs (Octavos de final)");

		assertThat(standings.get(1).team().shortName()).isEqualTo("Boca");
		assertThat(standings.get(1).position()).isEqualTo(9);
		assertThat(standings.get(1).zoneCode()).isNull();

		// Group B keeps real rank 1 and groupOrder 1, form is null (not "Group B" or "10-4-2")
		assertThat(standings.get(2).team().shortName()).isEqualTo("River");
		assertThat(standings.get(2).position()).isEqualTo(1);
		assertThat(standings.get(2).groupName()).isEqualTo("Zona B");
		assertThat(standings.get(2).groupOrder()).isEqualTo(1);
		assertThat(standings.get(2).form()).isNull();

		siteServer.verify();
		standingsServer.verify();
	}

	@Test
	void computesPureLeagueOnlyLastFiveFormFromFinishedSeasonMatchesWithTtlCaching() {
		RestClient.Builder siteBuilder = RestClient.builder()
				.baseUrl("https://site.api.espn.com/apis/site/v2/sports/soccer");
		RestClient.Builder standingsBuilder = RestClient.builder()
				.baseUrl("https://site.api.espn.com/apis/v2/sports/soccer");

		MockRestServiceServer siteServer = MockRestServiceServer.bindTo(siteBuilder).build();
		MockRestServiceServer standingsServer = MockRestServiceServer.bindTo(standingsBuilder).build();

		EspnFootballClient client = new EspnFootballClient(siteBuilder.build(), standingsBuilder.build(), true);
		int year = LocalDate.now(ZoneOffset.UTC).getYear();

		String standingsJson = """
				{
				  "children": [
				    {
				      "name": "2026-27 English Premier League",
				      "abbreviation": "2026-2027",
				      "standings": {
				        "entries": [
				          {
				            "team": { "id": "359", "displayName": "Arsenal", "shortDisplayName": "Arsenal", "abbreviation": "ARS" },
				            "stats": [
				              { "name": "rank", "value": 1.0 },
				              { "name": "gamesPlayed", "value": 12.0 },
				              { "name": "wins", "value": 9.0 },
				              { "name": "ties", "value": 2.0 },
				              { "name": "losses", "value": 1.0 },
				              { "name": "points", "value": 29.0 },
				              { "name": "pointsFor", "value": 19.0 },
				              { "name": "pointsAgainst", "value": 9.0 },
				              { "name": "pointDifferential", "value": 10.0 }
				            ],
				            "note": { "description": "Champions League", "color": "#81D6AC" }
				          }
				        ]
				      }
				    }
				  ]
				}
				""";

		// First standings fetch computes pure league-only last-5 form from finished matches inside current season
		standingsServer.expect(requestTo("https://site.api.espn.com/apis/v2/sports/soccer/eng.1/standings"))
				.andRespond(withSuccess(standingsJson, MediaType.APPLICATION_JSON));
		siteServer.expect(requestTo("https://site.api.espn.com/apis/site/v2/sports/soccer/eng.1/scoreboard?dates=" + year + "&limit=500"))
				.andRespond(withSuccess("""
						{
						  "leagues": [
						    { "id": "23", "name": "English Premier League", "season": { "year": 2026, "startDate": "2026-08-01T00:00Z", "endDate": "2027-06-01T00:00Z" } }
						  ],
						  "events": [
						    {
						      "id": "old-season",
						      "date": "2026-05-10T14:00Z",
						      "status": { "type": { "state": "post" } },
						      "competitions": [{ "competitors": [
						        { "homeAway": "home", "score": "0", "form": "LLLLL", "team": { "id": "359" } },
						        { "homeAway": "away", "score": "3", "team": { "id": "999" } }
						      ]}]
						    },
						    {
						      "id": "m1",
						      "date": "2026-10-18T14:00Z",
						      "status": { "type": { "state": "post" } },
						      "competitions": [{ "competitors": [
						        { "homeAway": "home", "score": "2", "form": "DDDWW", "team": { "id": "359" } },
						        { "homeAway": "away", "score": "0", "team": { "id": "101" } }
						      ]}]
						    },
						    {
						      "id": "m2",
						      "date": "2026-10-25T14:00Z",
						      "status": { "type": { "state": "post" } },
						      "competitions": [{ "competitors": [
						        { "homeAway": "away", "score": "1", "form": "DDDWW", "team": { "id": "359" } },
						        { "homeAway": "home", "score": "0", "team": { "id": "102" } }
						      ]}]
						    },
						    {
						      "id": "m3",
						      "date": "2026-11-01T14:00Z",
						      "status": { "type": { "state": "post" } },
						      "competitions": [{ "competitors": [
						        { "homeAway": "home", "score": "3", "form": "DDDWW", "team": { "id": "359" } },
						        { "homeAway": "away", "score": "1", "team": { "id": "103" } }
						      ]}]
						    },
						    {
						      "id": "m4",
						      "date": "2026-11-22T14:00Z",
						      "status": { "type": { "state": "post" } },
						      "competitions": [{ "competitors": [
						        { "homeAway": "home", "score": "1", "form": "DDDWW", "team": { "id": "359" } },
						        { "homeAway": "away", "score": "1", "team": { "id": "104" } }
						      ]}]
						    },
						    {
						      "id": "m5",
						      "date": "2026-11-29T14:00Z",
						      "status": { "type": { "state": "post" } },
						      "competitions": [{ "competitors": [
						        { "homeAway": "away", "score": "0", "form": "DDDWW", "team": { "id": "359" } },
						        { "homeAway": "home", "score": "0", "team": { "id": "105" } }
						      ]}]
						    },
						    {
						      "id": "future",
						      "date": "2026-12-05T14:00Z",
						      "status": { "type": { "state": "pre" } },
						      "competitions": [{ "competitors": [
						        { "homeAway": "home", "score": "0", "team": { "id": "359" } },
						        { "homeAway": "away", "score": "0", "team": { "id": "106" } }
						      ]}]
						    }
						  ]
						}
						""", MediaType.APPLICATION_JSON));

		// Second standings fetch uses TTL cache and does NOT call seasonal scoreboard again
		standingsServer.expect(requestTo("https://site.api.espn.com/apis/v2/sports/soccer/eng.1/standings"))
				.andRespond(withSuccess(standingsJson, MediaType.APPLICATION_JSON));

		var first = client.fetchStandings("PL");
		assertThat(first).hasSize(1);
		// Ignores ESPN mixed-competition "DDDWW" and computes exact league matches: W, W, W, D, D
		assertThat(first.getFirst().form()).isEqualTo("W,W,W,D,D");
		assertThat(first.getFirst().zoneCode()).isEqualTo(StandingZone.PRIMARY_QUALIFICATION);

		var second = client.fetchStandings("PL");
		assertThat(second).hasSize(1);
		assertThat(second.getFirst().form()).isEqualTo("W,W,W,D,D");

		siteServer.verify();
		standingsServer.verify();
	}

	@Test
	void parsesMatchSummaryInsightsAndCompetitionLeaders() {
		RestClient.Builder siteBuilder = RestClient.builder()
				.baseUrl("https://site.api.espn.com/apis/site/v2/sports/soccer");
		RestClient.Builder standingsBuilder = RestClient.builder()
				.baseUrl("https://site.api.espn.com/apis/v2/sports/soccer");

		MockRestServiceServer siteServer = MockRestServiceServer.bindTo(siteBuilder).build();
		EspnFootballClient client = new EspnFootballClient(siteBuilder.build(), standingsBuilder.build(), false);

		siteServer.expect(requestTo("https://site.api.espn.com/apis/site/v2/sports/soccer/eng.1/summary?event=401878753"))
				.andRespond(withSuccess("""
						{
						  "gameInfo": {
						    "venue": { "fullName": "Emirates Stadium" },
						    "attendance": 60243,
						    "officials": [{ "displayName": "Michael Oliver" }]
						  },
						  "boxscore": {
						    "teams": [
						      {
						        "homeAway": "home",
						        "team": { "id": "359", "displayName": "Arsenal" },
						        "statistics": [
						          { "name": "possessionPct", "displayValue": "55.8" },
						          { "name": "totalShots", "displayValue": "13" },
						          { "name": "shotsOnTarget", "displayValue": "5" },
						          { "name": "accuratePasses", "displayValue": "392" },
						          { "name": "totalPasses", "displayValue": "462" },
						          { "name": "saves", "displayValue": "4" },
						          { "name": "foulsCommitted", "displayValue": "18" },
						          { "name": "yellowCards", "displayValue": "4" },
						          { "name": "redCards", "displayValue": "0" }
						        ]
						      },
						      {
						        "homeAway": "away",
						        "team": { "id": "382", "displayName": "Manchester City" },
						        "statistics": [
						          { "name": "possessionPct", "displayValue": "44.2" },
						          { "name": "totalShots", "displayValue": "9" },
						          { "name": "shotsOnTarget", "displayValue": "4" },
						          { "name": "accuratePasses", "displayValue": "310" },
						          { "name": "totalPasses", "displayValue": "380" },
						          { "name": "saves", "displayValue": "3" },
						          { "name": "foulsCommitted", "displayValue": "12" },
						          { "name": "yellowCards", "displayValue": "2" },
						          { "name": "redCards", "displayValue": "0" }
						        ]
						      }
						    ]
						  },
						  "keyEvents": [
						    {
						      "type": { "text": "Goal" },
						      "clock": { "displayValue": "34'" },
						      "period": { "number": 1 },
						      "team": { "id": "382" },
						      "scoringPlay": true,
						      "participants": [
						        { "athlete": { "displayName": "Erling Haaland" } },
						        { "athlete": { "displayName": "Josko Gvardiol" } }
						      ]
						    },
						    {
						      "type": { "text": "Yellow Card" },
						      "clock": { "displayValue": "41'" },
						      "period": { "number": 1 },
						      "team": { "id": "359" },
						      "yellowCard": true,
						      "participants": [{ "athlete": { "displayName": "Mikel Merino" } }]
						    }
						  ],
						  "rosters": [
						    {
						      "homeAway": "home",
						      "formation": "4-2-3-1",
						      "team": { "id": "359", "shortDisplayName": "Arsenal" },
						      "roster": [
						        { "athlete": { "displayName": "David Raya" }, "jersey": "1", "starter": true, "position": { "abbreviation": "G" }, "formationPlace": 1, "subbedIn": false, "subbedOut": false },
						        { "athlete": { "displayName": "Eberechi Eze" }, "jersey": "10", "starter": false, "position": { "abbreviation": "M" }, "subbedIn": true, "subbedOut": false }
						      ]
						    }
						  ],
						  "lastFiveGames": [
						    {
						      "team": { "id": "359", "shortDisplayName": "Arsenal" },
						      "events": [
						        { "score": "1-0", "homeTeamScore": "0", "awayTeamScore": "1", "gameResult": "L", "atVs": "vs", "leagueAbbreviation": "Premier League", "opponent": { "shortDisplayName": "Liverpool", "abbreviation": "LIV" } }
						      ]
						    }
						  ]
						}
						""", MediaType.APPLICATION_JSON));

		siteServer.expect(requestTo("https://site.api.espn.com/apis/site/v2/sports/soccer/eng.1/statistics"))
				.andRespond(withSuccess("""
						{
						  "stats": [
						    {
						      "name": "goalsLeaders",
						      "displayName": "Goals",
						      "leaders": [
						        {
						          "value": 9.0,
						          "athlete": {
						            "displayName": "Erling Haaland",
						            "team": { "shortDisplayName": "Man City", "logos": [{ "href": "https://a.espncdn.com/i/teamlogos/soccer/500/382.png" }] },
						            "statistics": [
						              { "name": "appearances", "value": 11.0 },
						              { "name": "totalGoals", "value": 9.0 },
						              { "name": "goalAssists", "value": 1.0 }
						            ]
						          }
						        }
						      ]
						    },
						    {
						      "name": "assistsLeaders",
						      "displayName": "Assists",
						      "leaders": [
						        {
						          "value": 5.0,
						          "athlete": {
						            "displayName": "Declan Rice",
						            "team": { "shortDisplayName": "Arsenal", "logos": [{ "href": "https://a.espncdn.com/i/teamlogos/soccer/500/359.png" }] },
						            "statistics": [
						              { "name": "appearances", "value": 11.0 },
						              { "name": "totalGoals", "value": 2.0 },
						              { "name": "goalAssists", "value": 5.0 }
						            ]
						          }
						        }
						      ]
						    }
						  ]
						}
						""", MediaType.APPLICATION_JSON));

		var insightsOpt = client.fetchMatchInsights("PL", "401878753");
		assertThat(insightsOpt).isPresent();
		var insights = insightsOpt.get();
		assertThat(insights.venueInfo().venueName()).isEqualTo("Emirates Stadium");
		assertThat(insights.venueInfo().attendance()).isEqualTo(60243);
		assertThat(insights.venueInfo().referee()).isEqualTo("Michael Oliver");
		assertThat(insights.statCategories()).hasSize(4);
		assertThat(insights.events()).hasSize(2);
		assertThat(insights.events().getFirst().type()).isEqualTo("GOAL");
		assertThat(insights.events().getFirst().side()).isEqualTo("away");
		assertThat(insights.events().getFirst().primaryPlayer()).isEqualTo("Erling Haaland");
		assertThat(insights.events().getFirst().secondaryPlayer()).isEqualTo("Josko Gvardiol");
		assertThat(insights.lineups()).hasSize(1);
		assertThat(insights.lineups().getFirst().formation()).isEqualTo("4-2-3-1");
		assertThat(insights.lineups().getFirst().starters()).hasSize(1);
		assertThat(insights.lineups().getFirst().substitutes()).hasSize(1);
		assertThat(insights.recentForm()).hasSize(1);
		assertThat(insights.recentForm().getFirst().matches().getFirst().score()).isEqualTo("0-1");
		assertThat(insights.recentForm().getFirst().matches().getFirst().competition()).isEqualTo("Premier League");

		var leadersOpt = client.fetchCompetitionLeaders("PL");
		assertThat(leadersOpt).isPresent();
		assertThat(leadersOpt.get().topScorers()).hasSize(1);
		assertThat(leadersOpt.get().topScorers().getFirst().playerName()).isEqualTo("Erling Haaland");
		assertThat(leadersOpt.get().topScorers().getFirst().value()).isEqualTo(9);
		assertThat(leadersOpt.get().topAssists()).hasSize(1);
		assertThat(leadersOpt.get().topAssists().getFirst().playerName()).isEqualTo("Declan Rice");
		assertThat(leadersOpt.get().topAssists().getFirst().value()).isEqualTo(5);

		siteServer.verify();
	}
}
