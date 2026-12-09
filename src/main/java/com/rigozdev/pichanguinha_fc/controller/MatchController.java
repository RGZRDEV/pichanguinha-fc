package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.dto.MatchDetailResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchHighlightsResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.service.MatchInsightsService;
import com.rigozdev.pichanguinha_fc.service.QueryService;
import com.rigozdev.pichanguinha_fc.service.YouTubeHighlightsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/matches")
@Tag(name = "Matches", description = "Consulta de partidos en vivo, detalle individual y Match Center completo")
public class MatchController {

	private final QueryService queryService;
	private final MatchInsightsService matchInsightsService;
	private final YouTubeHighlightsService highlightsService;

	public MatchController(
			QueryService queryService,
			MatchInsightsService matchInsightsService,
			YouTubeHighlightsService highlightsService
	) {
		this.queryService = queryService;
		this.matchInsightsService = matchInsightsService;
		this.highlightsService = highlightsService;
	}

	@GetMapping("/live")
	@Operation(
			summary = "Listar todos los partidos en vivo",
			description = """
					**Finalidad:** poblar la vista `/en-vivo` y el contador «En Vivo» del encabezado superior apenas carga el frontend.
					**Qué devuelve:** partidos del proveedor activo que actualmente están en curso (`IN_PLAY` o en descanso `PAUSED`) en cualquiera de las 9 ligas seguidas.
					"""
	)
	@ApiResponse(responseCode = "200", description = "Partidos en vivo obtenidos")
	public List<MatchResponse> getLiveMatches() {
		return queryService.getLiveMatches();
	}

	@GetMapping("/{id}")
	@Operation(
			summary = "Obtener detalle de un partido por ID",
			description = """
					**Finalidad:** consulta puntual de un partido específico (marcador, estado, minuto y estadísticas resumidas) mediante su ID interno de PostgreSQL.
					**Cuándo usarlo:** útil en integraciones o para refrescar una tarjeta puntual sin descargar toda la jornada.
					"""
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Partido encontrado"),
			@ApiResponse(responseCode = "400", description = "ID de partido inválido"),
			@ApiResponse(responseCode = "404", description = "Partido no encontrado")
	})
	public MatchResponse getMatch(
			@Parameter(description = "ID interno del partido", example = "1")
			@PathVariable Long id
	) {
		return queryService.getMatchById(id);
	}

	@GetMapping("/{id}/details")
	@Operation(
			summary = "Obtener Match Center completo del partido",
			description = """
					**Finalidad:** alimentar el modal **Match Center** cuando el usuario hace clic sobre cualquier partido en la web.
					**Qué hace por dentro:** combina el partido base desde PostgreSQL con estadísticas agrupadas (ataque, pases, defensa, disciplina), cronología de goles/tarjetas/cambios, alineaciones con formación táctica, estadio/árbitro y forma reciente (últimos 5 partidos), usando caché inteligente para cuidar la cuota del proveedor.
					"""
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Match Center obtenido"),
			@ApiResponse(responseCode = "400", description = "ID de partido inválido"),
			@ApiResponse(responseCode = "404", description = "Partido no encontrado")
	})
	public MatchDetailResponse getMatchDetails(
			@Parameter(description = "ID interno del partido", example = "1")
			@PathVariable Long id
	) {
		return matchInsightsService.getMatchDetail(id);
	}

	@GetMapping("/{id}/media")
	@Operation(
			summary = "Obtener resumen en YouTube del partido (solo finalizados)",
			description = """
					**Finalidad:** consultar bajo demanda el resumen en YouTube cuando el usuario abre la pestaña **Resumen** de un partido finalizado.
					**Qué hace por dentro:** devuelve `NOT_FINISHED` sin llamadas externas si el partido aún no termina; si ya finalizó (`FINISHED`), consulta primero la caché en PostgreSQL (`match_media_cache`), busca en YouTube Data API v3 si está configurada y entrega siempre un enlace directo de respaldo (`searchFallbackUrl`).
					"""
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Estado de resumen obtenido"),
			@ApiResponse(responseCode = "404", description = "Partido no encontrado")
	})
	public MatchHighlightsResponse getMatchMedia(
			@Parameter(description = "ID interno del partido", example = "1")
			@PathVariable Long id
	) {
		return highlightsService.getHighlights(id);
	}
}
