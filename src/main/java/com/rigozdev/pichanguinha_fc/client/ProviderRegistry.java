package com.rigozdev.pichanguinha_fc.client;

import com.rigozdev.pichanguinha_fc.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class ProviderRegistry {

	private static final Logger log = LoggerFactory.getLogger(ProviderRegistry.class);

	private final ApiFootballClient apiFootballClient;
	private final EspnFootballClient espnFootballClient;
	private final FootballDataOrgClient footballDataOrgClient;
	private final SimulatedLiveProvider simulatedLiveProvider;
	private final AppProperties appProperties;

	public ProviderRegistry(
			ApiFootballClient apiFootballClient,
			EspnFootballClient espnFootballClient,
			FootballDataOrgClient footballDataOrgClient,
			SimulatedLiveProvider simulatedLiveProvider,
			AppProperties appProperties
	) {
		this.apiFootballClient = apiFootballClient;
		this.espnFootballClient = espnFootballClient;
		this.footballDataOrgClient = footballDataOrgClient;
		this.simulatedLiveProvider = simulatedLiveProvider;
		this.appProperties = appProperties;
	}

	public FootballDataProvider activeProvider() {
		String mode = appProperties.provider().mode();
		if ("api-football".equalsIgnoreCase(mode)) {
			if (apiFootballClient.hasApiKey()) {
				return apiFootballClient;
			}
			log.warn("app.provider.mode=api-football but API_FOOTBALL_API_KEY is empty; falling back to simulated provider.");
			return simulatedLiveProvider;
		}
		if ("espn".equalsIgnoreCase(mode)) {
			return espnFootballClient;
		}
		if ("football-data".equalsIgnoreCase(mode)) {
			if (footballDataOrgClient.hasApiKey()) {
				return footballDataOrgClient;
			}
			log.warn("app.provider.mode=football-data but FOOTBALL_DATA_API_KEY is empty; falling back to simulated provider.");
		}
		return simulatedLiveProvider;
	}

	public boolean isSimulatedMode() {
		return activeProvider() == simulatedLiveProvider;
	}

	public SimulatedLiveProvider simulatedProvider() {
		return simulatedLiveProvider;
	}
}
