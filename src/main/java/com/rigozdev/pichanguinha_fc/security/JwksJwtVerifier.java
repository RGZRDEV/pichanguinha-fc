package com.rigozdev.pichanguinha_fc.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.rigozdev.pichanguinha_fc.config.AppProperties;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Verificador stateless de tokens RS256 emitidos por pichanguinha-auth.
 * Carga de forma perezosa el JWK Set desde JWKS (sin bloquear el arranque si Auth está apagado),
 * con caché en memoria, recarga automática ante rotación de kid y respaldo opcional por PEM estático.
 */
@Component
public class JwksJwtVerifier {

	private static final Logger log = LoggerFactory.getLogger(JwksJwtVerifier.class);
	private static final long CLOCK_SKEW_SECONDS = 30L;
	private static final Set<String> ALLOWED_ROLES = Set.of("USER", "ADMIN");

	private final String jwksUrl;
	private final String issuer;
	private final String audience;
	private final RSAPublicKey staticPublicKey;
	private final Duration cacheTtl;
	private final RestClient restClient;
	private final Clock clock;

	private volatile CachedJwkSet cachedSet;
	private final Object refreshLock = new Object();

	@Autowired
	public JwksJwtVerifier(AppProperties appProperties) {
		this(appProperties, buildDefaultRestClient(), Clock.systemUTC());
	}

	JwksJwtVerifier(AppProperties appProperties, RestClient restClient, Clock clock) {
		var auth = appProperties != null ? appProperties.auth() : null;
		this.jwksUrl = auth != null && auth.jwksUrl() != null ? auth.jwksUrl().trim() : "";
		this.issuer = auth != null && auth.issuer() != null && !auth.issuer().isBlank()
				? auth.issuer().trim()
				: "pichanguinha-auth";
		this.audience = auth != null && auth.audience() != null && !auth.audience().isBlank()
				? auth.audience().trim()
				: "pichanguinha-fc";
		String pem = auth != null && auth.publicKeyPem() != null ? auth.publicKeyPem().trim() : "";
		this.staticPublicKey = pem.isEmpty() ? null : parsePublicKeyPem(pem);
		long cacheMins = auth != null && auth.jwksCacheMinutes() > 0 ? auth.jwksCacheMinutes() : 10L;
		this.cacheTtl = Duration.ofMinutes(cacheMins);
		this.restClient = restClient;
		this.clock = clock;
	}

	public Optional<AuthPrincipal> verify(String token) {
		if (token == null || token.isBlank()) {
			return Optional.empty();
		}
		try {
			SignedJWT jwt = SignedJWT.parse(token.trim());
			if (!JWSAlgorithm.RS256.equals(jwt.getHeader().getAlgorithm())) {
				return Optional.empty();
			}

			RSAPublicKey publicKey = resolveVerificationKey(jwt.getHeader().getKeyID());
			if (publicKey == null || !jwt.verify(new RSASSAVerifier(publicKey))) {
				return Optional.empty();
			}

			JWTClaimsSet claims = jwt.getJWTClaimsSet();
			if (!issuer.equals(claims.getIssuer())) {
				return Optional.empty();
			}
			List<String> audiences = claims.getAudience();
			if (audiences != null && !audiences.isEmpty() && !audiences.contains(audience)) {
				return Optional.empty();
			}

			Date exp = claims.getExpirationTime();
			if (exp == null) {
				return Optional.empty();
			}
			Instant now = clock.instant();
			if (exp.toInstant().plusSeconds(CLOCK_SKEW_SECONDS).isBefore(now)) {
				return Optional.empty();
			}

			UUID userId = UUID.fromString(claims.getSubject());
			String email = claims.getStringClaim("email");
			String username = claims.getStringClaim("username");
			String role = claims.getStringClaim("role");
			if (role == null || !ALLOWED_ROLES.contains(role)) {
				return Optional.empty();
			}
			return Optional.of(new AuthPrincipal(userId, email, username, role));
		} catch (Exception ex) {
			log.debug("Bearer JWT verification failed: {}", ex.getMessage());
			return Optional.empty();
		}
	}

	private RSAPublicKey resolveVerificationKey(String keyId) {
		if (staticPublicKey != null) {
			return staticPublicKey;
		}
		if (jwksUrl.isEmpty()) {
			return null;
		}

		JWKSet current = getOrFetchJwkSet(false);
		RSAPublicKey match = findRsaKey(current, keyId);
		if (match != null) {
			return match;
		}

		// Force one JWKS reload in case auth rotated keys while cachedSet was still valid
		JWKSet refreshed = getOrFetchJwkSet(true);
		return findRsaKey(refreshed, keyId);
	}

	private JWKSet getOrFetchJwkSet(boolean forceRefresh) {
		Instant now = clock.instant();
		CachedJwkSet snapshot = this.cachedSet;
		if (!forceRefresh && snapshot != null && now.isBefore(snapshot.fetchedAt().plus(cacheTtl))) {
			return snapshot.jwkSet();
		}

		synchronized (refreshLock) {
			snapshot = this.cachedSet;
			now = clock.instant();
			if (!forceRefresh && snapshot != null && now.isBefore(snapshot.fetchedAt().plus(cacheTtl))) {
				return snapshot.jwkSet();
			}
			try {
				String body = restClient.get()
						.uri(jwksUrl)
						.retrieve()
						.body(String.class);
				if (body == null || body.isBlank()) {
					return snapshot != null ? snapshot.jwkSet() : null;
				}
				JWKSet parsed = JWKSet.parse(body);
				this.cachedSet = new CachedJwkSet(parsed, now);
				return parsed;
			} catch (Exception ex) {
				log.warn("Could not fetch JWKS from {}: {}", jwksUrl, ex.getMessage());
				return snapshot != null ? snapshot.jwkSet() : null;
			}
		}
	}

	private static RSAPublicKey findRsaKey(JWKSet jwkSet, String keyId) {
		if (jwkSet == null || jwkSet.getKeys().isEmpty()) {
			return null;
		}
		try {
			if (keyId != null && !keyId.isBlank()) {
				JWK byId = jwkSet.getKeyByKeyId(keyId);
				if (byId instanceof RSAKey rsaKey) {
					return rsaKey.toRSAPublicKey();
				}
				return null;
			}
			for (JWK jwk : jwkSet.getKeys()) {
				if (jwk instanceof RSAKey rsaKey) {
					return rsaKey.toRSAPublicKey();
				}
			}
		} catch (Exception ex) {
			log.debug("Failed converting JWK to RSAPublicKey: {}", ex.getMessage());
		}
		return null;
	}

	private static RSAPublicKey parsePublicKeyPem(String pem) {
		try {
			String normalized = pem.replace("\\n", "\n")
					.replace("-----BEGIN PUBLIC KEY-----", "")
					.replace("-----END PUBLIC KEY-----", "")
					.replaceAll("\\s+", "");
			byte[] der = Base64.getDecoder().decode(normalized);
			return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
		} catch (Exception ex) {
			throw new IllegalStateException("Invalid app.auth.public-key-pem configuration", ex);
		}
	}

	private static RestClient buildDefaultRestClient() {
		var requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Duration.ofSeconds(3));
		requestFactory.setReadTimeout(Duration.ofSeconds(5));
		return RestClient.builder()
				.requestFactory(requestFactory)
				.build();
	}

	private record CachedJwkSet(JWKSet jwkSet, Instant fetchedAt) {}
}
