package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.service.QueryService;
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
@Tag(name = "Matches", description = "Consulta de partidos en vivo y detalle individual de partido")
public class MatchController {

	private final QueryService queryService;

	public MatchController(QueryService queryService) {
		this.queryService = queryService;
	}

	@GetMapping("/live")
	@Operation(
			summary = "Listar todos los partidos en vivo",
			description = "Retorna todos los partidos actualmente en estado IN_PLAY o PAUSED en todas las ligas seguidas."
	)
	@ApiResponse(responseCode = "200", description = "Partidos en vivo obtenidos")
	public List<MatchResponse> getLiveMatches() {
		return queryService.getLiveMatches();
	}

	@GetMapping("/{id}")
	@Operation(
			summary = "Obtener detalle de un partido por ID",
			description = "Retorna marcador, equipos y estadísticas persistidas para un partido específico."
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
}
