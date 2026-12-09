package com.rigozdev.pichanguinha_fc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "Resumen en video de YouTube para un partido finalizado, obtenido bajo demanda con caché permanente en PostgreSQL y fallback inteligente.")
public record MatchHighlightsResponse(
		@Schema(description = "ID interno del partido.", example = "266")
		Long matchId,
		@Schema(description = "Verdadero si el partido ya finalizó y existe reproducción o enlace directo de búsqueda.", example = "true")
		boolean available,
		@Schema(description = "Estado de resolución (`RESOLVED`, `FALLBACK_SEARCH`, `NOT_FINISHED`).", example = "RESOLVED")
		String status,
		@Schema(description = "ID de video de YouTube (11 caracteres) cuando se encontró coincidencia o fue curado manualmente.", example = "dQw4w9WgXcQ", nullable = true)
		String youtubeVideoId,
		@Schema(description = "URL segura `youtube-nocookie.com/embed/...` lista para reproducción diferida.", nullable = true)
		String embedUrl,
		@Schema(description = "URL directa para abrir el video en YouTube.", nullable = true)
		String watchUrl,
		@Schema(description = "Título del video en YouTube.", example = "Cobresal 1-0 Colo-Colo | Resumen y Goles", nullable = true)
		String title,
		@Schema(description = "Nombre del canal de YouTube.", example = "TNT Sports Chile", nullable = true)
		String channelName,
		@Schema(description = "Miniatura del video en alta resolución.", nullable = true)
		String thumbnailUrl,
		@Schema(description = "Indica si el titular permite reproducción embebida en iframe.", example = "true")
		boolean embeddable,
		@Schema(description = "Origen del dato (`YOUTUBE_API`, `ADMIN_CURATED`, `SEARCH_FALLBACK`, `NONE`).", example = "YOUTUBE_API")
		String source,
		@Schema(description = "URL de búsqueda directa en YouTube siempre disponible como respaldo.")
		String searchFallbackUrl,
		@Schema(description = "Instante UTC de resolución o lectura de caché.", nullable = true)
		Instant resolvedAt
) {}
