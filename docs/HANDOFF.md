# Session Handoff — `pichanguinha-fc`

> Documento vivo de continuidad entre **MacBook (macOS)** y **PC de escritorio (Windows)**. Mantener siempre rutas relativas y sin credenciales.

## Estado Actual

- **Última actualización:** 2026-12-02 (desde macOS)
- **Estado de Git:**
  - Rama activa: `develop` (sincronizada con `origin/develop` y `main`)
  - Última release estable en `main`: **`v0.5.1`**
  - Ramas publicadas en GitHub: `feat/standings-groups-zones`, `feat/match-center-and-stats`, `fix/backend-p1-optimizations`, `fix/football-data-production-polling`, `feat/api-football-provider`, `fix/standings-finished-reconciliation`
- **Último hito:** Release **`v0.5.1`** desplegada a `main` corrigiendo la consistencia inmediata de tablas de posiciones tras partidos recién finalizados sobre `API-Football v3` mediante `StandingsReconciliationService` (línea base de `playedGames`, re-ranking por grupo, broadcast SSE forzado y descarte automático sin doble conteo al ponerse al día el proveedor; `43/43` tests en verde).

## Completado Recientemente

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

### P0 — Próximo Hito Funcional (Plan Listo, Pendiente de Aprobación)
- **Módulo de cuentas de usuario, Auth (JWT + Refresh `HttpOnly` + 2FA + Recovery), favoritos y roles (`feat/auth-accounts` desde `develop`):**
  - Plan completo en `docs/plans/auth-accounts-plan.md`.
  - **3 decisiones pendientes de confirmar al retomar:**
    1. Proxy REST `/api/:path*` → Railway en `vercel.json` para cookies `HttpOnly` `SameSite=Lax` (manteniendo SSE directo a Railway).
    2. Proveedor de email para recuperación en producción (`LoggingEmailSender` en local + **Resend** por HTTPS en Railway vs SMTP).
    3. Ritmo de entrega: 3 fases seguidas en `feat/auth-accounts` vs entrega/prueba fase por fase.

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
