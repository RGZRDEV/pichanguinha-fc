package com.rigozdev.pichanguinha_fc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "Resumen de una operación administrativa de sincronización o avance del simulador.")
public record SyncSummaryResponse(
		@Schema(description = "Nombre del proveedor deportivo activo (`api-football`, `espn`, `football-data` o `simulated`).", example = "api-football")
		String provider,
		@Schema(description = "Código de la competición sincronizada (o `ALL` si fue barrido en vivo global).", example = "CHI")
		String competitionCode,
		@Schema(description = "Cantidad total de partidos insertados o actualizados en PostgreSQL.", example = "16")
		int matchesUpserted,
		@Schema(description = "Cantidad de partidos que tuvieron cambios reales de marcador/estado y dispararon evento SSE.", example = "2")
		int matchesChanged,
		@Schema(description = "Indica cuántas tablas de posiciones cambiaron y fueron propagadas por SSE.", example = "1")
		int standingsChanged,
		@Schema(description = "Fecha y hora UTC de finalización de la sincronización.", example = "2026-12-08T22:18:00Z")
		Instant syncedAt
) {}
