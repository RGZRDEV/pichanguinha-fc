package com.rigozdev.pichanguinha_fc.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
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
}
