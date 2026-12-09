package com.rigozdev.pichanguinha_fc.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Datos públicos de un club de fútbol (identificador, siglas y escudo).")
public record TeamResponse(
		@Schema(description = "Identificador interno del equipo en PostgreSQL (usado también para agregar/quitar favoritos).", example = "42")
		Long id,
		@Schema(description = "Nombre completo del club.", example = "Colo-Colo")
		String name,
		@Schema(description = "Nombre corto para marcadores móviles o tarjetas compactas.", example = "Colo-Colo")
		String shortName,
		@Schema(description = "Abreviatura de 3 letras (Three-Letter Acronym).", example = "COL")
		String tla,
		@Schema(description = "URL pública del escudo oficial del club.", example = "https://media.api-sports.io/football/teams/2315.png", nullable = true)
		String crestUrl
) {}
