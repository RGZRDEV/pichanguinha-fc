package com.rigozdev.pichanguinha_fc;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityAndApiIntegrationTest {

	private static final String TEST_API_KEY = "test-secret-api-key";

	@Autowired
	private MockMvc mockMvc;

	@Test
	void healthEndpointIsPublic() throws Exception {
		mockMvc.perform(get("/api/v1/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status", is("UP")))
				.andExpect(jsonPath("$.version", notNullValue()))
				.andExpect(jsonPath("$.provider", is("simulated-live")))
				.andExpect(jsonPath("$.polling.enabled", is(false)))
				.andExpect(jsonPath("$.polling.mode", notNullValue()));
	}

	@Test
	void adminEndpointsRejectMissingOrInvalidApiKey() throws Exception {
		mockMvc.perform(post("/api/v1/admin/sync/competitions/PL"))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(post("/api/v1/admin/sync/competitions/PL")
						.header("X-API-Key", "wrong-key"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void syncIsIdempotentAndSimulatorUpdatesDatabaseImmediately() throws Exception {
		// 1. Primera sincronización crea registros en DB
		mockMvc.perform(post("/api/v1/admin/sync/competitions/PL")
						.header("X-API-Key", TEST_API_KEY))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.competitionCode", is("PL")))
				.andExpect(jsonPath("$.matchesUpserted", greaterThan(0)))
				.andExpect(jsonPath("$.matchesChanged", greaterThan(0)));

		// 2. Segunda sincronización sin cambios debe ser idempotente (0 cambios)
		mockMvc.perform(post("/api/v1/admin/sync/competitions/PL")
						.header("X-API-Key", TEST_API_KEY))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.matchesChanged", is(0)))
				.andExpect(jsonPath("$.standingsChanged", is(0)));

		// 3. Endpoints públicos devuelven datos estructurados desde la DB
		mockMvc.perform(get("/api/v1/competitions"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].code", is("PL")));

		mockMvc.perform(get("/api/v1/competitions/PL/matches"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(4)));

		mockMvc.perform(get("/api/v1/competitions/PL/standings"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(8)))
				.andExpect(jsonPath("$[0].position", is(1)))
				.andExpect(jsonPath("$[0].zoneCode", is("PRIMARY_QUALIFICATION")))
				.andExpect(jsonPath("$[0].zoneLabel", is("Champions League")))
				.andExpect(jsonPath("$[4].zoneCode", is("SECONDARY_QUALIFICATION")))
				.andExpect(jsonPath("$[4].zoneLabel", is("Europa League")));

		// 4. Tick del simulador modifica partidos en vivo y guarda inmediatamente en DB
		mockMvc.perform(post("/api/v1/admin/simulator/tick?forceGoal=true")
						.header("X-API-Key", TEST_API_KEY))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.matchesChanged", greaterThan(0)));

		mockMvc.perform(get("/api/v1/matches/live"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(greaterThan(0))));

		// 5. Nuevos endpoints de Match Center y Líderes de liga
		mockMvc.perform(get("/api/v1/competitions/PL/leaders"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.competitionCode", is("PL")))
				.andExpect(jsonPath("$.topScorers", hasSize(greaterThan(0))))
				.andExpect(jsonPath("$.topAssists", hasSize(greaterThan(0))));

		String matchesJson = mockMvc.perform(get("/api/v1/competitions/PL/matches"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
		String firstMatchId = matchesJson.replaceAll("(?s).*?\"id\":(\\d+).*", "$1");

		mockMvc.perform(get("/api/v1/matches/" + firstMatchId + "/details"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.venueInfo.venueName", is("Estadio Simulado Arena")))
				.andExpect(jsonPath("$.statCategories", hasSize(greaterThan(0))))
				.andExpect(jsonPath("$.events", hasSize(greaterThan(0))))
				.andExpect(jsonPath("$.lineups", hasSize(2)))
				.andExpect(jsonPath("$.recentForm", hasSize(2)));
	}

	@Test
	void corsAllowsConfiguredReactOriginAndRejectsOthers() throws Exception {
		mockMvc.perform(options("/api/v1/competitions")
						.header("Origin", "http://localhost:5173")
						.header("Access-Control-Request-Method", "GET"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));

		mockMvc.perform(options("/api/v1/competitions")
						.header("Origin", "https://malicious.example.com")
						.header("Access-Control-Request-Method", "GET"))
				.andExpect(status().isForbidden());
	}

	@Test
	void sseEndpointDisablesProxyBuffering() throws Exception {
		mockMvc.perform(get("/api/v1/stream/matches"))
				.andExpect(status().isOk())
				.andExpect(header().string("X-Accel-Buffering", "no"))
				.andExpect(header().string("Cache-Control", "no-cache, no-transform"));
	}

	@Test
	void openApiDocsAndSwaggerUiAreAccessible() throws Exception {
		mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.info.title", is("Pichanguinha FC API")))
				.andExpect(jsonPath("$.info.version", notNullValue()))
				.andExpect(jsonPath("$.components.securitySchemes.ApiKeyAuth.name", is("X-API-Key")))
				.andExpect(jsonPath("$.components.securitySchemes.BearerAuth.scheme", is("bearer")))
				.andExpect(jsonPath("$.paths['/api/v1/health']", notNullValue()))
				.andExpect(jsonPath("$.paths['/api/v1/teams']", notNullValue()))
				.andExpect(jsonPath("$.paths['/api/v1/me/favorites/teams']", notNullValue()));

		mockMvc.perform(get("/swagger-ui/index.html"))
				.andExpect(status().isOk());
	}

	@Test
	void globalExceptionHandlerReturnsRfc7807ProblemDetails() throws Exception {
		mockMvc.perform(get("/api/v1/competitions/INVALID!CODE/matches"))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status", is(400)));

		mockMvc.perform(get("/api/v1/matches/not-a-number"))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status", is(400)));

		mockMvc.perform(get("/api/v1/matches/999999"))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status", is(404)))
				.andExpect(jsonPath("$.title", is("Resource Not Found")));

		mockMvc.perform(get("/api/v1/competitions/PL/non-existent-subpath"))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status", is(404)))
				.andExpect(jsonPath("$.title", is("Not Found")));
	}
}
