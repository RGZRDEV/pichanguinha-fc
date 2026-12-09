# Changelog — `pichanguinha-fc`

Todos los cambios relevantes del backend se documentan en este archivo usando [Semantic Versioning](https://semver.org/) independiente respecto al frontend. El prefijo de contrato REST (`/api/v1`) se mantiene estable para cambios retrocompatibles.

## [0.7.0] - 2026-12-09

### Added
- **Guía de canales "Dónde ver" (Chile / LATAM) y resúmenes YouTube bajo demanda (`feat/broadcasts-and-youtube-highlights`):**
  - Migración Flyway [`V4__create_match_media_and_broadcasts.sql`](./src/main/resources/db/migration/V4__create_match_media_and_broadcasts.sql) creando `match_media_cache` y `match_broadcast_overrides`.
  - [`BroadcastCatalogService.java`](./src/main/java/com/rigozdev/pichanguinha_fc/service/BroadcastCatalogService.java): resuelve derechos por competición priorizando **Chile (`CL`)** y usando **Latinoamérica (`LATAM`)** para torneos regionales como `MLS`, con soporte de overrides manuales por partido; expuesto dentro de `MatchDetailResponse` (`broadcast`).
  - [`YouTubeHighlightsService.java`](./src/main/java/com/rigozdev/pichanguinha_fc/service/YouTubeHighlightsService.java) y `GET /api/v1/matches/{id}/media` en [`MatchController.java`](./src/main/java/com/rigozdev/pichanguinha_fc/controller/MatchController.java): protegido para activarse únicamente en partidos `FINISHED`, con caché permanente en PostgreSQL, búsqueda opcional vía YouTube Data API v3 (`YOUTUBE_API_KEY`) y fallback inteligente directo a YouTube.
  - [`AdminMatchMediaController.java`](./src/main/java/com/rigozdev/pichanguinha_fc/controller/AdminMatchMediaController.java): endpoints `PUT`/`DELETE /api/v1/admin/matches/{id}/media` y `/broadcast` protegidos por `ADMIN` o `X-API-Key` y documentados en Swagger.
  - Cobertura unitaria añadida en [`BroadcastAndYouTubeServiceTest.java`](./src/test/java/com/rigozdev/pichanguinha_fc/service/BroadcastAndYouTubeServiceTest.java).

## [0.6.2] - 2026-12-08

### Documentation & OpenAPI
- **Swagger / OpenAPI ultra-descriptivo (`docs/didactic-onboarding-swagger`):**
  - Anotados con `@Schema(description, example)` los **9 DTOs de respuesta** y sus records internos (`CompetitionResponse`, `TeamResponse`, `MatchResponse`, `MatchStatisticResponse`, `StandingResponse`, `MatchDetailResponse` + 8 records internos, `CompetitionLeadersResponse` + `PlayerLeader`, `SyncSummaryResponse`, `LiveEventPayload`).
  - Enriquecido `OpenApiConfig` con mapa de los 3 repositorios y guía paso a paso **"Cómo probar esta API desde Swagger UI"** (públicos, `BearerAuth` para favoritos, `ApiKeyAuth`/`ADMIN` para administración y `curl -N` para SSE).
  - Ampliadas las descripciones `@Operation` en los **7 controladores** (`HealthController`, `CompetitionController`, `MatchController`, `LiveStreamController`, `TeamController`, `FavoritesController`, `AdminSyncController`) explicando finalidad, consumo desde el frontend e internos (caché, reconciliación, SSE, JWKS).
- **Onboarding didáctico multi-dispositivo:**
  - Reescrito [`README.md`](./README.md) con diagrama Mermaid, explicación accesible del flujo de datos, requisitos (JDK 25, Docker + Adminer), guía paso a paso para macOS/Linux y Windows PowerShell, glosario de variables/proveedores y tabla de troubleshooting.
  - Actualizado [`docs/ENVIRONMENTS.md`](./docs/ENVIRONMENTS.md) y [`docs/HANDOFF.md`](./docs/HANDOFF.md).

## [0.6.1] - 2026-12-08

### Documentation & OpenAPI
- **Swagger UI / OpenAPI 3 descriptivo (`docs/swagger-and-environments`):**
  - `OpenApiConfig`: descripción enriquecida (9 ligas, proveedores, SSE, reconciliación de tablas, Resource Server RS256/JWKS, RFC 7807) y lista de `servers` (`/`, `https://api.pichanguinha.dev`, `http://localhost:8080`).
  - Anotaciones ampliadas con `@Operation`, `@Parameter`, `@ApiResponses` y `@SecurityRequirements` en `TeamController`, `FavoritesController`, `AdminSyncController` (soporte dual `ApiKeyAuth` y `BearerAuth` `ADMIN`) y `CompetitionController` (`BL1`, caché de 30 min, zonas/reconciliación), con verificación ampliada en `SecurityAndApiIntegrationTest`.
- **Documentación de arquitectura y entornos:** actualizados `README.md`, `DEPLOY.md` y creado [`docs/ENVIRONMENTS.md`](./docs/ENVIRONMENTS.md) separando Local, Staging (`develop`) y Producción (`main`).

## [0.6.0] - 2026-12-06

### Added
- **Resource Server JWT RS256 + JWKS y módulo de Equipos Favoritos (`Fase 4`):**
  - `JwksJwtVerifier` + `JwtAuthFilter` + `AuthPrincipal`: verificación stateless de tokens Bearer RS256 emitidos por `pichanguinha-auth` mediante `/.well-known/jwks.json` (carga perezosa no bloqueante al arranque, caché configurable de 10 min, recarga automática ante rotación de `kid` y respaldo opcional vía `APP_AUTH_PUBLIC_KEY_PEM`).
  - Migración Flyway `V3__create_user_favorites.sql` con tabla `user_favorite_teams(id, user_id, team_id, created_at)` y restricción única `(user_id, team_id)`.
  - Nuevo endpoint público `GET /api/v1/teams?q=...&limit=...` (`TeamController`) para búsqueda de clubes del proveedor activo por nombre o sigla.
  - Nuevos endpoints autenticados bajo `/api/v1/me/favorites/**` (`FavoritesController` + `FavoritesService`): `GET /teams`, `PUT /teams/{teamId}` (idempotente), `DELETE /teams/{teamId}` (`204`, idempotente) y `GET /matches` con carga en lote de estadísticas (sin N+1).
  - Cobertura de integración en `FavoritesAndJwtResourceServerTest` (`52/52` tests en verde).

### Changed
- `SecurityConfig`: habilita `GET /api/v1/teams/**` como público, protege `/api/v1/me/**` con Bearer JWT RS256, permite acceso a `/api/v1/admin/**` tanto con `X-API-Key` como con Bearer JWT con rol `ADMIN`, y amplía CORS a métodos `GET, POST, PUT, PATCH, DELETE, OPTIONS` y cabecera `Authorization`.
- `OpenApiConfig`: registra el esquema `BearerAuth` junto a `ApiKeyAuth`.

## [0.5.2] - 2026-12-06

### Fixed
- **Sincronización e invalidación inmediata de eventos de gol en el Centro del Partido (`MatchInsightsService` + `ApiFootballClient`):**
  - `detailCache` ahora almacena el estado (`status`) y el marcador (`homeScore`, `awayScore`) del partido cacheado, invalidando automáticamente la caché en cuanto cambia el marcador o el estado del partido (en lugar de esperar 20 s en vivo o 6 h al finalizar).
  - Cuando los eventos de gol (`GOAL`, `PENALTY_GOAL`, `OWN_GOAL`) aún son menores a `homeScore + awayScore` (por retardo del proveedor al publicar `events[]`), el TTL de caché baja automáticamente a **5 segundos** hasta que los eventos alcancen al marcador.
  - `ApiFootballClient.mapEventType` ahora distingue `MISSED_PENALTY` (`"Missed Penalty"`) de `PENALTY_GOAL` para no mostrar penales fallados como goles ni contarlos en la verificación de goles registrados.
  - Cobertura unitaria añadida en `MatchInsightsServiceTest` y `ApiFootballClientTest` (`48` tests en verde).

## [0.5.1] - 2026-12-02

### Fixed
- **Consistencia inmediata de tabla de posiciones tras partidos recién finalizados (`StandingsReconciliationService`):**
  - Resuelve el desfase en proveedores cuyo endpoint `/standings` actualiza con retardo tras el pitazo final (como `API-Football v3`, que puede tardar 15–60+ min en consolidar resultados y además trunca `update` a fecha sin hora).
  - Al detectar la transición `IN_PLAY`/`PAUSED` → `FINISHED` (o `SCHEDULED`/`TIMED` → `FINISHED` reciente), guarda la línea base de `playedGames` previa por equipo y reconcilia puntos, PJ, PG/PE/PP, GF/GC/DG, racha (`form`) y reordenamiento por grupo con zonas preservadas mientras el proveedor siga devolviendo `playedGames <= baseline`.
  - Emite `StandingsUpdatedEvent` por SSE al finalizar el partido incluso cuando `/standings` del proveedor aún devuelve 0 cambios, y re-consulta periódicamente cada 5 min las ligas con partidos pendientes hasta que el proveedor oficial se pone al día (`playedGames > baseline`), descartando automáticamente la reconciliación temporal sin doble conteo.
  - Nuevo método `FootballDataProvider.standingsIncludeLiveMatches()` (`true` en `FootballDataOrgClient` y `SimulatedLiveProvider`; `false` en `ApiFootballClient` y `EspnFootballClient`).
  - Cobertura unitaria e integración añadida en `StandingsReconciliationServiceTest` y `SyncAndQueryOptimizationsTest` (`43` tests en verde).

## [0.5.0] - 2026-12-02

### Added
- **Nuevo proveedor oficial `ApiFootballClient` (`APP_PROVIDER_MODE=api-football`, API-Football v3 / `api-sports.io`):**
  - Soporte para **9 competiciones** incluyendo **Bundesliga (`BL1`)**: `PL`, `CLI`, `CHI`, `ARG`, `MLS`, `PD`, `CL`, `SA`, `BL1`.
  - Marcadores en vivo consolidados en **1 solo request** (`GET /fixtures?live=all`) filtrando en memoria por las ligas rastreadas.
  - **Centro del Partido completo (`GET /fixtures?id={id}`):** ficha de estadio y árbitro, 4 categorías de estadísticas (incluyendo **Goles esperados `xG`**, posesión, remates, pases, atajadas y disciplina), cronología de eventos (`GOAL`, `PENALTY_GOAL`, `OWN_GOAL`, `YELLOW_CARD`, `SECOND_YELLOW`, `RED_CARD`, `SUBSTITUTION`, `VAR`), alineaciones con formación táctica y marcas `subbedIn`/`subbedOut`, y previa de últimos 5 partidos (`GET /fixtures?team={id}&last=5`).
  - **Tablas multi-grupo/conferencia** (`/standings`) con inversión automática de `form` (antiguo → reciente) y zonas oficiales desde `description` vía `StandingZoneResolver`.
  - **Líderes de liga** (`GET /players/topscorers` y `GET /players/topassists`, caché 30 min en `MatchInsightsService`).
  - Detección automática de cabeceras directas (`x-apisports-key`) y RapidAPI, validación de payloads HTTP 200 con bloque `errors` y monitoreo del header `x-ratelimit-requests-remaining`.
  - Suite unitaria completa en `ApiFootballClientTest` (`38` tests totales en verde).

### Changed
- `APP_TRACKED_COMPETITIONS` por defecto actualizado a `PL,CLI,CHI,ARG,MLS,PD,CL,SA,BL1` en `application.properties`, `.env.example` y `.env.production.example`.
- `MatchInsightsService`: TTL de líderes aumentado a 30 min para optimizar cuota diaria.

## [0.4.2] - 2026-12-02

### Added
- Modo `KICKOFF_WATCH` en `AdaptivePollingScheduler`: cuando no hay partidos `IN_PLAY`/`PAUSED` pero existen partidos `TIMED`/`SCHEDULED` en la ventana `[ahora - 3h, ahora + 10m]`, ejecuta un escaneo liviano de `syncLiveMatches()` cada 60s para detectar inicios de partido sin esperar el intervalo *idle* de 15 min.
- Telemetría operativa de polling en `GET /api/v1/health` (`polling.enabled`, `polling.mode`, `polling.lastPollAt`, `polling.lastSuccessfulPollAt`, `polling.lastError`).

### Changed
- `FootballDataOrgClient` optimizado para producción sobre el plan gratuito de `football-data.org` v4 (10 req/min): caché de metadatos de competición (6 h, alimentado también desde `/standings`), ventana de fechas en `fetchMatches` (`-7d` a `+14d`), soporte completo de tablas multi-grupo (`GROUP_A..H` → `Grupo A..H`) y espera cortés (*pacing*) en `enforceQuota()` para sincronizar las 5 ligas sin disparar `429` ni abortar el ciclo.
- `.env.production.example` actualizado recomendando `APP_PROVIDER_MODE=football-data`, `APP_TRACKED_COMPETITIONS=PL,CLI,PD,CL,SA` y `APP_POLLING_LIVE_MS=20000` en Railway.

### Fixed
- Cambio limpio de proveedor (`espn-live` → `football-data-org`) sobre bases de datos existentes: `Competition.adoptProvider` + `SyncService.bootstrapOnStartup` y consultas acotadas al proveedor activo en `QueryService` evitan partidos duplicados, tablas mezcladas o competiciones obsoletas de proveedores previos.

## [0.4.1] - 2026-11-30

### Changed
- `SyncService` ahora ejecuta todas las llamadas HTTP externas fuera de transacciones DB (usando `TransactionTemplate` solo para los upserts locales) para evitar retener conexiones HikariCP durante latencia o timeouts de proveedores externos.
- `LiveStreamService` ahora despacha broadcasts y heartbeats SSE de forma asíncrona sobre un pool daemon acotado (`ThreadPoolExecutor`) con sincronización por suscriptor y apagado limpio en `@PreDestroy`.
- `QueryService` elimina consultas N+1 cargando temporadas activas (`SeasonRepository.findByCompetitionIdInAndCurrentTrueOrderByStartDateDesc`) y estadísticas de partidos (`MatchStatisticRepository.findByMatchIdIn`) en lote con `@EntityGraph`.

### Fixed
- `SyncLogService` persiste el ciclo de vida de `SyncLog` (`RUNNING`/`SUCCESS`/`FAILED`) usando `Propagation.REQUIRES_NEW`, garantizando auditoría de fallos aunque la transacción principal haga rollback.
- Reconciliación automática de partidos atascados en `IN_PLAY`/`PAUSED` cuando desaparecen de `fetchLiveMatches()`: nuevo `FootballDataProvider.fetchMatch` (`GET /matches/{id}` en `FootballDataOrgClient`), fallback por competición (`fetchMatches`), red de seguridad tras >4 h y salvaguarda en `AdaptivePollingScheduler`.
- Corregido el filtro combinado `status` + `matchday` en `QueryService.getMatchesByCompetition` (`MatchRepository.findByCompetitionCodeIgnoreCaseAndStatusAndMatchdayOrderByUtcDateAsc`).
- Cierre explícito (`completeWithError`) de `SseEmitter` desconectados en `LiveStreamService` para evitar fugas de contextos asíncronos.
- Nueva cobertura de tests (`SyncAndQueryOptimizationsTest`, `LiveStreamServiceTest`, `AdaptivePollingSchedulerTest` y `FootballDataOrgClientTest`, 30 tests totales).

## [0.4.0] - 2026-11-30

### Added
- Nuevo endpoint `GET /api/v1/matches/{id}/details` (`MatchDetailResponse`) con Match Center completo: 4 categorías / hasta 28 estadísticas avanzadas (`ATTACK`, `PASSING`, `DEFENSE`, `DISCIPLINE`), cronología de eventos (`GOAL`, `PENALTY_GOAL`, `OWN_GOAL`, `YELLOW_CARD`, `SECOND_YELLOW`, `RED_CARD`, `SUBSTITUTION`, `VAR`, `HALFTIME`, `FULLTIME`), alineaciones con formación táctica (`starters` / `substitutes`), ficha del encuentro (`venue`, `attendance`, `referee`) y previa de últimos 5 partidos con marcador en perspectiva propia y competición.
- Nuevo endpoint `GET /api/v1/competitions/{code}/leaders` (`CompetitionLeadersResponse`) con Top 15 goleadores y Top 15 asistidores por competición.
- `MatchInsightsService` con caché TTL acotada (`20s` en vivo, `5m` próximos, `6h` finalizados, `15m` líderes) y degradación elegante a estadísticas persistidas en BD.
- Documentación OpenAPI/Swagger actualizada para los nuevos endpoints y cobertura de tests en `EspnFootballClientTest` y `SecurityAndApiIntegrationTest`.

## [0.3.0] - 2026-11-30

### Added
- Migración Flyway `V2__standings_groups_and_zones.sql` agregando `group_name`, `group_order`, `zone_code`, `zone_label` e índice `(season_id, group_order, position)` en `standings`.
- `StandingZone` y `StandingZoneResolver` para resolver zonas de clasificación y descenso desde metadatos oficiales `entry.note` de ESPN con reglas de respaldo por liga (`CHI`, `ARG`, `MLS`, `CLI`, `CL`, `PL`, `PD`, `SA`, `BL1`).
- Exposición retrocompatible de `groupName`, `groupOrder`, `zoneCode` y `zoneLabel` en `StandingResponse` (`/api/v1/competitions/{code}/standings` y SSE `standings-update`).
- Tests unitarios y de integración en `StandingZoneResolverTest`, `EspnFootballClientTest` y `SecurityAndApiIntegrationTest`.

### Changed
- `EspnFootballClient` calcula los últimos 5 partidos (`form`, orden cronológico antiguo → más reciente) exclusivamente desde partidos finalizados (`state = "post"`) de la temporada activa de cada liga (con caché TTL de 10 min), evitando la contaminación de `competitor.form` que mezcla copas y torneos internacionales.
- `StandingRepository`, `QueryService` y `SyncService` ordenan tablas por `(groupOrder ASC, position ASC)` y limpian automáticamente valores heredados inválidos en `standings.form`.

### Fixed
- Corregido el bug de ordenamiento alfabético en ligas multi-conferencia/zona (`MLS`, `ARG`) donde `EspnFootballClient` asignaba posiciones secuenciales artificiales en vez de usar `stats.rank` real por grupo.
- Localización limpia de nombres de grupo/conferencia (`Conferencia Este/Oeste`, `Zona A/B`, `Grupo A..H`).

## [0.2.0] - 2026-11-30

### Added
- Soporte en `EspnFootballClient` para **Primera División de Chile (`CHI` / `chi.1`)**, **Liga Profesional Argentina (`ARG` / `arg.1`)** y **MLS (`MLS` / `usa.1`)**.
- Documentación interactiva **OpenAPI 3 / Swagger UI** (`springdoc-openapi-starter-webmvc-ui:3.2.1`) en `/swagger-ui.html` y `/v3/api-docs`, con esquema de seguridad `X-API-Key` y toggle `APP_SWAGGER_ENABLED`.
- Campo `"version"` en `GET /api/v1/health` alimentado automáticamente desde `build.gradle` vía `springBoot { buildInfo() }`.
- Cobertura de tests para `RateLimitFilter`, nuevas ligas ESPN, truncamiento de `tla`, Swagger/OpenAPI y manejo integral de errores HTTP.

### Changed
- `APP_TRACKED_COMPETITIONS` por defecto ampliado a `PL,CLI,CHI,ARG,MLS,PD,CL,SA`.
- Timeouts HTTP de conexión (`5s`) y lectura (`10s`) configurados en `EspnFootballClient` y `FootballDataOrgClient`.
- Pool de scheduler aumentado a `spring.task.scheduling.pool.size=4` para aislar polling y heartbeat SSE.
- `GlobalExceptionHandler` ampliado con RFC 7807 `ProblemDetail` para `400` (validación/JSON/parámetros), `404` (`NoResourceFoundException`), `405`, `409` (`DataIntegrityViolationException`), `415`, `502`, `500` y manejo silencioso de desconexiones SSE (`AsyncRequestNotUsableException`).

### Fixed
- `SyncService.bootstrapOnStartup()` ahora detecta y sincroniza automáticamente cualquier competición nueva que falte en PostgreSQL (no solo cuando la BD está vacía) e invoca `syncCompetition` a través del proxy Spring.
- `AdaptivePollingScheduler` aísla errores por competición para que el fallo de una liga no bloquee las demás.
- `RateLimitFilter` ahora purga ventanas vencidas (evitando crecimiento ilimitado en memoria) y utiliza `request.getRemoteAddr()` junto a `server.forward-headers-strategy=framework` (igual en `LiveStreamController`) para evitar spoofing de `X-Forwarded-For`.
- Truncamiento defensivo en `EspnFootballClient` para `tla`, `shortName`, `name`, `areaName`, `emblemUrl` y `form` conforme a los límites de esquema PostgreSQL.

## [0.1.0] - 2026-11-28

### Added
- Backend inicial Spring Boot 4.2 + Java 25 + PostgreSQL 16 + Flyway (`V1__init_schema.sql`), proveedor ESPN Soccer / `football-data.org` / simulador en vivo, SSE en tiempo real y configuración de despliegue en Railway.
