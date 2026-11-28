package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.config.AppProperties;
import com.rigozdev.pichanguinha_fc.dto.LiveEventPayload;
import com.rigozdev.pichanguinha_fc.service.LiveEvents.MatchUpdatedEvent;
import com.rigozdev.pichanguinha_fc.service.LiveEvents.StandingsUpdatedEvent;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class LiveStreamService {

	private static final Logger log = LoggerFactory.getLogger(LiveStreamService.class);
	private static final long SSE_TIMEOUT_MS = 30 * 60 * 1000L; // 30 minutes

	private final List<ClientSubscription> subscribers = new CopyOnWriteArrayList<>();
	private final int maxConnectionsPerIp;

	public LiveStreamService(AppProperties appProperties) {
		this.maxConnectionsPerIp = Math.max(1, appProperties.security().rateLimit().maxSsePerIp());
	}

	public SseEmitter subscribe(String competitionCode, String clientIp) {
		long existingForIp = subscribers.stream().filter(s -> s.clientIp().equals(clientIp)).count();
		if (existingForIp >= maxConnectionsPerIp) {
			throw new IllegalArgumentException("Maximum concurrent live stream connections exceeded for client.");
		}

		String normalizedFilter = (competitionCode == null || competitionCode.isBlank())
				? null
				: competitionCode.trim().toUpperCase();

		SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
		ClientSubscription sub = new ClientSubscription(emitter, normalizedFilter, clientIp);
		subscribers.add(sub);

		Runnable cleanup = () -> subscribers.remove(sub);
		emitter.onCompletion(cleanup);
		emitter.onTimeout(cleanup);
		emitter.onError(ex -> cleanup.run());

		try {
			emitter.send(SseEmitter.event()
					.name("connected")
					.data(new LiveEventPayload("connected", normalizedFilter, Instant.now(), null, null), MediaType.APPLICATION_JSON));
		} catch (IOException ex) {
			cleanup.run();
		}

		return emitter;
	}

	public int activeConnections() {
		return subscribers.size();
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void onMatchUpdated(MatchUpdatedEvent event) {
		LiveEventPayload payload = new LiveEventPayload(
				"match-update",
				event.competitionCode(),
				Instant.now(),
				event.match(),
				null
		);
		broadcast("match-update", event.competitionCode(), payload);
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void onStandingsUpdated(StandingsUpdatedEvent event) {
		LiveEventPayload payload = new LiveEventPayload(
				"standings-update",
				event.competitionCode(),
				Instant.now(),
				null,
				event.standings()
		);
		broadcast("standings-update", event.competitionCode(), payload);
	}

	@Scheduled(fixedRate = 25_000L)
	public void sendHeartbeat() {
		if (subscribers.isEmpty()) {
			return;
		}
		for (ClientSubscription sub : subscribers) {
			try {
				sub.emitter().send(SseEmitter.event().comment("heartbeat"));
			} catch (IOException | IllegalStateException ex) {
				subscribers.remove(sub);
			}
		}
	}

	private void broadcast(String eventName, String competitionCode, LiveEventPayload payload) {
		for (ClientSubscription sub : subscribers) {
			if (sub.competitionFilter() != null && !sub.competitionFilter().equalsIgnoreCase(competitionCode)) {
				continue;
			}
			try {
				sub.emitter().send(SseEmitter.event()
						.name(eventName)
						.data(payload, MediaType.APPLICATION_JSON));
			} catch (IOException | IllegalStateException ex) {
				log.debug("Removing disconnected SSE client ({})", sub.clientIp());
				subscribers.remove(sub);
			}
		}
	}

	private record ClientSubscription(SseEmitter emitter, String competitionFilter, String clientIp) {}
}
