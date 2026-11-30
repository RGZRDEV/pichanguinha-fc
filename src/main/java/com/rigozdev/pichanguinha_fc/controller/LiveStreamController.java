package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.service.LiveStreamService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/stream")
@Tag(name = "Live Stream (SSE)", description = "Suscripción Server-Sent Events para recibir marcadores y tablas en tiempo real")
public class LiveStreamController {

	private final LiveStreamService liveStreamService;

	public LiveStreamController(LiveStreamService liveStreamService) {
		this.liveStreamService = liveStreamService;
	}

	@GetMapping(value = "/matches", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	@Operation(
			summary = "Suscribirse al stream SSE de marcadores",
			description = "Abre un flujo `text/event-stream` que emite eventos `connected`, `match-update`, `standings-update` y heartbeats cada 25 segundos."
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Stream SSE establecido"),
			@ApiResponse(responseCode = "400", description = "Límite máximo de conexiones SSE concurrentes alcanzado para esta IP"),
			@ApiResponse(responseCode = "429", description = "Rate limit excedido")
	})
	public SseEmitter streamMatches(
			@Parameter(description = "Código de competición opcional para filtrar eventos SSE (si se omite, recibe todas las ligas)", example = "PL")
			@RequestParam(required = false) String competition,
			HttpServletRequest request,
			HttpServletResponse response
	) {
		response.setHeader("Cache-Control", "no-cache, no-transform");
		response.setHeader("X-Accel-Buffering", "no");

		// server.forward-headers-strategy=framework resolves trusted proxy headers into remoteAddr safely.
		String remoteAddr = request.getRemoteAddr();
		String clientIp = (remoteAddr != null && !remoteAddr.isBlank()) ? remoteAddr.trim() : "unknown";
		return liveStreamService.subscribe(competition, clientIp);
	}
}
