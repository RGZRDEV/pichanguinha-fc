package com.rigozdev.pichanguinha_fc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "Información sobre canales oficiales de TV y streaming donde se transmite el partido, priorizando Chile y con cobertura alternativa de Latinoamérica.")
public record MatchBroadcastResponse(
		@Schema(description = "Código de región de cobertura (`CL` para Chile o `LATAM` para Latinoamérica).", example = "CL")
		String region,
		@Schema(description = "Etiqueta legible de cobertura regional.", example = "Chile")
		String regionLabel,
		@Schema(description = "Lista ordenada de señales/plataformas donde ver el encuentro.")
		List<BroadcastChannel> channels,
		@Schema(description = "Nota contextual opcional sobre derechos compartidos o partidos selectos.", example = "1 partido selecto por fecha en TV abierta (Mega).", nullable = true)
		String note,
		@Schema(description = "Indica si la información proviene de un override manual configurado por administración.", example = "false")
		boolean isOverride
) {
	@Schema(description = "Canal de televisión o plataforma de streaming autorizada.")
	public record BroadcastChannel(
			@Schema(description = "Nombre comercial del canal o plataforma.", example = "TNT Sports Premium")
			String name,
			@Schema(description = "Tipo de señal (`TV`, `STREAMING` o `FREE_TV`).", example = "TV")
			String type,
			@Schema(description = "Detalle opcional de disponibilidad o cobertura.", example = "TV cable y satélite Chile", nullable = true)
			String detail
	) {}
}
