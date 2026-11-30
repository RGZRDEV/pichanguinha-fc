# Session Handoff — `pichanguinha-fc`

> Documento vivo de continuidad entre **MacBook (macOS)** y **PC de escritorio (Windows)**. Mantener siempre rutas relativas y sin credenciales.

## Estado Actual

- **Última actualización:** 2026-11-30 (desde Windows)
- **Estado de Git:**
  - Rama activa: `develop` (sincronizada con `origin/develop`, base `096b0f1` + plan de Auth en `docs/plans/auth-accounts-plan.md`)
  - Última release estable en `main`: **`v0.4.1`** (`17f9668`)
  - Ramas publicadas en GitHub: `feat/standings-groups-zones`, `feat/match-center-and-stats`, `fix/backend-p1-optimizations`
- **Último hito:** Release **`v0.4.1`** desplegada a `main` (optimizaciones P1 del backend + 30 tests en verde) y **plan de implementación de Auth** documentado en `docs/plans/auth-accounts-plan.md` listo para revisión y aprobación antes de codificar.

## Completado Recientemente

- **Planificación del módulo de Usuarios y Auth (`docs/plans/auth-accounts-plan.md`):**
  - Diseño integral de Flyway `V3__create_auth_and_favorites.sql`, `BCrypt(12)`, JWT HS256 corto (`15m`) + Refresh Token rotativo (`HttpOnly`) con detección de reuso, roles `USER`/`ADMIN`, perfil, equipos favoritos, sesiones activas, recuperación de contraseña y 2FA TOTP (RFC 6238 + AES-256-GCM).
- **`v0.4.1` — Optimizaciones P1 de Backend (`fix/backend-p1-optimizations`):**
  - `src/main/java/com/rigozdev/pichanguinha_fc/service/SyncService.java` + `SyncLogService.java`: HTTP externo fuera de transacciones DB (`TransactionTemplate`) y `SyncLog` en `Propagation.REQUIRES_NEW`.
  - `FootballDataProvider.java` + `FootballDataOrgClient.java` + `SyncService.java` + `AdaptivePollingScheduler.java`: reconciliación de partidos atascados en `IN_PLAY`/`PAUSED`.
  - `QueryService.java` + repositorios: carga batch con `@EntityGraph` eliminando N+1 + filtro combinado `status` + `matchday`.
  - `LiveStreamService.java`: broadcast y heartbeat SSE asíncronos + cierre explícito de emitters fallidos.
  - 30 tests en verde (`SyncAndQueryOptimizationsTest`, `LiveStreamServiceTest`, `AdaptivePollingSchedulerTest`, `FootballDataOrgClientTest`).
- **`v0.4.0` — Match Center y Estadísticas de Liga (`feat/match-center-and-stats`):**
  - `GET /api/v1/matches/{id}/details` (`MatchDetailResponse`) y `GET /api/v1/competitions/{code}/leaders` (`CompetitionLeadersResponse`) con caché TTL en `MatchInsightsService.java`.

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
- Verificar en Railway que `APP_TRACKED_COMPETITIONS` incluya `PL` al inicio (`PL,CLI,CHI,ARG,MLS,PD,CL,SA`).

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
