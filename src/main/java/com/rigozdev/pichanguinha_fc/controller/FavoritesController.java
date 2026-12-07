package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.config.OpenApiConfig;
import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.dto.TeamResponse;
import com.rigozdev.pichanguinha_fc.security.AuthPrincipal;
import com.rigozdev.pichanguinha_fc.service.FavoritesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me/favorites")
@SecurityRequirement(name = OpenApiConfig.BEARER_JWT_SCHEME)
@Tag(name = "Favorites", description = "Equipos favoritos y agenda personalizada del usuario autenticado")
public class FavoritesController {

	private final FavoritesService favoritesService;

	public FavoritesController(FavoritesService favoritesService) {
		this.favoritesService = favoritesService;
	}

	@GetMapping("/teams")
	@Operation(summary = "Listar equipos favoritos del usuario")
	public List<TeamResponse> getFavoriteTeams(Authentication authentication) {
		return favoritesService.getFavoriteTeams(requirePrincipal(authentication).userId());
	}

	@PutMapping("/teams/{teamId}")
	@Operation(summary = "Agregar un equipo a favoritos (idempotente)")
	public TeamResponse addFavoriteTeam(Authentication authentication, @PathVariable Long teamId) {
		return favoritesService.addFavoriteTeam(requirePrincipal(authentication).userId(), teamId);
	}

	@DeleteMapping("/teams/{teamId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Quitar un equipo de favoritos (idempotente)")
	public void removeFavoriteTeam(Authentication authentication, @PathVariable Long teamId) {
		favoritesService.removeFavoriteTeam(requirePrincipal(authentication).userId(), teamId);
	}

	@GetMapping("/matches")
	@Operation(summary = "Listar partidos de los equipos favoritos del usuario")
	public List<MatchResponse> getFavoriteMatches(Authentication authentication) {
		return favoritesService.getFavoriteMatches(requirePrincipal(authentication).userId());
	}

	private static AuthPrincipal requirePrincipal(Authentication authentication) {
		if (authentication != null && authentication.getPrincipal() instanceof AuthPrincipal principal) {
			return principal;
		}
		throw new AccessDeniedException("Bearer JWT principal is required.");
	}
}
