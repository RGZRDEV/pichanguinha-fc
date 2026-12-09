package com.rigozdev.pichanguinha_fc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

@Schema(description = "Ranking de máximos goleadores y asistidores de una competición.")
public record CompetitionLeadersResponse(
		@Schema(description = "Código corto de la liga consultada.", example = "PL")
		String competitionCode,
		@Schema(description = "Nombre oficial de la competición.", example = "Premier League")
		String competitionName,
		@Schema(description = "Lista ordenada de máximos goleadores.")
		List<PlayerLeader> topScorers,
		@Schema(description = "Lista ordenada de máximos asistidores.")
		List<PlayerLeader> topAssists,
		@Schema(description = "Marca de tiempo UTC de obtención/caché de los rankings.", example = "2026-12-08T22:00:00Z")
		Instant fetchedAt
) {
	@Schema(description = "Posición individual de un jugador dentro de un ranking estadístico.")
	public record PlayerLeader(
			@Schema(description = "Puesto ocupado en la tabla (1 = líder).", example = "1")
			int rank,
			@Schema(description = "Nombre del jugador.", example = "Erling Haaland")
			String playerName,
			@Schema(description = "Nombre del club actual.", example = "Manchester City")
			String teamName,
			@Schema(description = "URL del escudo del club.", example = "https://media.api-sports.io/football/teams/50.png", nullable = true)
			String teamCrestUrl,
			@Schema(description = "Partidos disputados en el torneo.", example = "15")
			int appearances,
			@Schema(description = "Goles anotados en la temporada.", example = "14")
			int goals,
			@Schema(description = "Asistencias acumuladas en la temporada.", example = "3")
			int assists,
			@Schema(description = "Valor métrico principal del ranking actual (goles en topScorers, asistencias en topAssists).", example = "14")
			int value
	) {}
}
