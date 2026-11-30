package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.client.ProviderRegistry;
import com.rigozdev.pichanguinha_fc.config.AppProperties;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class AdaptivePollingScheduler {

	private static final Logger log = LoggerFactory.getLogger(AdaptivePollingScheduler.class);
	private static final List<MatchStatus> LIVE_STATUSES = List.of(MatchStatus.IN_PLAY, MatchStatus.PAUSED);

	private final AppProperties appProperties;
	private final MatchRepository matchRepository;
	private final SyncService syncService;
	private final ProviderRegistry providerRegistry;
	private final Clock clock;

	private volatile Instant lastPollAt = Instant.EPOCH;

	@Autowired
	public AdaptivePollingScheduler(
			AppProperties appProperties,
			MatchRepository matchRepository,
			SyncService syncService,
			ProviderRegistry providerRegistry
	) {
		this(appProperties, matchRepository, syncService, providerRegistry, Clock.systemUTC());
	}

	AdaptivePollingScheduler(
			AppProperties appProperties,
			MatchRepository matchRepository,
			SyncService syncService,
			ProviderRegistry providerRegistry,
			Clock clock
	) {
		this.appProperties = appProperties;
		this.matchRepository = matchRepository;
		this.syncService = syncService;
		this.providerRegistry = providerRegistry;
		this.clock = clock;
	}

	@Scheduled(fixedDelay = 5_000L, initialDelay = 8_000L)
	public void pollIfDue() {
		var polling = appProperties.provider().polling();
		if (!polling.enabled()) {
			return;
		}

		boolean hasLiveMatches = matchRepository.countByStatusIn(LIVE_STATUSES) > 0;
		long targetIntervalMs = hasLiveMatches ? polling.liveIntervalMs() : polling.idleIntervalMs();
		Instant now = clock.instant();
		long elapsedMs = now.toEpochMilli() - lastPollAt.toEpochMilli();

		if (elapsedMs < targetIntervalMs) {
			return;
		}

		lastPollAt = now;
		try {
			if (hasLiveMatches) {
				if (providerRegistry.isSimulatedMode()) {
					syncService.triggerSimulatorTick(false);
				} else {
					var summary = syncService.syncLiveMatches();
					if (summary.matchesUpserted() == 0 && matchRepository.countByStatusIn(LIVE_STATUSES) > 0) {
						log.info("Live feed returned 0 matches while DB still tracks live matches; running full competition reconciliation.");
						syncAllTrackedCompetitions();
					}
				}
			} else {
				syncAllTrackedCompetitions();
			}
		} catch (Exception ex) {
			log.warn("Adaptive polling cycle failed: {}", ex.getMessage());
		}
	}

	private void syncAllTrackedCompetitions() {
		List<String> codes = appProperties.provider().trackedCompetitions();
		if (codes == null) {
			return;
		}
		for (String code : codes) {
			try {
				syncService.syncCompetition(code);
			} catch (Exception ex) {
				log.warn("Adaptive polling sync failed for {}: {}", code, ex.getMessage());
			}
		}
	}
}
