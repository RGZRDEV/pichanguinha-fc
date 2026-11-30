package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.config.AppProperties;
import com.rigozdev.pichanguinha_fc.dto.LiveEventPayload;
import com.rigozdev.pichanguinha_fc.service.LiveEvents.MatchUpdatedEvent;
import com.rigozdev.pichanguinha_fc.service.LiveEvents.StandingsUpdatedEvent;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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
	private static final int BROADCAST_QUEUE_CAPACITY = 512;

	private final List<ClientSubscription> subscribers = new CopyOnWriteArrayList<>();
	private final int maxConnectionsPerIp;
	private final Executor broadcastExecutor;
	private final boolean ownsExecutor;

	@Autowired
	public LiveStreamService(AppProperties appProperties) {
		this(appProperties, createDefaultBroadcastExecutor(), true);
	}

	LiveStreamService(AppProperties appProperties, Executor broadcastExecutor) {
		this(appProperties, broadcastExecutor, false);
	}

	private LiveStreamService(AppProperties appProperties, Executor broadcastExecutor, boolean ownsExecutor) {
		this.maxConnectionsPerIp = Math.max(1, appProperties.security().rateLimit().maxSsePerIp());
		this.broadcastExecutor = broadcastExecutor;
		this.ownsExecutor = ownsExecutor;
	}

	private static ExecutorService createDefaultBroadcastExecutor() {
		AtomicInteger threadCounter = new AtomicInteger(1);
		return new ThreadPoolExecutor(
				2,
				4,
				60L,
				TimeUnit.SECONDS,
				new LinkedBlockingQueue<>(BROADCAST_QUEUE_CAPACITY),
				runnable -> {
					Thread t = new Thread(runnable, "sse-broadcast-" + threadCounter.getAndIncrement());
					t.setDaemon(true);
					return t;
				},
				new ThreadPoolExecutor.AbortPolicy()
		);
	}

	@PreDestroy
	void shutdown() {
		for (ClientSubscription sub : subscribers) {
			subscribers.remove(sub);
			try {
				sub.emitter().complete();
			} catch (Exception ignored) {
				// Emitter ya cerrado
			}
		}
		if (ownsExecutor && broadcastExecutor instanceof ExecutorService executorService) {
			executorService.shutdownNow();
		}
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
			synchronized (sub) {
				emitter.send(SseEmitter.event()
						.name("connected")
						.data(new LiveEventPayload("connected", normalizedFilter, Instant.now(), null, null), MediaType.APPLICATION_JSON));
			}
		} catch (IOException | IllegalStateException ex) {
			closeFailedSubscription(sub, ex);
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
			dispatchAsync(() -> {
				if (!subscribers.contains(sub)) {
					return;
				}
				try {
					synchronized (sub) {
						sub.emitter().send(SseEmitter.event().comment("heartbeat"));
					}
				} catch (IOException | IllegalStateException ex) {
					closeFailedSubscription(sub, ex);
				}
			});
		}
	}

	private void broadcast(String eventName, String competitionCode, LiveEventPayload payload) {
		if (subscribers.isEmpty()) {
			return;
		}
		for (ClientSubscription sub : subscribers) {
			if (sub.competitionFilter() != null && !sub.competitionFilter().equalsIgnoreCase(competitionCode)) {
				continue;
			}
			dispatchAsync(() -> {
				if (!subscribers.contains(sub)) {
					return;
				}
				try {
					synchronized (sub) {
						sub.emitter().send(SseEmitter.event()
								.name(eventName)
								.data(payload, MediaType.APPLICATION_JSON));
					}
				} catch (IOException | IllegalStateException ex) {
					closeFailedSubscription(sub, ex);
				}
			});
		}
	}

	private void dispatchAsync(Runnable task) {
		try {
			broadcastExecutor.execute(task);
		} catch (RejectedExecutionException ex) {
			log.warn("SSE broadcast queue saturated; dropping non-critical SSE frame: {}", ex.getMessage());
		}
	}

	private void closeFailedSubscription(ClientSubscription sub, Throwable cause) {
		log.debug("Closing and removing disconnected SSE client ({}): {}", sub.clientIp(), cause.getMessage());
		subscribers.remove(sub);
		try {
			synchronized (sub) {
				sub.emitter().completeWithError(cause);
			}
		} catch (Exception ignored) {
			// El emitter ya había sido completado o cerrado por el contenedor servlet.
		}
	}

	private record ClientSubscription(SseEmitter emitter, String competitionFilter, String clientIp) {}
}
