package com.rigozdev.pichanguinha_fc.dto;

import com.rigozdev.pichanguinha_fc.entity.StandingZone;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "Fila de la tabla de posiciones de una competición (soporta grupos/conferencias y zonas de clasificación).")
public record StandingResponse(
		@Schema(description = "Posición actual del club en la tabla o grupo (1 = puntero).", example = "1")
		int position,
		@Schema(description = "Nombre del grupo o conferencia cuando la liga usa múltiples tablas (ej. `Group A`, `Eastern Conference`).", example = "Regular Season", nullable = true)
		String groupName,
		@Schema(description = "Orden numérico para mostrar múltiples grupos en el frontend.", example = "0")
		int groupOrder,
		@Schema(description = "Datos básicos del club (ID, nombre, escudo).")
		TeamResponse team,
		@Schema(description = "Partidos jugados (PJ).", example = "14")
		int playedGames,
		@Schema(description = "Partidos ganados (PG).", example = "10")
		int won,
		@Schema(description = "Partidos empatados (PE).", example = "2")
		int draw,
		@Schema(description = "Partidos perdidos (PP).", example = "2")
		int lost,
		@Schema(description = "Puntos acumulados (PTS).", example = "32")
		int points,
		@Schema(description = "Goles a favor (GF).", example = "29")
		int goalsFor,
		@Schema(description = "Goles en contra (GC).", example = "11")
		int goalsAgainst,
		@Schema(description = "Diferencia de goles (DG = GF - GC).", example = "18")
		int goalDifference,
		@Schema(description = "Últimos 5 resultados en formato compacto (`W` victoria, `D` empate, `L` derrota).", example = "WWDWW", nullable = true)
		String form,
		@Schema(description = "Código semántico de zona de clasificación o descenso para colorear la barra lateral en la UI.", example = "CHAMPIONS_LEAGUE", nullable = true)
		StandingZone zoneCode,
		@Schema(description = "Etiqueta legible de la zona (ej. `Copa Libertadores`, `Descenso`).", example = "Fase de Grupos Libertadores", nullable = true)
		String zoneLabel,
		@Schema(description = "Última actualización UTC de la tabla.", example = "2026-12-08T22:00:00Z")
		Instant updatedAt
) {}
