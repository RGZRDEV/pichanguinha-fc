package com.rigozdev.pichanguinha_fc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

@Schema(description = "Ficha enriquecida del Match Center completo: marcador base, estadio/árbitro, estadísticas agrupadas, cronología de eventos, alineaciones y forma reciente.")
public record MatchDetailResponse(
		@Schema(description = "Resumen base del partido (equipos, marcador, estado y minuto).")
		MatchResponse match,
		@Schema(description = "Información del estadio, asistencia y árbitro principal.", nullable = true)
		GameInfo venueInfo,
		@Schema(description = "Categorías comparativas de estadísticas (Ataque, Pases, Defensa, Disciplina).")
		List<StatCategory> statCategories,
		@Schema(description = "Cronología de goles, tarjetas y sustituciones ordenada por minuto.")
		List<TimelineEvent> events,
		@Schema(description = "Alineaciones titular y suplentes de local y visitante.")
		List<TeamLineup> lineups,
		@Schema(description = "Últimos 5 partidos disputados por cada equipo (previa de rendimiento).")
		List<TeamRecentForm> recentForm,
		@Schema(description = "Instante UTC en que se consultó o refrescó la caché de este detalle.", example = "2026-12-08T22:15:00Z")
		Instant fetchedAt,
		@Schema(description = "Canales oficiales de TV y streaming donde ver el partido (prioridad Chile, respaldo LATAM).", nullable = true)
		MatchBroadcastResponse broadcast,
		@Schema(description = "Resumen en YouTube ya activo en caché o curado por Admin para partidos finalizados (solo lectura, sin consumo de cuota).", nullable = true)
		MatchHighlightsResponse highlights
) {
	public MatchDetailResponse(
			MatchResponse match,
			GameInfo venueInfo,
			List<StatCategory> statCategories,
			List<TimelineEvent> events,
			List<TeamLineup> lineups,
			List<TeamRecentForm> recentForm,
			Instant fetchedAt
	) {
		this(match, venueInfo, statCategories, events, lineups, recentForm, fetchedAt, null, null);
	}

	public MatchDetailResponse(
			MatchResponse match,
			GameInfo venueInfo,
			List<StatCategory> statCategories,
			List<TimelineEvent> events,
			List<TeamLineup> lineups,
			List<TeamRecentForm> recentForm,
			Instant fetchedAt,
			MatchBroadcastResponse broadcast
	) {
		this(match, venueInfo, statCategories, events, lineups, recentForm, fetchedAt, broadcast, null);
	}

	public MatchDetailResponse withHighlights(MatchHighlightsResponse activeHighlights) {
		return new MatchDetailResponse(
				match,
				venueInfo,
				statCategories,
				events,
				lineups,
				recentForm,
				fetchedAt,
				broadcast,
				activeHighlights
		);
	}
	@Schema(description = "Datos del recinto deportivo y terna arbitral.")
	public record GameInfo(
			@Schema(description = "Nombre del estadio.", example = "Estadio Monumental")
			String venueName,
			@Schema(description = "Público asistente reportado.", example = "42000", nullable = true)
			Integer attendance,
			@Schema(description = "Nombre del árbitro principal.", example = "Piero Maza", nullable = true)
			String referee
	) {}

	@Schema(description = "Grupo temático de estadísticas comparadas entre local y visitante.")
	public record StatCategory(
			@Schema(description = "Identificador técnico de la categoría.", example = "attack")
			String code,
			@Schema(description = "Título legible de la sección en el Match Center.", example = "Ataque")
			String label,
			@Schema(description = "Métricas individuales comparadas dentro de esta categoría.")
			List<StatMetric> metrics
	) {}

	@Schema(description = "Métrica estadística individual comparando equipo local vs visitante.")
	public record StatMetric(
			@Schema(description = "Clave única de la métrica.", example = "shotsOnTarget")
			String key,
			@Schema(description = "Nombre legible para mostrar entre las dos barras.", example = "Remates al arco")
			String label,
			@Schema(description = "Valor formateado del equipo local.", example = "6")
			String homeDisplay,
			@Schema(description = "Valor formateado del equipo visitante.", example = "3")
			String awayDisplay,
			@Schema(description = "Porcentaje visual (0.0 a 100.0) correspondiente al equipo local para pintar la barra comparativa.", example = "66.7")
			double homePct
	) {}

	@Schema(description = "Evento ocurrido durante el encuentro (gol, penal, tarjeta, sustitución).")
	public record TimelineEvent(
			@Schema(description = "Tipo de evento (`GOAL`, `OWN_GOAL`, `PENALTY`, `YELLOW_CARD`, `RED_CARD`, `SUBSTITUTION`).", example = "GOAL")
			String type,
			@Schema(description = "Minuto formateado del evento.", example = "67'")
			String clock,
			@Schema(description = "Tiempo/período del partido (1 = 1er tiempo, 2 = 2do tiempo).", example = "2")
			Integer period,
			@Schema(description = "Bando protagonista (`home` o `away`).", example = "home")
			String side,
			@Schema(description = "Jugador principal (autor del gol, amonestado o jugador que entra).", example = "Carlos Palacios")
			String primaryPlayer,
			@Schema(description = "Jugador secundario (asistente o jugador sustituido).", example = "Arturo Vidal", nullable = true)
			String secondaryPlayer,
			@Schema(description = "Detalle adicional del evento (ej. `Penalty`, `Header`).", example = "Remate cruzado", nullable = true)
			String detail
	) {}

	@Schema(description = "Alineación táctica de uno de los dos equipos.")
	public record TeamLineup(
			@Schema(description = "Bando (`home` o `away`).", example = "home")
			String side,
			@Schema(description = "Nombre del club.", example = "Colo-Colo")
			String teamName,
			@Schema(description = "Esquema táctico declarado.", example = "4-3-3", nullable = true)
			String formation,
			@Schema(description = "Once titular en cancha.")
			List<LineupPlayer> starters,
			@Schema(description = "Jugadores disponibles en la banca.")
			List<LineupPlayer> substitutes
	) {}

	@Schema(description = "Jugador listado en el once inicial o en la banca de suplentes.")
	public record LineupPlayer(
			@Schema(description = "Nombre del futbolista.", example = "Brayan Cortés")
			String name,
			@Schema(description = "Número de camiseta.", example = "1", nullable = true)
			String jersey,
			@Schema(description = "Posición en el campo (`G`, `D`, `M`, `F`).", example = "G", nullable = true)
			String position,
			@Schema(description = "Orden posicional en la grilla táctica (1 a 11).", example = "1", nullable = true)
			Integer formationPlace,
			@Schema(description = "Verdadero si ingresó desde la banca durante el partido.", example = "false")
			boolean subbedIn,
			@Schema(description = "Verdadero si fue reemplazado durante el partido.", example = "false")
			boolean subbedOut
	) {}

	@Schema(description = "Resumen de los últimos partidos jugados por uno de los contendientes.")
	public record TeamRecentForm(
			@Schema(description = "Bando (`home` o `away`).", example = "home")
			String side,
			@Schema(description = "Nombre del club.", example = "Colo-Colo")
			String teamName,
			@Schema(description = "Lista de encuentros recientes (hasta 5).")
			List<RecentMatchSummary> matches
	) {}

	@Schema(description = "Resultado resumido de un partido reciente previo al encuentro actual.")
	public record RecentMatchSummary(
			@Schema(description = "Nombre del rival enfrentado.", example = "Universidad Católica")
			String opponent,
			@Schema(description = "Marcador final del partido.", example = "2 - 0")
			String score,
			@Schema(description = "Resultado para el equipo consultado (`W` victoria, `D` empate, `L` derrota).", example = "W")
			String result,
			@Schema(description = "Indica si jugó como local en aquel encuentro.", example = "true")
			boolean home,
			@Schema(description = "Nombre del torneo en que se disputó.", example = "Liga de Primera Chile")
			String competition
	) {}
}
