# Session Handoff — `pichanguinha-fc`

> Documento vivo de continuidad entre **MacBook (macOS)** y **PC de escritorio (Windows)**. Mantener siempre rutas relativas y sin credenciales.

## Estado Actual

- **Última actualización:** 2026-12-08 (desde macOS)
- **Estado de Git:**
  - Rama activa: `develop` (sincronizada con `origin/develop` y `main`)
  - Última release estable en `main`: **`v0.6.2`**
  - Ramas publicadas en GitHub: `feat/standings-groups-zones`, `feat/match-center-and-stats`, `fix/backend-p1-optimizations`, `fix/football-data-production-polling`, `feat/api-football-provider`, `fix/standings-finished-reconciliation`, `fix/live-match-events-sync`, `feat/jwt-resource-server-favorites`, `docs/swagger-and-environments`, `docs/didactic-onboarding-swagger`
- **Entornos en vivo:**
  - Producción (`main`): `https://api.pichanguinha.dev` (`v0.6.x`, `api-football` Pro + `Postgres` + JWKS `https://auth.pichanguinha.dev/.well-known/jwks.json`)
  - Swagger UI: `https://api.pichanguinha.dev/swagger-ui.html`
- **Último hito:** Release **`v0.6.2`** con documentación didáctica multi-dispositivo (`README.md`, `docs/ENVIRONMENTS.md`) y anotación OpenAPI/Swagger completa de los 9 DTOs de respuesta (incluyendo records internos) y 7 controladores (`52/52` tests en verde).

## Completado Recientemente

- **`v0.6.2` — Onboarding didáctico + Swagger completo (`docs/didactic-onboarding-swagger`):**
  - `@Schema` completo en todos los DTOs de respuesta (`MatchDetailResponse` y sus 8 records internos incluidos) + `@Operation` enriquecido en todos los controladores + `README.md` multiplataforma (macOS/Linux y Windows PowerShell).
- **`v0.6.1` — Swagger descriptivo + Estrategia de Entornos (`docs/swagger-and-environments`):**
  - OpenAPI 3 con servidores auto-detectados, descripción de arquitectura y `@ApiResponses` completos en endpoints de equipos, favoritos y administración (`52/52` tests en verde).
  - Documentación completa de Local, Staging (`develop`) y Producción (`main`) en `README.md`, `DEPLOY.md` y `docs/ENVIRONMENTS.md`.
- **`v0.6.0` — Resource Server JWT RS256 + Equipos Favoritos (`feat/jwt-resource-server-favorites`):**
  - `security/JwksJwtVerifier.java` + `config/JwtAuthFilter.java` + `config/SecurityConfig.java`: validación de Access Tokens RS256 vía `/.well-known/jwks.json` con recarga perezosa y caché en memoria, CORS extendido para `PUT`/`DELETE`/`Authorization` y soporte dual `X-API-Key` o JWT `ADMIN` en `/api/v1/admin/**`.
  - `db/migration/V3__create_user_favorites.sql` + `FavoritesService` + `TeamController` + `FavoritesController`: búsqueda pública de equipos y gestión idempotente de favoritos/partidos por `user_id` (`52/52` tests en verde).
- **`v0.5.2` — Invalidación inmediata de eventos de gol en Centro del Partido (`fix/live-match-events-sync`):**
  - `src/main/java/com/rigozdev/pichanguinha_fc/service/MatchInsightsService.java` + `ApiFootballClient.java`: invalidación inmediata de `detailCache` al cambiar `homeScore`, `awayScore` o `status`, TTL corto de `5 s` cuando faltan eventos de gol respecto al marcador, y mapeo explícito de `MISSED_PENALTY`.
  - `src/test/java/com/rigozdev/pichanguinha_fc/service/MatchInsightsServiceTest.java` + `ApiFootballClientTest.java`: cobertura completa (`48/48` tests en verde).
- **`v0.5.1` — Reconciliación temporal de tablas para partidos recién finalizados (`fix/standings-finished-reconciliation`):**
  - `src/main/java/com/rigozdev/pichanguinha_fc/service/StandingsReconciliationService.java` + integración en `SyncService` y `QueryService`: evita que los puntos/posiciones caigan temporalmente al pasar un partido de `IN_PLAY` a `FINISHED` cuando `/standings` de API-Football tarda en actualizar, y evita doble conteo mediante verificación de `playedGames > baseline` + `FootballDataProvider.standingsIncludeLiveMatches()`.
  - `src/test/java/com/rigozdev/pichanguinha_fc/service/StandingsReconciliationServiceTest.java` + `SyncAndQueryOptimizationsTest.java`: cobertura unitaria e integración completa (`43/43` tests en verde).
