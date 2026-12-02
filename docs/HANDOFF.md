# Session Handoff — `pichanguinha-fc`

> Documento vivo de continuidad entre **MacBook (macOS)** y **PC de escritorio (Windows)**. Mantener siempre rutas relativas y sin credenciales.

## Estado Actual

- **Última actualización:** 2026-12-02 (desde macOS)
- **Estado de Git:**
  - Rama activa: `develop` (sincronizada con `origin/develop` y `main`)
  - Última release estable en `main`: **`v0.4.2`**
  - Ramas publicadas en GitHub: `feat/standings-groups-zones`, `feat/match-center-and-stats`, `fix/backend-p1-optimizations`, `fix/football-data-production-polling`
- **Último hito:** Release **`v0.4.2`** desplegada a `main` preparando producción en Railway para **`football-data.org` v4** (tras detectar bloqueo `403` de Akamai/ESPN en la IP de Railway), con pacing de cuota gratuita, cambio limpio de proveedor sin duplicados, modo `KICKOFF_WATCH` y telemetría de polling en `/api/v1/health`.

## Completado Recientemente

- **`v0.4.2` — Hardening de `football-data.org` v4, cambio limpio de proveedor y observabilidad (`fix/football-data-production-polling`):**
  - `src/main/java/com/rigozdev/pichanguinha_fc/client/FootballDataOrgClient.java`: caché de metadatos de competición (6 h), ventana de partidos `-7d/+14d`, tablas multi-grupo (`Grupo A..H`) y pacing de cuota gratuita (9 req/min).
  - `Competition.java`, `SyncService.java`, `QueryService.java` y repositorios: adopción limpia de proveedor y aislamiento por proveedor activo para migrar Railway desde `espn-live` a `football-data-org` sin duplicados ni ligas huérfanas.
  - `AdaptivePollingScheduler.java` + `HealthController.java`: modo `KICKOFF_WATCH` (60s cuando hay partidos arrancando) y objeto `polling` en `GET /api/v1/health`.
  - `.env.production.example`: plantilla Railway actualizada para `football-data` (`PL,CLI,PD,CL,SA`, `APP_POLLING_LIVE_MS=20000`).
- **Planificación del módulo de Usuarios y Auth (`docs/plans/auth-accounts-plan.md`):**
  - Diseño integral de Flyway `V3__create_auth_and_favorites.sql`, `BCrypt(12)`, JWT HS256 corto (`15m`) + Refresh Token rotativo (`HttpOnly`) con detección de reuso, roles `USER`/`ADMIN`, perfil, equipos favoritos, sesiones activas, recuperación de contraseña y 2FA TOTP (RFC 6238 + AES-256-GCM).
- **`v0.4.1` — Optimizaciones P1 de Backend (`fix/backend-p1-optimizations`):**
  - HTTP externo fuera de `@Transactional`, `SyncLog` en `REQUIRES_NEW`, reconciliación de partidos en vivo, eliminación de N+1 y SSE asíncrono.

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
