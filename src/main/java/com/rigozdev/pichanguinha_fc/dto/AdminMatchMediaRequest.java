package com.rigozdev.pichanguinha_fc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Payload administrativo para fijar manualmente el video resumen de YouTube de un partido finalizado.")
public record AdminMatchMediaRequest(
		@Schema(description = "URL completa de YouTube (`watch?v=...`, `youtu.be/...`, `/embed/...`, `/shorts/...`) o ID de 11 caracteres.", example = "https://www.youtube.com/watch?v=dQw4w9WgXcQ")
		@NotBlank @Size(max = 300) String youtubeUrlOrId,

		@Schema(description = "Título visible opcional para el resumen.", example = "Resumen oficial del partido", nullable = true)
		@Size(max = 200) String title,

		@Schema(description = "Nombre del canal de YouTube opcional.", example = "TNT Sports Chile", nullable = true)
		@Size(max = 120) String channelName,

		@Schema(description = "Si permite reproducción embebida en iframe (por defecto true).", example = "true", nullable = true)
		Boolean embeddable
) {}
