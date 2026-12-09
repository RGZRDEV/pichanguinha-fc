package com.rigozdev.pichanguinha_fc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "Liga o torneo seguido en Pichanguinha FC con su jornada actual y emblema oficial.")
public record CompetitionResponse(
		@Schema(description = "Identificador interno de la competición en PostgreSQL.", example = "1")
		Long id,
		@Schema(description = "Código corto único de la liga (ej. `PL`, `CHI`, `CLI`, `ARG`, `MLS`, `PD`, `CL`, `SA`, `BL1`).", example = "CHI")
		String code,
		@Schema(description = "Nombre completo oficial de la competición.", example = "Liga de Primera Chile")
		String name,
		@Schema(description = "País o confederación organizadora.", example = "Chile")
		String areaName,
		@Schema(description = "URL del logotipo o emblema de la competición.", example = "https://a.espncdn.com/i/leaguelogos/soccer/500/720.png", nullable = true)
		String emblemUrl,
		@Schema(description = "Número de jornada/fecha actual de la temporada.", example = "14", nullable = true)
		Integer currentMatchday,
		@Schema(description = "Marca de tiempo UTC de la última sincronización.", example = "2026-12-08T22:00:00Z")
		Instant updatedAt
) {}
