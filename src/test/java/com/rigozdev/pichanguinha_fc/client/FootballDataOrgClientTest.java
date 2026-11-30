package com.rigozdev.pichanguinha_fc.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class FootballDataOrgClientTest {

	@Test
	void fetchesAndMapsCompetitionAndMatchesCorrectly() {
		RestClient.Builder builder = RestClient.builder().baseUrl("https://api.football-data.org/v4");
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		FootballDataOrgClient client = new FootballDataOrgClient(builder.build(), "demo-token-123");

		server.expect(requestTo("https://api.football-data.org/v4/competitions/PL"))
				.andExpect(header("X-Auth-Token", "demo-token-123"))
				.andRespond(withSuccess("""
						{
						  "id": 2021,
						  "code": "PL",
						  "name": "Premier League",
						  "emblem": "https://crests.football-data.org/PL.png",
						  "area": { "name": "England" },
						  "currentSeason": {
						    "id": 2287,
						    "startDate": "2026-08-15",
						    "endDate": "2027-05-23",
						    "currentMatchday": 14
						  }
						}
						""", MediaType.APPLICATION_JSON));

		server.expect(requestTo("https://api.football-data.org/v4/competitions/PL/matches"))
				.andExpect(header("X-Auth-Token", "demo-token-123"))
				.andRespond(withSuccess("""
						{
						  "matches": [
						    {
						      "id": 5001,
						      "competition": { "id": 2021, "code": "PL", "name": "Premier League" },
						      "season": { "id": 2287, "startDate": "2026-08-15", "endDate": "2027-05-23", "currentMatchday": 14 },
						      "utcDate": "2026-11-28T15:00:00Z",
						      "status": "IN_PLAY",
						      "minute": 67,
						      "matchday": 14,
						      "homeTeam": { "id": 57, "name": "Arsenal FC", "shortName": "Arsenal", "tla": "ARS", "crest": "https://crests.football-data.org/57.png" },
						      "awayTeam": { "id": 64, "name": "Liverpool FC", "shortName": "Liverpool", "tla": "LIV", "crest": "https://crests.football-data.org/64.png" },
						      "score": {
						        "fullTime": { "home": 2, "away": 1 },
						        "halfTime": { "home": 1, "away": 1 }
						      }
						    }
						  ]
						}
						""", MediaType.APPLICATION_JSON));

		var comp = client.fetchCompetition("PL");
		assertThat(comp.code()).isEqualTo("PL");
		assertThat(comp.name()).isEqualTo("Premier League");
		assertThat(comp.currentSeason().currentMatchday()).isEqualTo(14);

		var matches = client.fetchMatches("PL");
		assertThat(matches).hasSize(1);
		assertThat(matches.getFirst().status()).isEqualTo(MatchStatus.IN_PLAY);
		assertThat(matches.getFirst().homeScore()).isEqualTo(2);
		assertThat(matches.getFirst().awayScore()).isEqualTo(1);
		assertThat(matches.getFirst().minute()).isEqualTo(67);

		server.verify();
	}

	@Test
	void fetchesSingleMatchByExternalIdForLiveReconciliation() {
		RestClient.Builder builder = RestClient.builder().baseUrl("https://api.football-data.org/v4");
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		FootballDataOrgClient client = new FootballDataOrgClient(builder.build(), "demo-token-123");

		server.expect(requestTo("https://api.football-data.org/v4/matches/5001"))
				.andExpect(header("X-Auth-Token", "demo-token-123"))
				.andRespond(withSuccess("""
						{
						  "id": 5001,
						  "competition": { "id": 2021, "code": "PL", "name": "Premier League" },
						  "season": { "id": 2287, "startDate": "2026-08-15", "endDate": "2027-05-23", "currentMatchday": 14 },
						  "utcDate": "2026-11-28T15:00:00Z",
						  "status": "FINISHED",
						  "minute": 90,
						  "matchday": 14,
						  "homeTeam": { "id": 57, "name": "Arsenal FC", "shortName": "Arsenal", "tla": "ARS", "crest": "https://crests.football-data.org/57.png" },
						  "awayTeam": { "id": 64, "name": "Liverpool FC", "shortName": "Liverpool", "tla": "LIV", "crest": "https://crests.football-data.org/64.png" },
						  "score": {
						    "fullTime": { "home": 3, "away": 1 },
						    "halfTime": { "home": 1, "away": 1 }
						  }
						}
						""", MediaType.APPLICATION_JSON));

		var refreshed = client.fetchMatch("5001");
		assertThat(refreshed).isPresent();
		assertThat(refreshed.get().status()).isEqualTo(MatchStatus.FINISHED);
		assertThat(refreshed.get().homeScore()).isEqualTo(3);
		assertThat(refreshed.get().awayScore()).isEqualTo(1);

		server.verify();
	}
}
