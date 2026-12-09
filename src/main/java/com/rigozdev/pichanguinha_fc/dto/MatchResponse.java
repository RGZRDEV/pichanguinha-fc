package com.rigozdev.pichanguinha_fc.dto;

import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

@Schema(description = "Representación completa de un partido para tarjetas, agenda, pantalla en vivo y stream SSE.")
public record MatchResponse(
		@Schema(description = "Identificador interno único del partido.", example = "1024")
		Long id,
		@Schema(description = "Código de la liga a la que pertenece el encuentro.", example = "PL")
		String competitionCode,
		@Schema(description = "Nombre legible de la competición.", example = "Premier League")
		String competitionName,
		@Schema(description = "Jornada o fase del torneo.", example = "15", nullable = true)
		Integer matchday,
		@Schema(description = "Estado del partido (`SCHEDULED`, `TIMED`, `IN_PLAY`, `PAUSED`, `FINISHED`, `POSTPONED`, `CANCELLED`).", example = "IN_PLAY")
		MatchStatus status,
		@Schema(description = "Minuto de juego actual cuando el partido está en curso.", example = "67", nullable = true)
		Integer minute,
		@Schema(description = "Club que juega como local.")
		TeamResponse homeTeam,
		@Schema(description = "Club que juega como visitante.")
		TeamResponse awayTeam,
		@Schema(description = "Goles del equipo local (`null` si aún no comienza).", example = "2", nullable = true)
		Integer homeScore,
		@Schema(description = "Goles del equipo visitante (`null` si aún no comienza).", example = "1", nullable = true)
		Integer awayScore,
		@Schema(description = "Goles del local al descanso.", example = "1", nullable = true)
		Integer halfTimeHomeScore,
		@Schema(description = "Goles del visitante al descanso.", example = "0", nullable = true)
		Integer halfTimeAwayScore,
		@Schema(description = "Fecha y hora programada de inicio en formato UTC.", example = "2026-12-08T20:00:00Z")
		Instant utcDate,
		@Schema(description = "Última sincronización con el proveedor deportivo en UTC.", example = "2026-12-08T21:22:00Z")
		Instant lastSyncedAt,
		@Schema(description = "Estadísticas básicas acumuladas por equipo (posesión, remates, tarjetas) cuando están disponibles.")
		List<MatchStatisticResponse> statistics
) {}
