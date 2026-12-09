package com.rigozdev.pichanguinha_fc.dto;

import com.rigozdev.pichanguinha_fc.dto.MatchBroadcastResponse.BroadcastChannel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

@Schema(description = "Payload administrativo para configurar canales de transmisión específicos en un partido puntual (override de Chile o LATAM).")
public record AdminMatchBroadcastRequest(
		@Schema(description = "Región de cobertura (`CL` o `LATAM`).", example = "CL", allowableValues = {"CL", "LATAM"})
		@Pattern(regexp = "^(CL|LATAM)$", message = "region must be 'CL' or 'LATAM'")
		String region,

		@Schema(description = "Lista de canales o plataformas habilitadas para este partido.")
		@NotEmpty @Valid List<BroadcastChannel> channels,

		@Schema(description = "Nota adicional sobre señal abierta, cable o streaming.", example = "Transmisión abierta por Chilevisión", nullable = true)
		@Size(max = 240) String note
) {}
