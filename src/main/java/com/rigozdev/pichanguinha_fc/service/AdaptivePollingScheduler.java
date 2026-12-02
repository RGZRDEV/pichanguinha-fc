package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.client.ProviderRegistry;
import com.rigozdev.pichanguinha_fc.config.AppProperties;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import java.time.Clock;
import java.time.Duration;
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
	private static final List<MatchStatus> UPCOMING_STATUSES = List.of(MatchStatus.SCHEDULED, MatchStatus.TIMED);
	private static final long KICKOFF_WATCH_INTERVAL_MS = 60_000L;
	private static final Duration KICKOFF_LOOKBACK = Duration.ofHours(3);
	private static final Duration KICKOFF_LOOKAHEAD = Duration.ofMinutes(10);

	private final AppProperties appProperties;
	private final MatchRepository matchRepository;
	private final SyncService syncService;
	private final ProviderRegistry providerRegistry;
	private final Clock clock;

	private volatile Instant lastPollAt = Instant.EPOCH;
	private volatile Instant lastFullSyncAt = Instant.EPOCH;
	private volatile Instant lastSuccessfulPollAt;
	private volatile String lastPollMode = "INITIALIZING";
	private volatile String lastPollError;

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

		String activeProvider = providerRegistry.activeProvider().providerName();
		Instant now = clock.instant();
		boolean hasLiveMatches = matchRepository.countByProviderAndStatusIn(activeProvider, LIVE_STATUSES) > 0;
		boolean hasKickoffWatch = !hasLiveMatches && matchRepository.existsByProviderAndStatusInAndUtcDateBetween(
				activeProvider,
				UPCOMING_STATUSES,
				now.minus(KICKOFF_LOOKBACK),
				now.plus(KICKOFF_LOOKAHEAD)
		);

		long targetIntervalMs;
		String mode;
		if (hasLiveMatches) {
			targetIntervalMs = polling.liveIntervalMs();
			mode = "LIVE";
		} else if (hasKickoffWatch) {
			targetIntervalMs = Math.min(polling.idleIntervalMs(), Math.max(polling.liveIntervalMs(), KICKOFF_WATCH_INTERVAL_MS));
			mode = "KICKOFF_WATCH";
		} else {
			targetIntervalMs = polling.idleIntervalMs();
			mode = "IDLE";
		}

		long elapsedMs = now.toEpochMilli() - lastPollAt.toEpochMilli();
		if (elapsedMs < targetIntervalMs) {
			return;
		}

		lastPollAt = now;
		lastPollMode = mode;
		try {
			if (hasLiveMatches) {
				if (providerRegistry.isSimulatedMode()) {
					syncService.triggerSimulatorTick(false);
				} else {
					var summary = syncService.syncLiveMatches();
					if (summary.matchesUpserted() == 0
							&& matchRepository.countByProviderAndStatusIn(activeProvider, LIVE_STATUSES) > 0) {
						log.info("Live feed returned 0 matches while DB still tracks live matches; running full competition reconciliation.");
						syncAllTrackedCompetitions();
					}
				}
				lastSuccessfulPollAt = clock.instant();
				lastPollError = null;
			} else if (hasKickoffWatch) {
				if (providerRegistry.isSimulatedMode()) {
					syncService.triggerSimulatorTick(false);
					lastSuccessfulPollAt = clock.instant();
					lastPollError = null;
				} else {
					syncService.syncLiveMatches();
					lastSuccessfulPollAt = clock.instant();
					lastPollError = null;
					long sinceFullSyncMs = now.toEpochMilli() - lastFullSyncAt.toEpochMilli();
					if (!Instant.EPOCH.equals(lastFullSyncAt) && sinceFullSyncMs >= polling.idleIntervalMs()) {
						syncAllTrackedCompetitions();
					}
				}
			} else {
				syncAllTrackedCompetitions();
			}
		} catch (Exception ex) {
			String summary = summarizeError(ex);
			lastPollError = summary;
			log.warn("Adaptive polling cycle ({}) failed: {}", mode, summary);
		}
	}

	public PollingStatus getStatus() {
		boolean enabled = appProperties.provider().polling().enabled();
		Instant recordedPollAt = Instant.EPOCH.equals(lastPollAt) ? null : lastPollAt;
		return new PollingStatus(
				enabled,
				lastPollMode,
				recordedPollAt,
				lastSuccessfulPollAt,
				lastPollError
		);
	}

	private void syncAllTrackedCompetitions() {
		lastFullSyncAt = clock.instant();
		List<String> codes = appProperties.provider().trackedCompetitions();
		if (codes == null || codes.isEmpty()) {
			return;
		}
		int successes = 0;
		String firstError = null;
		for (String code : codes) {
			try {
				syncService.syncCompetition(code);
				successes++;
			} catch (Exception ex) {
				String summary = summarizeError(ex);
				if (firstError == null) {
					firstError = code + ": " + summary;
				}
				log.warn("Adaptive polling sync failed for {}: {}", code, summary);
			}
		}
		if (successes > 0) {
			lastSuccessfulPollAt = clock.instant();
		}
		lastPollError = firstError;
	}

	private static String summarizeError(Throwable ex) {
		String msg = ex.getMessage();
		if (msg == null || msg.isBlank()) {
			return ex.getClass().getSimpleName();
		}
		String singleLine = msg.replaceAll("\\s+", " ").trim();
		return singleLine.length() <= 180 ? singleLine : singleLine.substring(0, 180) + "...";
	}

	public record PollingStatus(
			boolean enabled,
			String mode,
			Instant lastPollAt,
			Instant lastSuccessfulPollAt,
			String lastError
	) {}
}
