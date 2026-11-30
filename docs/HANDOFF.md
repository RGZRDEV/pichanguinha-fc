# Session Handoff — `pichanguinha-fc`

> Documento vivo de continuidad entre **MacBook (macOS)** y **PC de escritorio (Windows)**. Mantener siempre rutas relativas y sin credenciales.

## Estado Actual

- **Última actualización:** 2026-11-30 (desde Windows)
- **Estado de Git:**
  - Rama activa: `develop` (sincronizada con `origin/develop`)
  - Última release estable en `main`: **`v0.4.0`** (`3a60fb5` en `main`, `c54b092` en `develop`)
  - Ramas de feature publicadas en GitHub: `feat/standings-groups-zones`, `feat/match-center-and-stats`
- **Último hito:** Release **`v0.4.0`** desplegada a `main` — Match Center completo (`GET /api/v1/matches/{id}/details`) + Líderes de liga (`GET /api/v1/competitions/{code}/leaders`) con caché TTL y documentación Swagger/OpenAPI.

## Completado Recientemente

- **`v0.4.0` — Match Center y Estadísticas de Liga (`feat/match-center-and-stats`):**
  - `src/main/java/com/rigozdev/pichanguinha_fc/dto/MatchDetailResponse.java` y `CompetitionLeadersResponse.java`: contratos Java `record` documentados en Swagger.
  - `src/main/java/com/rigozdev/pichanguinha_fc/client/EspnFootballClient.java` y `SimulatedLiveProvider.java`: parsing de `summary?event={id}` (4 categorías / 28 estadísticas, `keyEvents` de goles/tarjetas/cambios/VAR, `rosters` con formación táctica, `gameInfo` estadio/árbitro/asistencia y `lastFiveGames` con marcador desde perspectiva del equipo y competición) y `/{slug}/statistics` (Top 15 goleadores y asistidores).
  - `src/main/java/com/rigozdev/pichanguinha_fc/service/MatchInsightsService.java` + `MatchController.java` + `CompetitionController.java`: caché TTL acotada (`20s` vivo / `5m` próximo / `6h` finalizado / `15m` líderes) con fallback a estadísticas persistidas.
- **`v0.3.0` — Tablas multi-grupo, zonas de clasificación y rachas puras por liga (`feat/standings-groups-zones`):**
  - Migración `src/main/resources/db/migration/V2__standings_groups_and_zones.sql` (`group_name`, `group_order`, `zone_code`, `zone_label`).
  - `StandingZone.java` + `StandingZoneResolver.java`: zonas desde `entry.note` oficial de ESPN con reglas de respaldo (`CHI`, `ARG`, `MLS`, `CLI`, `CL`, `PL`, `PD`, `SA`, `BL1`).
  - `EspnFootballClient.java`: ordenamiento real por `stats.rank` dentro de cada conferencia/zona/grupo y cálculo de últimos 5 partidos exclusivamente desde partidos `post` de la temporada activa (TTL 10 min).
- **`v0.2.0` — Nuevas ligas (`CHI`, `ARG`, `MLS`), Swagger OpenAPI y hardening:**
  - Soporte `CHI` (`chi.1`), `ARG` (`arg.1`) y `MLS` (`usa.1`), `APP_TRACKED_COMPETITIONS=PL,CLI,CHI,ARG,MLS,PD,CL,SA`, truncamiento defensivo y bootstrap incremental en `SyncService.java`.
  - Documentación Swagger/OpenAPI (`OpenApiConfig.java`, `/swagger-ui.html`, `/v3/api-docs`), manejo integral RFC 7807 en `GlobalExceptionHandler.java`, timeouts HTTP (`5s`/`15s`), `spring.task.scheduling.pool.size=4`, `RateLimitFilter.java` con purga de memoria y `request.getRemoteAddr()`, y campo `"version"` en `GET /api/v1/health`.

## Pendientes Priorizados (Backlog Técnico)

### Próximo Hito Funcional
- **Cuentas de usuario, registro e inicio de sesión (Auth):**
  - Crear nueva rama `feat/auth-accounts` desde `develop`.
  - Diseñar migración Flyway **`V3__*.sql`** (tablas `users`, roles, refresh tokens / favoritos si aplica — **no usar `V2`**, ya está ocupada por standings).
  - Adaptar `SecurityConfig.java` (CORS con `Authorization`, métodos `PUT`/`PATCH`/`DELETE`, `allowCredentials` si se usan cookies `HttpOnly`, y `authenticationEntryPoint` para JWT + `X-API-Key` admin).
  - Endpoints `/api/v1/auth/**` con rate limiting estricto y pruebas de seguridad.

### P1 — Optimizaciones de Backend Pendientes
- Sacar llamadas HTTP externas fuera de `@Transactional` en `src/main/java/com/rigozdev/pichanguinha_fc/service/SyncService.java`.
- Reconciliar partidos atascados en `IN_PLAY` cuando desaparecen de `fetchLiveMatches()` en `AdaptivePollingScheduler.java` y `FootballDataOrgClient.java`.
- Eliminar consultas N+1 de estadísticas y temporadas + corregir filtro combinado `status` + `matchday` en `QueryService.java`.
- Persistir `SyncLog` de fallos con `Propagation.REQUIRES_NEW` en `SyncService.java`.
- Hacer broadcast SSE asíncrono y cerrar emitters fallidos en `LiveStreamService.java`.

### P2 — Calidad y CI/CD
- Agregar GitHub Actions (`.github/workflows/ci.yml`) ejecutando `./gradlew test`.
- Verificar en Railway que `APP_TRACKED_COMPETITIONS` incluya `PL` al inicio (`PL,CLI,CHI,ARG,MLS,PD,CL,SA`) y que `PL` se haya resincronizado tras el deploy de `v0.4.0`.

## Decisiones Técnicas Vigentes

- **Flujo Git obligatorio:** cada nueva feature se desarrolla en una rama descriptiva `feat/<nombre-feature>` creada desde `develop`, se publica en GitHub (`git push -u origin feat/...`), luego se integra con `--no-ff` a `develop` y finalmente con `--no-ff` a `main` + tag SemVer anotado.
- **Versionado independiente:** SemVer `MAJOR.MINOR.PATCH` propio del backend en `build.gradle` + `CHANGELOG.md` + `/api/v1/health` (`springBoot { buildInfo() }`), manteniendo `/api/v1` estable para cambios retrocompatibles.
- No sincronizar `~/.gemini/antigravity-cli` vía nube entre macOS y Windows; toda la continuidad vive en Git (`AGENTS.md` + `docs/HANDOFF.md`).

## Próximo Paso Exacto al Retomar (en macOS)

1. Sincronizar local en macOS y verificar entorno:
   ```bash
   git checkout develop && git pull origin develop
   docker compose up -d
   ./gradlew test
   ```
2. Diseñar y planificar (`/plan`) el módulo de **cuentas, registro e inicio de sesión** sobre una nueva rama `feat/auth-accounts` desde `develop` (Flyway `V3__*.sql`, estrategia JWT vs cookies `HttpOnly`, roles `USER`/`ADMIN` y adaptación de `SecurityConfig`).
