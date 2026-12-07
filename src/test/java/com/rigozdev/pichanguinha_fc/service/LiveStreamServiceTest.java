package com.rigozdev.pichanguinha_fc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rigozdev.pichanguinha_fc.config.AppProperties;
import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.dto.TeamResponse;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.service.LiveEvents.MatchUpdatedEvent;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class LiveStreamServiceTest {

	private static AppProperties propsWithMaxSse(int maxSsePerIp) {
		return new AppProperties(
				new AppProperties.Security("key", List.of("http://localhost:5173"),
						new AppProperties.Security.RateLimit(120, maxSsePerIp)),
				new AppProperties.Provider("simulated", List.of("PL"),
						new AppProperties.Provider.FootballData("https://example.test", ""),
						new AppProperties.Provider.ApiFootball("https://v3.football.api-sports.io", ""),
						new AppProperties.Provider.Polling(false, 15_000, 900_000)),
				null
		);
	}

	private static MatchResponse sampleMatch(String compCode) {
		TeamResponse home = new TeamResponse(1L, "Arsenal", "Arsenal", "ARS", null);
		TeamResponse away = new TeamResponse(2L, "Liverpool", "Liverpool", "LIV", null);
		Instant now = Instant.now();
		return new MatchResponse(10L, compCode, "Premier League", 14, MatchStatus.IN_PLAY, 65,
				home, away, 2, 1, 1, 1, now, now, List.of());
	}

	@Test
	void dispatchesBroadcastAsynchronouslyAndRespectsCompetitionFilter() {
		List<Runnable> queuedTasks = new ArrayList<>();
		Executor capturingExecutor = queuedTasks::add;

		LiveStreamService service = new LiveStreamService(propsWithMaxSse(5), capturingExecutor);
		service.subscribe("PL", "127.0.0.1");
		service.subscribe("CHI", "127.0.0.1");
		service.subscribe(null, "127.0.0.2");
		assertThat(service.activeConnections()).isEqualTo(3);

		service.onMatchUpdated(new MatchUpdatedEvent("PL", sampleMatch("PL")));

		// Solo deben encolarse los suscriptores de "PL" y los globales (null), nunca "CHI".
		assertThat(queuedTasks).hasSize(2);
		queuedTasks.forEach(Runnable::run);
		assertThat(service.activeConnections()).isEqualTo(3);
	}

	@Test
	void removesAndClosesFailedEmitterOnBroadcastAndHeartbeatFailure() {
		AtomicInteger asyncRuns = new AtomicInteger();
		Executor inlineExecutor = r -> {
			asyncRuns.incrementAndGet();
			r.run();
		};
		LiveStreamService service = new LiveStreamService(propsWithMaxSse(5), inlineExecutor);
		SseEmitter emitter = service.subscribe("PL", "10.0.0.1");
		assertThat(service.activeConnections()).isEqualTo(1);

		// Cerrar el emitter fuera del contenedor servlet provoca IllegalStateException en el próximo send()
		emitter.complete();
		service.onMatchUpdated(new MatchUpdatedEvent("PL", sampleMatch("PL")));

		assertThat(asyncRuns.get()).isEqualTo(1);
		assertThat(service.activeConnections()).isEqualTo(0);

		// También verificar que sendHeartbeat() limpia y cierra emitters fallidos
		SseEmitter heartbeatEmitter = service.subscribe("PL", "10.0.0.2");
		assertThat(service.activeConnections()).isEqualTo(1);
		heartbeatEmitter.completeWithError(new IOException("broken pipe"));
		service.sendHeartbeat();

		assertThat(service.activeConnections()).isEqualTo(0);
	}

	@Test
	void enforcesMaxConcurrentConnectionsPerIp() {
		LiveStreamService service = new LiveStreamService(propsWithMaxSse(2), Runnable::run);
		service.subscribe("PL", "192.168.1.10");
		service.subscribe("CHI", "192.168.1.10");

		assertThatThrownBy(() -> service.subscribe("ARG", "192.168.1.10"))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Maximum concurrent live stream connections");
	}
}
