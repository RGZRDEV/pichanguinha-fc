package com.rigozdev.pichanguinha_fc.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
		Security security,
		Provider provider,
		Auth auth
) {
	public record Security(
			String adminApiKey,
			List<String> corsAllowedOrigins,
			RateLimit rateLimit
	) {
		public record RateLimit(
				int requestsPerMinute,
				int maxSsePerIp
		) {}
	}

	public record Provider(
			String mode,
			List<String> trackedCompetitions,
			FootballData footballData,
			ApiFootball apiFootball,
			Polling polling
	) {
		public record FootballData(
				String baseUrl,
				String apiKey
		) {}

		public record ApiFootball(
				String baseUrl,
				String apiKey
		) {}

		public record Polling(
				boolean enabled,
				long liveIntervalMs,
				long idleIntervalMs
		) {}
	}

	public record Auth(
			String jwksUrl,
			String issuer,
			String audience,
			String publicKeyPem,
			long jwksCacheMinutes
	) {}
}
