package com.rigozdev.pichanguinha_fc.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
		Security security,
		Provider provider,
		Auth auth,
		Media media
) {
	@ConstructorBinding
	public AppProperties {}

	public AppProperties(Security security, Provider provider, Auth auth) {
		this(security, provider, auth, defaultMedia());
	}

	private static Media defaultMedia() {
		return new Media(new Media.YouTube("", "https://www.googleapis.com/youtube/v3", true));
	}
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

	public record Media(
			YouTube youtube
	) {
		public record YouTube(
				String apiKey,
				String baseUrl,
				boolean enabled
		) {}
	}
}
