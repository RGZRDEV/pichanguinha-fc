package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.dto.TeamResponse;
import com.rigozdev.pichanguinha_fc.service.FavoritesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/teams")
@Tag(name = "Teams", description = "Búsqueda pública de clubes sincronizados")
public class TeamController {

	private final FavoritesService favoritesService;

	public TeamController(FavoritesService favoritesService) {
		this.favoritesService = favoritesService;
	}

	@GetMapping
	@Operation(summary = "Buscar equipos por nombre o sigla")
	public List<TeamResponse> searchTeams(
			@RequestParam(name = "q", required = false) String query,
			@RequestParam(name = "limit", defaultValue = "25") int limit
	) {
		return favoritesService.searchTeams(query, limit);
	}
}
