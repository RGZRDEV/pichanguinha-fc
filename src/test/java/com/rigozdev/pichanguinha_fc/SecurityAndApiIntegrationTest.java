package com.rigozdev.pichanguinha_fc;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
				.andExpect(jsonPath("$.provider", is("simulated-live")));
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
				.andExpect(jsonPath("$[0].position", is(1)));

		// 4. Tick del simulador modifica partidos en vivo y guarda inmediatamente en DB
		mockMvc.perform(post("/api/v1/admin/simulator/tick?forceGoal=true")
						.header("X-API-Key", TEST_API_KEY))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.matchesChanged", greaterThan(0)));

		mockMvc.perform(get("/api/v1/matches/live"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(greaterThan(0))));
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
}
