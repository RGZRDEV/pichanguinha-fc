# Session Handoff — `pichanguinha-fc`

> Documento vivo de continuidad entre **MacBook (macOS)** y **PC de escritorio (Windows)**. Mantener siempre rutas relativas y sin credenciales.

## Estado Actual

- **Última actualización:** 2026-11-30 (desde Windows)
- **Estado de Git:**
  - Rama activa: `develop` (sincronizada con `origin/develop`)
  - Última release estable en `main`: **`v0.4.1`**
  - Ramas publicadas en GitHub: `feat/standings-groups-zones`, `feat/match-center-and-stats`, `fix/backend-p1-optimizations`
- **Último hito:** Release **`v0.4.1`** — Optimizaciones P1 del backend: HTTP externo fuera de `@Transactional` (HikariCP), `SyncLog` con `REQUIRES_NEW`, reconciliación de partidos atascados en `IN_PLAY`, eliminación de consultas N+1 + filtro combinado `status`+`matchday`, broadcast SSE asíncrono y 30 tests en verde.

## Completado Recientemente

- **`v0.4.1` — Optimizaciones P1 de Backend (`fix/backend-p1-optimizations`):**
  - `src/main/java/com/rigozdev/pichanguinha_fc/service/SyncService.java` + `SyncLogService.java`: llamadas HTTP externas movidas fuera de transacciones DB usando `TransactionTemplate` solo para persistencia local; auditoría `SyncLog` en transacciones independientes (`Propagation.REQUIRES_NEW`).
  - `FootballDataProvider.java` + `FootballDataOrgClient.java` + `SyncService.java` + `AdaptivePollingScheduler.java`: reconciliación de partidos atascados en `IN_PLAY`/`PAUSED` cuando desaparecen de `fetchLiveMatches()` vía `GET /matches/{id}`, fallback por competición y corte de seguridad >4 h.
  - `QueryService.java` + `MatchRepository.java` + `MatchStatisticRepository.java` + `SeasonRepository.java`: carga batch con `@EntityGraph` eliminando N+1 de temporadas y estadísticas + soporte para filtro combinado `status` + `matchday`.
  - `LiveStreamService.java`: broadcast y heartbeat SSE asíncronos sobre pool daemon acotado + cierre explícito (`completeWithError`) de emitters fallidos.
  - Tests ampliados a 30 pruebas en verde (`SyncAndQueryOptimizationsTest`, `LiveStreamServiceTest`, `AdaptivePollingSchedulerTest`, `FootballDataOrgClientTest`).
- **`v0.4.0` — Match Center y Estadísticas de Liga (`feat/match-center-and-stats`):**
  - `src/main/java/com/rigozdev/pichanguinha_fc/dto/MatchDetailResponse.java` y `CompetitionLeadersResponse.java`: contratos Java `record` documentados en Swagger.
  - `src/main/java/com/rigozdev/pichanguinha_fc/client/EspnFootballClient.java` y `SimulatedLiveProvider.java`: parsing de `summary?event={id}` (4 categorías / 28 estadísticas, `keyEvents`, `rosters`, `gameInfo`, `lastFiveGames`) y `/{slug}/statistics` (Top 15 goleadores y asistidores).
  - `src/main/java/com/rigozdev/pichanguinha_fc/service/MatchInsightsService.java` + `MatchController.java` + `CompetitionController.java`: caché TTL acotada con fallback a estadísticas persistidas.
- **`v0.3.0` — Tablas multi-grupo, zonas de clasificación y rachas puras por liga (`feat/standings-groups-zones`):**
  - Migración `src/main/resources/db/migration/V2__standings_groups_and_zones.sql`, `StandingZoneResolver.java` y ordenamiento real por `stats.rank` con rachas puras por liga.

## Pendientes Priorizados (Backlog Técnico)

### Próximo Hito Funcional
- **Cuentas de usuario, registro e inicio de sesión (Auth):**
  - Crear nueva rama `feat/auth-accounts` desde `develop` (coordinado con `pichanguinha-fc-web`).
  - Diseñar migración Flyway **`V3__*.sql`** (tablas `users`, roles, refresh tokens / favoritos si aplica — **no usar `V2`**, ya está ocupada por standings).
  - Implementar estrategia híbrida recomendada (Access JWT corto en memoria + Refresh Token rotativo hasheado en BD / cookie `HttpOnly`, contraseñas con `BCrypt`/`Argon2`).
  - Adaptar `SecurityConfig.java` (CORS con `Authorization`, métodos `PUT`/`PATCH`/`DELETE`, `allowCredentials` si aplica, convivencia de JWT + `X-API-Key` admin) y endpoints `/api/v1/auth/**` con rate limiting estricto y tests de seguridad.

### P2 — Calidad y CI/CD
- Agregar GitHub Actions (`.github/workflows/ci.yml`) ejecutando `./gradlew test`.
- Verificar en Railway que `APP_TRACKED_COMPETITIONS` incluya `PL` al inicio (`PL,CLI,CHI,ARG,MLS,PD,CL,SA`) y que `PL` se haya resincronizado tras los despliegues.

## Decisiones Técnicas Vigentes

- **Flujo Git obligatorio:** cada nueva feature/fix se desarrolla en una rama descriptiva (`feat/*`, `fix/*`) creada desde `develop`, se publica en GitHub (`git push -u origin ...`), luego se integra con `--no-ff` a `develop` y finalmente con `--no-ff` a `main` + tag SemVer anotado.
- **Versionado independiente:** SemVer `MAJOR.MINOR.PATCH` propio del backend en `build.gradle` + `CHANGELOG.md` + `/api/v1/health` (`springBoot { buildInfo() }`), manteniendo `/api/v1` estable para cambios retrocompatibles.
- No sincronizar `~/.gemini/antigravity-cli` vía nube entre macOS y Windows; toda la continuidad vive en Git (`AGENTS.md` + `docs/HANDOFF.md`).

## Próximo Paso Exacto al Retomar

1. Revisar y avanzar el backlog P2 del frontend (`pichanguinha-fc-web`) si corresponde.
2. Diseñar y planificar (`/plan`) el módulo de **cuentas, registro, login, autenticación y autorización** sobre `feat/auth-accounts` desde `develop` (Flyway `V3__*.sql`, hashing de contraseñas, JWT + refresh tokens y adaptación de `SecurityConfig`).
