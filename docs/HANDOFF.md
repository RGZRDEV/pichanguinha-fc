# Session Handoff — `pichanguinha-fc`

> Documento vivo de continuidad entre **MacBook (macOS)** y **PC de escritorio (Windows)**. Mantener siempre rutas relativas y sin credenciales.

## Estado Actual

- **Última actualización:** 2026-11-30 (desde Windows)
- **Rama activa:** `develop` (alineada con `main` en `v0.4.0`, rama `feat/match-center-and-stats` publicada en GitHub)
- **Último hito:** Release **`v0.4.0`** — Match Center completo (`GET /api/v1/matches/{id}/details` con 28 estadísticas agrupadas, cronología de eventos, alineaciones/formaciones, estadio/árbitro y previa de últimos 5) + Líderes de liga (`GET /api/v1/competitions/{code}/leaders` con Top 15 goleadores y asistidores) con caché TTL en `MatchInsightsService`.

## Completado Recientemente

- **Match Center y Estadísticas de Liga (`v0.4.0`):**
  - Nuevos DTOs `MatchDetailResponse` y `CompetitionLeadersResponse`, más `MatchInsightsService` con caché TTL acotada (`20s`/`5m`/`6h`/`15m`) y fallback a estadísticas persistidas.
  - `EspnFootballClient` y `SimulatedLiveProvider`: parsing de `summary?event={id}` (`boxscore`, `keyEvents`, `rosters`, `gameInfo`, `lastFiveGames` con marcador desde perspectiva del equipo y competición) y `/{slug}/statistics` (`goalsLeaders`/`assistsLeaders`).
  - Endpoints `GET /api/v1/matches/{id}/details` y `GET /api/v1/competitions/{code}/leaders` documentados en Swagger y cubiertos en `EspnFootballClientTest` y `SecurityAndApiIntegrationTest`.
- **Tablas multi-grupo, zonas de clasificación y rachas puras por liga (`v0.3.0`):**
  - Migración `V2__standings_groups_and_zones.sql` (`group_name`, `group_order`, `zone_code`, `zone_label`).
  - `StandingZone` + `StandingZoneResolver` (prioridad a `entry.note` oficial de ESPN + reglas de respaldo para `CHI`, `ARG`, `MLS`, `CLI`, `CL`, `PL`, `PD`, `SA`, `BL1`).
  - `EspnFootballClient`: ordenamiento por `stats.rank` real dentro de cada grupo/conferencia y cálculo de últimos 5 partidos exclusivamente desde partidos `post` de la temporada activa (TTL 10 min), descartando `competitor.form` mezclado entre torneos.
  - `SyncService`: limpieza de `form` heredados inválidos y ordenamiento `(groupOrder, position)`.
  - 19 tests en verde (`StandingZoneResolverTest`, `EspnFootballClientTest`, `SecurityAndApiIntegrationTest`, `RateLimitFilterTest`).
- **Nuevas ligas, Swagger OpenAPI y hardening (`v0.2.0`):**
  - `EspnFootballClient`: soporte para `CHI` (`chi.1`), `ARG` (`arg.1`) y `MLS` (`usa.1`), truncamiento defensivo según esquema PostgreSQL y timeouts HTTP (`5s` connect / `10s` read, igual en `FootballDataOrgClient`).
  - `SyncService.bootstrapOnStartup()`: detecta y sincroniza automáticamente competencias nuevas faltantes en PostgreSQL usando proxy Spring (`ObjectProvider<SyncService>`).
  - `AdaptivePollingScheduler`: aislamiento de errores por liga durante ciclos idle + `spring.task.scheduling.pool.size=4`.
- **Seguridad, errores RFC 7807, Swagger y versionado `0.2.0`:**
  - `RateLimitFilter` + `LiveStreamController`: purga periódica de ventanas vencidas en memoria y uso de `request.getRemoteAddr()` con `server.forward-headers-strategy=framework` (resistente a spoofing de `X-Forwarded-For`).
  - `GlobalExceptionHandler`: cobertura integral RFC 7807 (`400`, `404`/`NoResourceFoundException`, `405`, `409`, `415`, `502`, `500`) y manejo silencioso de desconexiones SSE (`AsyncRequestNotUsableException`).
  - `OpenApiConfig` + anotaciones OpenAPI en los 5 controladores (`springdoc-openapi-starter-webmvc-ui:3.2.1`) con esquema `X-API-Key` y toggle `APP_SWAGGER_ENABLED`.
  - Versionado independiente `0.2.0` (`build.gradle` + `springBoot { buildInfo() }`, campo `"version"` en `GET /api/v1/health`, `CHANGELOG.md` y regla en `AGENTS.md`).
  - Tests ampliados (`EspnFootballClientTest`, `RateLimitFilterTest`, `SecurityAndApiIntegrationTest`).

## Pendientes Priorizados (Backlog Técnico)

### Próximo Hito Funcional
- **Cuentas de usuario, registro e inicio de sesión (Auth):** diseñar esquema Flyway `V2__*.sql`, estrategia JWT/refresh cookie, adaptación de CORS (`Authorization` / `PUT`/`PATCH`/`DELETE` / `allowCredentials`) y endpoints `/api/v1/auth/**`.

### P0/P1 — Optimizaciones de Backend Pendientes
- Sacar llamadas HTTP externas fuera de `@Transactional` en `SyncService.java` para no retener conexiones HikariCP.
- Reconciliar partidos atascados en `IN_PLAY` cuando desaparecen de `fetchLiveMatches()` en `AdaptivePollingScheduler.java` y `FootballDataOrgClient.java`.
- Eliminar consultas N+1 de estadísticas y temporadas + corregir filtro combinado `status` + `matchday` en `QueryService.java`.
- Persistir `SyncLog` de fallos con `Propagation.REQUIRES_NEW` en `SyncService.java`.
- Evitar doble llamada al scoreboard de ESPN por ciclo en `EspnFootballClient.java`.
- Hacer broadcast SSE asíncrono y cerrar emitters fallidos en `LiveStreamService.java`.
- Agregar soporte o exclusión en `dev` para `CLI`/`CHI`/`ARG`/`MLS` en `SimulatedLiveProvider.java`.

### P2 — Calidad y CI/CD
- Agregar GitHub Actions (`.github/workflows/ci.yml`) ejecutando `./gradlew test`.
- Ampliar tests unitarios para `LiveStreamService` y `AdaptivePollingScheduler`.

## Decisiones Técnicas Vigentes

- Versionado **independiente** por repositorio (SemVer `MAJOR.MINOR.PATCH` en `build.gradle` + `CHANGELOG.md` + tags anotados en `main`), manteniendo `/api/v1` estable para cambios retrocompatibles.
- No sincronizar `~/.gemini/antigravity-cli` vía nube entre macOS y Windows; toda la continuidad vive en Git (`AGENTS.md` + `docs/HANDOFF.md`).
- Mantener despliegue *single-replica* en Railway por ahora.

## Próximo Paso Exacto al Retomar (en Windows o macOS)

1. Definir arquitectura del módulo de **cuentas, registro y login** (JWT vs cookies `HttpOnly`, roles `USER`/`ADMIN`, favoritos o personalización por usuario).
2. Integrar `develop` → `main` y crear tags `v0.2.0` cuando se decida desplegar esta versión a Railway y Vercel.
