package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.dto.TeamResponse;
import com.rigozdev.pichanguinha_fc.service.FavoritesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/teams")
@Tag(name = "Teams", description = "Búsqueda pública de clubes sincronizados del proveedor activo")
public class TeamController {

	private final FavoritesService favoritesService;

	public TeamController(FavoritesService favoritesService) {
		this.favoritesService = favoritesService;
	}

	@GetMapping
	@Operation(
			summary = "Buscar equipos por nombre o sigla",
			description = """
					**Finalidad:** impulsar el buscador de clubes dentro de la página `/favoritos` para que el usuario encuentre cualquier equipo y pueda seguirlo con `★`.
					**Cómo funciona:** busca en PostgreSQL únicamente dentro de los clubes del proveedor activo (case-insensitive) por `name`, `shortName` o `tla`. Si `q` viene vacío, lista los primeros clubes ordenados alfabéticamente según `limit`.
					"""
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Listado de clubes obtenido"),
			@ApiResponse(responseCode = "400", description = "Parámetros de búsqueda inválidos"),
			@ApiResponse(responseCode = "429", description = "Rate limit por IP excedido")
	})
	public List<TeamResponse> searchTeams(
			@Parameter(description = "Texto parcial de nombre, nombre corto o sigla del club", example = "Colo")
			@RequestParam(name = "q", required = false) String query,
			@Parameter(description = "Cantidad máxima de resultados (1 a 50)", example = "25")
			@RequestParam(name = "limit", defaultValue = "25") int limit
	) {
		return favoritesService.searchTeams(query, limit);
	}
}
