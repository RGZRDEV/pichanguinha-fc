package com.rigozdev.pichanguinha_fc;

import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.rigozdev.pichanguinha_fc.entity.Team;
import com.rigozdev.pichanguinha_fc.repository.TeamRepository;
import com.rigozdev.pichanguinha_fc.service.SyncService;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FavoritesAndJwtResourceServerTest {

	private static final KeyPair AUTH_KEY_PAIR = generateRsaKeyPair();
	private static final KeyPair ROGUE_KEY_PAIR = generateRsaKeyPair();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SyncService syncService;

	@Autowired
	private TeamRepository teamRepository;

	@DynamicPropertySource
	static void registerAuthProperties(DynamicPropertyRegistry registry) {
		String pem = "-----BEGIN PUBLIC KEY-----\n"
				+ Base64.getEncoder().encodeToString(AUTH_KEY_PAIR.getPublic().getEncoded())
				+ "\n-----END PUBLIC KEY-----";
		registry.add("spring.datasource.url", () -> "jdbc:h2:mem:pichanguinha_fav_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1");
		registry.add("app.auth.public-key-pem", () -> pem);
		registry.add("app.auth.issuer", () -> "pichanguinha-auth");
		registry.add("app.auth.audience", () -> "pichanguinha-fc");
	}

	@BeforeEach
	void setUpData() {
		syncService.syncCompetition("PL");
	}

	@Test
	void teamsSearchIsPublicAndFiltersByQuery() throws Exception {
		List<Team> syncedTeams = teamRepository.searchByProvider("simulated-live", null, PageRequest.of(0, 5));
		Team first = syncedTeams.getFirst();

		mockMvc.perform(get("/api/v1/teams").param("q", first.getShortName()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(greaterThan(0))))
				.andExpect(jsonPath("$[*].id", hasItem(first.getId().intValue())));
	}

	@Test
	void favoritesRequireValidRs256Jwt() throws Exception {
		mockMvc.perform(get("/api/v1/me/favorites/teams"))
				.andExpect(status().isUnauthorized());

		String expiredToken = signJwt(
				(RSAPrivateKey) AUTH_KEY_PAIR.getPrivate(),
				UUID.randomUUID(),
				"USER",
				Instant.now().minusSeconds(120)
		);
		mockMvc.perform(get("/api/v1/me/favorites/teams")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
				.andExpect(status().isUnauthorized());

		String wrongKeyToken = signJwt(
				(RSAPrivateKey) ROGUE_KEY_PAIR.getPrivate(),
				UUID.randomUUID(),
				"USER",
				Instant.now().plusSeconds(600)
		);
		mockMvc.perform(get("/api/v1/me/favorites/teams")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + wrongKeyToken))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void userCanAddListRemoveFavoritesAndFetchMatchesIdempotently() throws Exception {
		UUID userId = UUID.randomUUID();
		String userJwt = signJwt(
				(RSAPrivateKey) AUTH_KEY_PAIR.getPrivate(),
				userId,
				"USER",
				Instant.now().plusSeconds(600)
		);

		Team team = teamRepository.searchByProvider("simulated-live", null, PageRequest.of(0, 1)).getFirst();
		int teamId = team.getId().intValue();

		// PUT es idempotente
		mockMvc.perform(put("/api/v1/me/favorites/teams/{teamId}", teamId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userJwt))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id", is(teamId)));

		mockMvc.perform(put("/api/v1/me/favorites/teams/{teamId}", teamId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userJwt))
				.andExpect(status().isOk());

		// GET teams
		mockMvc.perform(get("/api/v1/me/favorites/teams")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userJwt))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].id", is(teamId)));

		// GET matches de los equipos favoritos
		mockMvc.perform(get("/api/v1/me/favorites/matches")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userJwt))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", not(empty())));

		// DELETE quita favorito
		mockMvc.perform(delete("/api/v1/me/favorites/teams/{teamId}", teamId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userJwt))
				.andExpect(status().isNoContent());

		mockMvc.perform(get("/api/v1/me/favorites/teams")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userJwt))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", empty()));

		// Equipo inexistente -> 404
		mockMvc.perform(put("/api/v1/me/favorites/teams/999999")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userJwt))
				.andExpect(status().isNotFound());
	}

	@Test
	void adminEndpointsEnforceRoleFromJwt() throws Exception {
		String userJwt = signJwt(
				(RSAPrivateKey) AUTH_KEY_PAIR.getPrivate(),
				UUID.randomUUID(),
				"USER",
				Instant.now().plusSeconds(600)
		);
		String adminJwt = signJwt(
				(RSAPrivateKey) AUTH_KEY_PAIR.getPrivate(),
				UUID.randomUUID(),
				"ADMIN",
				Instant.now().plusSeconds(600)
		);

		mockMvc.perform(post("/api/v1/admin/simulator/tick")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userJwt))
				.andExpect(status().isForbidden());

		mockMvc.perform(post("/api/v1/admin/simulator/tick")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
				.andExpect(status().isOk());
	}

	private static String signJwt(RSAPrivateKey privateKey, UUID userId, String role, Instant expiresAt) throws Exception {
		JWTClaimsSet claims = new JWTClaimsSet.Builder()
				.issuer("pichanguinha-auth")
				.audience("pichanguinha-fc")
				.subject(userId.toString())
				.jwtID(UUID.randomUUID().toString())
				.issueTime(Date.from(Instant.now()))
				.expirationTime(Date.from(expiresAt))
				.claim("email", "hincha@pichanguinha.cl")
				.claim("username", "hinchafc")
				.claim("role", role)
				.build();

		JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
				.type(JOSEObjectType.JWT)
				.keyID("test-kid")
				.build();

		SignedJWT jwt = new SignedJWT(header, claims);
		jwt.sign(new RSASSASigner(privateKey));
		return jwt.serialize();
	}

	private static KeyPair generateRsaKeyPair() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048);
			return generator.generateKeyPair();
		} catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}
}
