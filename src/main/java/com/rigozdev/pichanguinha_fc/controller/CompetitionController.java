package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.dto.CompetitionLeadersResponse;
import com.rigozdev.pichanguinha_fc.dto.CompetitionResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.dto.StandingResponse;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.service.MatchInsightsService;
import com.rigozdev.pichanguinha_fc.service.QueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/competitions")
@Validated
@Tag(name = "Competitions", description = "Competiciones seguidas, partidos por liga y tablas de posiciones")
public class CompetitionController {

	private final QueryService queryService;
	private final MatchInsightsService matchInsightsService;

	public CompetitionController(QueryService queryService, MatchInsightsService matchInsightsService) {
		this.queryService = queryService;
		this.matchInsightsService = matchInsightsService;
	}

	@GetMapping
	@Operation(
			summary = "Listar competiciones disponibles",
			description = """
					**Finalidad:** poblar el menú de ligas (sidebar/selector) al abrir `pichanguinha-fc-web`.
					**Qué devuelve:** todas las competiciones configuradas y sincronizadas en PostgreSQL (`PL`, `CLI`, `CHI`, `ARG`, `MLS`, `PD`, `CL`, `SA`, `BL1`) ordenadas alfabéticamente con su jornada actual y escudo.
					"""
	)
	@ApiResponse(responseCode = "200", description = "Listado de competiciones obtenido")
	public List<CompetitionResponse> listCompetitions() {
		return queryService.getCompetitions();
	}

	@GetMapping("/{code}/matches")
	@Operation(
			summary = "Listar partidos de una competición",
			description = """
					**Finalidad:** alimentar las vistas `/` (Inicio) y `/liga/:code` con el calendario y marcadores de la liga elegida.
					**Cómo funciona:** lee los partidos desde PostgreSQL filtrando por el proveedor activo y permite filtrar opcionalmente por `status` (`IN_PLAY`, `SCHEDULED`, `FINISHED`) o número de jornada (`matchday`).
					"""
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Listado de partidos obtenido"),
			@ApiResponse(responseCode = "400", description = "Código de competición o parámetros inválidos"),
			@ApiResponse(responseCode = "404", description = "Competición no encontrada")
	})
	public List<MatchResponse> getMatches(
			@Parameter(description = "Código de competición (ej. PL, CLI, CHI, ARG, MLS, PD, CL, SA, BL1)", example = "PL")
			@PathVariable @Pattern(regexp = "^[A-Za-z0-9_-]{2,16}$") String code,
			@Parameter(description = "Filtrar por estado de partido")
			@RequestParam(required = false) MatchStatus status,
			@Parameter(description = "Filtrar por número de jornada")
			@RequestParam(required = false) Integer matchday
	) {
		return queryService.getMatchesByCompetition(code, status, matchday);
	}

	@GetMapping("/{code}/standings")
	@Operation(
			summary = "Obtener tabla de posiciones de una competición",
			description = """
					**Finalidad:** mostrar la tabla de clasificación en `/liga/:code` (incluyendo grupos de Champions/Libertadores o conferencias de MLS y colores de zona).
					**Qué hace por dentro:** devuelve la tabla de la temporada activa y **reconcilia al instante** puntos, PJ, GF/GC y diferencia de goles si hubo partidos `FINISHED` recientes antes de la siguiente sincronización del proveedor.
					"""
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Tabla de posiciones obtenida"),
			@ApiResponse(responseCode = "400", description = "Código de competición inválido"),
			@ApiResponse(responseCode = "404", description = "Competición o temporada activa no encontrada")
	})
	public List<StandingResponse> getStandings(
			@Parameter(description = "Código de competición (ej. PL, CHI, ARG, MLS, BL1)", example = "CHI")
			@PathVariable @Pattern(regexp = "^[A-Za-z0-9_-]{2,16}$") String code
	) {
		return queryService.getStandingsByCompetition(code);
	}

	@GetMapping("/{code}/leaders")
	@Operation(
			summary = "Obtener goleadores y asistidores de una competición",
			description = """
					**Finalidad:** poblar las tarjetas de «Goleadores» y «Asistidores» dentro de `/liga/:code`.
					**Cómo funciona:** consulta al proveedor activo y almacena los resultados en caché durante 30 minutos para no consumir cuota externa innecesariamente.
					"""
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Ranking de goleadores y asistidores obtenido"),
			@ApiResponse(responseCode = "400", description = "Código de competición inválido"),
			@ApiResponse(responseCode = "404", description = "Competición no encontrada")
	})
	public CompetitionLeadersResponse getLeaders(
			@Parameter(description = "Código de competición (ej. PL, CHI, ARG, MLS, BL1)", example = "PL")
			@PathVariable @Pattern(regexp = "^[A-Za-z0-9_-]{2,16}$") String code
	) {
		return matchInsightsService.getCompetitionLeaders(code);
	}
}
