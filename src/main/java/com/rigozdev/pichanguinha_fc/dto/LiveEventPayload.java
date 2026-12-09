package com.rigozdev.pichanguinha_fc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

@Schema(description = "Estructura JSON emitida dentro de cada evento en tiempo real del stream SSE (`/api/v1/stream/matches`).")
public record LiveEventPayload(
		@Schema(description = "Tipo de evento SSE emitido (`match-update` o `standings-update`).", example = "match-update")
		String eventType,
		@Schema(description = "Código de la liga asociada al cambio.", example = "PL")
		String competitionCode,
		@Schema(description = "Marca de tiempo UTC de emisión del evento.", example = "2026-12-08T22:19:00Z")
		Instant timestamp,
		@Schema(description = "Partido actualizado cuando el evento es `match-update`.", nullable = true)
		MatchResponse match,
		@Schema(description = "Tabla de posiciones actualizada cuando el evento es `standings-update`.", nullable = true)
		List<StandingResponse> standings
) {}
