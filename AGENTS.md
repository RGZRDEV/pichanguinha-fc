# AGENTS.md — `pichanguinha-fc` (Backend)

Contexto y reglas permanentes del repositorio **Pichanguinha FC Backend** para trabajar de forma consistente en **macOS** y **Windows**.

## Resumen del Proyecto

API backend de marcadores de fútbol en tiempo real, estadísticas de partidos y tablas de posiciones. Consume datos externos (ESPN Soccer por defecto, `football-data.org` v4 opcional o simulador en memoria), persiste estado normalizado en PostgreSQL y emite eventos **Server-Sent Events (SSE)** tras cada commit transaccional.

- **Frontend asociado:** repositorio hermano `pichanguinha-fc-web` (React 19 + TypeScript + Vite en Vercel).
- **Producción:** Railway (`Dockerfile` multi-stage + PostgreSQL 16).
- **Competencias por defecto (`APP_TRACKED_COMPETITIONS`):** `PL,CLI,CHI,ARG,MLS,PD,CL,SA`.

## Stack y Arquitectura

- **Runtime / Framework:** Java 25, Spring Boot `4.2.0` (Spring Framework 7 / Spring Security 7), Gradle Wrapper `9.9.2`.
- **Persistencia:** Spring Data JPA + Hibernate (`ddl-auto=validate`, `open-in-view=false`) + Flyway (`src/main/resources/db/migration/V1__init_schema.sql`).
- **Paquetes principales (`src/main/java/com/rigozdev/pichanguinha_fc/`):**
  - `client/`: Strategy de proveedores (`FootballDataProvider`, `ProviderRegistry`, `EspnFootballClient`, `FootballDataOrgClient`, `SimulatedLiveProvider`).
  - `config/`: `AppProperties`, `SecurityConfig` (default-deny, CORS, headers), `ApiKeyAuthFilter` (`X-API-Key` en tiempo constante), `RateLimitFilter`.
  - `controller/`: REST `/api/v1/health`, `/competitions`, `/matches`, `/admin/**` y SSE `/api/v1/stream/matches`.
  - `service/`: `SyncService`, `AdaptivePollingScheduler`, `LiveStreamService` (`@TransactionalEventListener(AFTER_COMMIT)`), `QueryService`, `DtoMapper`.
  - `entity/`, `repository/`, `dto/`, `exception/`: entidades JPA, repos con `@EntityGraph`, DTOs como Java `record`, errores RFC 7807 `ProblemDetail`.

## Comandos Multiplataforma

- **Levantar PostgreSQL local:** `docker compose up -d`
- **Tests:**
  - macOS / Linux: `./gradlew test`
  - Windows (PowerShell/CMD): `.\gradlew.bat test`
- **Ejecutar en desarrollo:**
  - macOS / Linux: `./gradlew bootRun`
  - Windows: `.\gradlew.bat bootRun`
- **Compilar JAR:**
  - macOS / Linux: `./gradlew bootJar`
  - Windows: `.\gradlew.bat bootJar`

## Convenciones y Reglas Obligatorias

1. **Ramas Git y Versionado:**
   - Trabajar en `develop` (o ramas `feat/*`, `fix/*`, `wip/*` desde `develop`). Integrar a `main` solo tras pasar pruebas.
   - **Versionado SemVer independiente del frontend:** actualizar `version` en `build.gradle` (inyectada automáticamente en `GET /api/v1/health` y OpenAPI vía `springBoot { buildInfo() }`) y documentar cambios en `CHANGELOG.md`. Mantener estable el prefijo `/api/v1` para cambios retrocompatibles y etiquetar releases estables en `main` con tags anotados `vMAJOR.MINOR.PATCH`.
2. **Estilo y persistencia:**
   - Usar Java `record` para DTOs y propiedades inmutables (no agregar Lombok sin acuerdo previo).
   - Mantener `spring.jpa.open-in-view=false` y `spring.jpa.hibernate.ddl-auto=validate`; todo cambio de esquema debe ir en una nueva migración Flyway `V<n>__*.sql` (nunca editar `V1__init_schema.sql` ya aplicada).
   - Usar `@EntityGraph` o consultas batch para evitar consultas N+1.
3. **Seguridad y portabilidad:**
   - Nunca commitear `.env`, API keys ni credenciales; actualizar `.env.example` cuando se agreguen variables.
   - Mantener finales de línea `LF` (excepto `*.bat`/`*.cmd` en `CRLF`) y preservar el bit ejecutable de `gradlew`.
   - Usar siempre **rutas relativas** en documentación y notas de sesión (nunca `/Users/...` ni `C:\Users\...`).

## Continuidad entre Equipos (macOS ↔ Windows)

- Al iniciar una sesión cuando el usuario pida retomar trabajo o consultar estado, lee primero `docs/HANDOFF.md` y revisa `git status` + `git log -n 5`.
- Al cerrar una sesión para cambiar de computadora, usa la skill `session-handoff` (`.agents/skills/session-handoff/SKILL.md`) para actualizar `docs/HANDOFF.md` antes del commit y push.
