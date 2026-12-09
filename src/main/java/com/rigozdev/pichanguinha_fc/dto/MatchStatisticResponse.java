package com.rigozdev.pichanguinha_fc.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Estadísticas resumidas de un equipo dentro de un partido.")
public record MatchStatisticResponse(
		@Schema(description = "ID interno del equipo al que pertenecen estas cifras.", example = "42")
		Long teamId,
		@Schema(description = "Nombre corto del equipo.", example = "Arsenal")
		String teamShortName,
		@Schema(description = "Porcentaje de posesión de balón (0 a 100).", example = "58", nullable = true)
		Integer possessionPct,
		@Schema(description = "Remates totales realizados.", example = "14", nullable = true)
		Integer shotsTotal,
		@Schema(description = "Remates directos a puerta.", example = "6", nullable = true)
		Integer shotsOnTarget,
		@Schema(description = "Tiros de esquina a favor.", example = "5", nullable = true)
		Integer corners,
		@Schema(description = "Faltas cometidas.", example = "9", nullable = true)
		Integer fouls,
		@Schema(description = "Tarjetas amarillas recibidas.", example = "2", nullable = true)
		Integer yellowCards,
		@Schema(description = "Tarjetas rojas recibidas.", example = "0", nullable = true)
		Integer redCards
) {}
