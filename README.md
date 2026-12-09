# Pichanguinha FC — Core Backend API

Backend en **Java 25 + Spring Boot 4.2 + PostgreSQL 16/18** que ingiere, consolida y transmite **en tiempo real (SSE)** resultados, estadísticas, Match Center completo, tablas de posiciones con reconciliación inmediata y seguimiento de equipos favoritos para **9 competiciones**.

## Entornos en Producción

| Componente | URL en producción | Plataforma |
| :--- | :--- | :--- |
| **Aplicación Web (Frontend)** | https://www.pichanguinha.dev | Vercel |
| **Core API Health Check** | https://api.pichanguinha.dev/api/v1/health | Railway (`Postgres`) |
| **Swagger UI (OpenAPI)** | https://api.pichanguinha.dev/swagger-ui.html | Railway |
| **Microservicio Auth** | https://auth.pichanguinha.dev/api/v1/health | Railway (`PostgresAuth`) |
| **JWKS Público (`RS256`)** | https://auth.pichanguinha.dev/.well-known/jwks.json | Railway |

- **Frontend Web:** https://github.com/RGZRDEV/pichanguinha-fc-web
- **Servicio Auth:** https://github.com/RGZRDEV/pichanguinha-auth
- **Guía de despliegue y variables:** [`DEPLOY.md`](./DEPLOY.md)
- **Estrategia de entornos (Local / Staging / Producción):** [`docs/ENVIRONMENTS.md`](./docs/ENVIRONMENTS.md)

## Competiciones Soportadas

`PL` (Premier League) · `CLI` (CONMEBOL Libertadores) · `CHI` (Liga de Primera Chile) · `ARG` (Liga Profesional Argentina) · `MLS` (Major League Soccer) · `PD` (La Liga) · `CL` (UEFA Champions League) · `SA` (Serie A) · `BL1` (Bundesliga).

## Arquitectura y Capacidades Clave

- **Proveedores intercambiables:** `api-football` (API-Football v3 Pro en producción con stats avanzadas/`xG`, alineaciones y eventos), `espn` (datos reales sin API key en desarrollo local), `football-data` (v4 gratuito) y `simulated` (demo interactiva).
- **Tiempo real (`SSE`) + Polling adaptativo:** `AdaptivePollingScheduler` alterna entre modo `LIVE`, `KICKOFF_WATCH` e `IDLE`, emitiendo eventos `match-update` y `standings-update` por `text/event-stream` después del commit en PostgreSQL.
- **Reconciliación post-partido (`StandingsReconciliationService`):** proyecta al instante puntos, goles y posición al finalizar un partido aunque el proveedor externo tarde en consolidar `/standings`, evitando doble conteo al detectar `playedGames > baseline`.
- **Resource Server `RS256` vía JWKS:** `JwksJwtVerifier` + `JwtAuthFilter` validan Access Tokens de `pichanguinha-auth` de forma perezosa y stateless sin bloquear el arranque.
- **Migraciones Flyway (`V1..V3`):** esquema base (`V1`), zonas y grupos (`V2`), y `user_favorite_teams` (`V3`).
- **Seguridad:** CORS estricto, cabeceras seguras, rate limiting por IP, límites SSE concurrentes y errores **RFC 7807 (`application/problem+json`)**.

## Mapa de Endpoints (`/api/v1`)

| Método | Ruta | Seguridad | Descripción |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/health` | Público | Estado, versión, proveedor activo, `liveMatches`, `sseClients` y telemetría de polling |
| `GET` | `/api/v1/competitions` | Público | Lista de ligas sincronizadas en PostgreSQL |
| `GET` | `/api/v1/competitions/{code}/matches` | Público | Partidos y estadísticas (`?status=`, `?matchday=`) |
| `GET` | `/api/v1/competitions/{code}/standings` | Público | Tabla oficial reconciliada (con grupos y zonas) |
| `GET` | `/api/v1/competitions/{code}/leaders` | Público | Máximos goleadores y asistidores (caché 30 min) |
| `GET` | `/api/v1/matches/live` | Público | Todos los partidos actualmente en juego |
| `GET` | `/api/v1/matches/{id}` | Público | Ficha básica de un partido |
| `GET` | `/api/v1/matches/{id}/details` | Público | Match Center completo (estadísticas, cronología de goles/tarjetas, alineaciones, previa) |
| `GET` | `/api/v1/teams?q=...&limit=25` | Público | Búsqueda de clubes sincronizados por nombre o sigla |
| `GET` | `/api/v1/stream/matches?competition=` | Público | Stream **SSE** (`connected`, `match-update`, `standings-update`) |
| `GET` | `/api/v1/me/favorites/teams` | Bearer JWT | Equipos favoritos del usuario autenticado |
| `PUT` | `/api/v1/me/favorites/teams/{teamId}` | Bearer JWT | Agrega equipo a favoritos (idempotente) |
| `DELETE` | `/api/v1/me/favorites/teams/{teamId}` | Bearer JWT | Quita equipo de favoritos (idempotente) |
| `GET` | `/api/v1/me/favorites/matches` | Bearer JWT | Agenda y marcadores de equipos seguidos |
| `POST` | `/api/v1/admin/sync/competitions/{code}` | `X-API-Key` o JWT `ADMIN` | Sincroniza una liga completa |
| `POST` | `/api/v1/admin/sync/live` | `X-API-Key` o JWT `ADMIN` | Sincroniza partidos en vivo |
| `POST` | `/api/v1/admin/simulator/tick` | `X-API-Key` o JWT `ADMIN` | Avanza simulación (solo modo `simulated`) |

## Puesta en Marcha Local

1. Copia `.env.example` a `.env` (ignorado por Git; nunca subas credenciales reales).
2. Levanta PostgreSQL 16 + Adminer con Docker:
   ```bash
   docker compose up -d
   docker compose ps
   ```
   - PostgreSQL: `localhost:5432` · Adminer: `http://localhost:8081`
3. Ejecuta tests y arranca el backend:
   ```bash
   ./gradlew test
   ./gradlew bootRun
   ```
   - API: `http://localhost:8080/api/v1/health` · Swagger UI: `http://localhost:8080/swagger-ui.html`