- **`v0.5.0` — Proveedor oficial `API-Football v3` + Bundesliga (`feat/api-football-provider`):**
  - `src/main/java/com/rigozdev/pichanguinha_fc/client/ApiFootballClient.java` + `ProviderRegistry.java` + `AppProperties.java`: adaptador oficial completo para `api-sports.io` (`7,500 req/día`), live feed en 1 llamada (`/fixtures?live=all`), tablas multi-grupo con inversión de racha y zonas, Match Center completo (`/fixtures?id={id}`) y líderes (`/players/topscorers`, `/players/topassists`).
  - `src/test/java/com/rigozdev/pichanguinha_fc/client/ApiFootballClientTest.java`: cobertura unitaria de ligas, live, standings multi-grupo, Match Center y manejo de errores HTTP 200.
  - `.env.production.example` y `application.properties`: defaults actualizados a 9 ligas (`PL,CLI,CHI,ARG,MLS,PD,CL,SA,BL1`) y `APP_PROVIDER_MODE=api-football`.
- **`v0.4.2` — Hardening de `football-data.org` v4, cambio limpio de proveedor y observabilidad (`fix/football-data-production-polling`):**
  - Pacing de cuota gratuita, adopción limpia de proveedor sin duplicados, modo `KICKOFF_WATCH` y telemetría `polling` en `/api/v1/health`.
- **Planificación del módulo de Usuarios y Auth (`docs/plans/auth-accounts-plan.md`):**
  - Diseño integral de Flyway `V3__create_auth_and_favorites.sql`, `BCrypt(12)`, JWT + Refresh `HttpOnly`, roles `USER`/`ADMIN`, perfil, favoritos, recovery y 2FA TOTP.

## En Progreso / Pendientes Priorizados

### P0 — Próximo Hito Funcional
- **Fase 5 de `docs/plans/auth-accounts-plan.md`:** recuperación de contraseña (`LoggingEmailSender` / `Resend`) y 2FA TOTP en `pichanguinha-auth` + `pichanguinha-fc-web`, además del despliegue de `pichanguinha-auth` en Railway y configuración de `APP_AUTH_JWKS_URL` en producción.

### P2 — Calidad y CI/CD
- Agregar GitHub Actions (`.github/workflows/ci.yml`) en `pichanguinha-fc` ejecutando `./gradlew test` (ya contemplado dentro del plan `docs/plans/auth-accounts-plan.md`).
- Verificar en Railway que `APP_PROVIDER_MODE=api-football`, `API_FOOTBALL_API_KEY` y `APP_TRACKED_COMPETITIONS=PL,CLI,CHI,ARG,MLS,PD,CL,SA,BL1` estén configuradas correctamente.

## Decisiones Técnicas Vigentes

- **Flujo Git obligatorio:** cada nueva feature/fix se desarrolla en una rama descriptiva (`feat/*`, `fix/*`) creada desde `develop`, se publica en GitHub (`git push -u origin ...`), luego se integra con `--no-ff` a `develop` y finalmente con `--no-ff` a `main` + tag SemVer anotado.
- **Versionado independiente:** SemVer `MAJOR.MINOR.PATCH` propio del backend en `build.gradle` + `CHANGELOG.md` + `/api/v1/health`, manteniendo `/api/v1` estable para cambios retrocompatibles.
- **Flyway:** nunca editar `V1` ni `V2`; el módulo Auth usará **`V3__create_auth_and_favorites.sql`**.
- No sincronizar `~/.gemini/antigravity-cli` vía nube entre macOS y Windows; toda la continuidad vive en Git (`AGENTS.md` + `docs/HANDOFF.md` + `docs/plans/`).

## Próximo Paso Exacto al Retomar (en macOS o Windows)

1. Sincronizar `develop` y revisar el plan de Auth:
   ```bash
   git checkout develop && git pull origin develop
   ```
   Leer `docs/plans/auth-accounts-plan.md`.
2. Confirmar las **3 decisiones abiertas** del plan (proxy `vercel.json`, proveedor email Resend/SMTP, y entrega en 3 fases seguidas vs paso a paso).
3. Crear rama `feat/auth-accounts` desde `develop` en ambos repositorios (`pichanguinha-fc` y `pichanguinha-fc-web`) e iniciar la **Fase 1** del plan.
