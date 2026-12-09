package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.config.OpenApiConfig;
import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.dto.TeamResponse;
import com.rigozdev.pichanguinha_fc.security.AuthPrincipal;
import com.rigozdev.pichanguinha_fc.service.FavoritesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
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
@Tag(name = "Favorites", description = "Equipos favoritos y agenda personalizada del usuario autenticado (JWT RS256)")
public class FavoritesController {

	private final FavoritesService favoritesService;

	public FavoritesController(FavoritesService favoritesService) {
		this.favoritesService = favoritesService;
	}

	@GetMapping("/teams")
	@Operation(
			summary = "Listar equipos favoritos del usuario",
			description = "Retorna los clubes seguidos por el `userId` (`sub` del Bearer JWT) ordenados del más reciente al más antiguo."
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Listado de equipos favoritos obtenido"),
			@ApiResponse(responseCode = "401", description = "Bearer JWT ausente, expirado o con firma inválida")
	})
	public List<TeamResponse> getFavoriteTeams(Authentication authentication) {
		return favoritesService.getFavoriteTeams(requirePrincipal(authentication).userId());
	}

	@PutMapping("/teams/{teamId}")
	@Operation(
			summary = "Agregar un equipo a favoritos (idempotente)",
			description = "Asocia el equipo `teamId` al usuario autenticado en `user_favorite_teams`. Si ya existía, responde `200` sin duplicar."
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Equipo agregado o ya presente en favoritos"),
			@ApiResponse(responseCode = "401", description = "Bearer JWT ausente o inválido"),
			@ApiResponse(responseCode = "404", description = "Equipo no encontrado en PostgreSQL")
	})
	public TeamResponse addFavoriteTeam(
			Authentication authentication,
			@Parameter(description = "ID interno del equipo en PostgreSQL", example = "1")
			@PathVariable Long teamId
	) {
		return favoritesService.addFavoriteTeam(requirePrincipal(authentication).userId(), teamId);
	}

	@DeleteMapping("/teams/{teamId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(
			summary = "Quitar un equipo de favoritos (idempotente)",
			description = "Elimina el seguimiento del equipo `teamId` para el usuario autenticado."
	)
	@ApiResponses({
			@ApiResponse(responseCode = "204", description = "Equipo removido de favoritos"),
			@ApiResponse(responseCode = "401", description = "Bearer JWT ausente o inválido")
	})
	public void removeFavoriteTeam(
			Authentication authentication,
			@Parameter(description = "ID interno del equipo", example = "1")
			@PathVariable Long teamId
	) {
		favoritesService.removeFavoriteTeam(requirePrincipal(authentication).userId(), teamId);
	}

	@GetMapping("/matches")
	@Operation(
			summary = "Listar partidos de los equipos favoritos del usuario",
			description = "Devuelve todos los partidos del proveedor activo donde juegue alguno de los equipos seguidos por el usuario, ordenados por fecha e incluyendo estadísticas en lote (sin N+1)."
	)
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Agenda de partidos favoritos obtenida"),
			@ApiResponse(responseCode = "401", description = "Bearer JWT ausente o inválido")
	})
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
