# Guía de Despliegue y Entornos — `pichanguinha-fc` (Backend + PostgreSQL)

Esta guía documenta la estrategia de variables entre **Local**, **Staging (Pruebas)** y **Producción**, así como la configuración actual del ecosistema sobre **Railway + Vercel + Cloudflare**.

> Para el mapa coordinado de los 3 repositorios (`pichanguinha-fc`, `pichanguinha-auth`, `pichanguinha-fc-web`), revisa también [`docs/ENVIRONMENTS.md`](./docs/ENVIRONMENTS.md).

---

## 1. Arquitectura en Producción

| Servicio | URL en Producción | Plataforma | Base de datos |
| :--- | :--- | :--- | :--- |
| **Web (`pichanguinha-fc-web`)** | `https://www.pichanguinha.dev` | Vercel | — |
| **Core API (`pichanguinha-fc`)** | `https://api.pichanguinha.dev` | Railway (Docker Java 25) | `Postgres` (Railway) |
| **Auth API (`pichanguinha-auth`)** | `https://auth.pichanguinha.dev` | Railway (Docker Java 25) | `PostgresAuth` (Railway) |
| **DNS** | `pichanguinha.dev` | Cloudflare (**Solo DNS / nube gris**) | — |

---

## 2. Matriz Comparativa de Variables (Local vs Staging vs Producción)

Nunca subas archivos `.env` reales a GitHub (`.gitignore` los bloquea y solo versiona `.env.example` / `.env.production.example`).

| Variable | Local (`.env`) | Staging (`develop` en Railway) | Producción (`main` en Railway) |
| :--- | :--- | :--- | :--- |
| `PORT` / `SERVER_PORT` | `8080` | Automático de Railway (`8080`) | Automático de Railway (`8080`) |
| `POSTGRES_HOST` | `localhost` | `${{PostgresStaging.PGHOST}}` | `${{Postgres.PGHOST}}` |
| `POSTGRES_PORT` | `5432` | `${{PostgresStaging.PGPORT}}` | `${{Postgres.PGPORT}}` |
| `POSTGRES_DB` | `pichanguinha_fc` | `${{PostgresStaging.PGDATABASE}}` | `${{Postgres.PGDATABASE}}` |
| `POSTGRES_USER` | `pichanguinha` | `${{PostgresStaging.PGUSER}}` | `${{Postgres.PGUSER}}` |
| `POSTGRES_PASSWORD` | Local dev password | `${{PostgresStaging.PGPASSWORD}}` | `${{Postgres.PGPASSWORD}}` |
| `APP_ADMIN_API_KEY` | Clave local de prueba | Clave aleatoria dedicada Staging | Clave aleatoria de 32+ bytes |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | URL Preview de Vercel (`develop`) | `https://pichanguinha.dev,https://www.pichanguinha.dev,https://pichanguinha-fc-web.vercel.app` |
| `APP_PROVIDER_MODE` | `espn` o `simulated` | `espn` o `simulated` *(0 consumo de cuota Pro)* | **`api-football`** |
| `API_FOOTBALL_API_KEY` | Opcional / vacío | Vacío (salvo prueba puntual) | Key oficial api-sports.io Pro |
| `APP_TRACKED_COMPETITIONS` | `PL,CLI,CHI,ARG,MLS,PD,CL,SA,BL1` | `PL,CLI,CHI,ARG,MLS,PD,CL,SA,BL1` | `PL,CLI,CHI,ARG,MLS,PD,CL,SA,BL1` |
| `APP_POLLING_LIVE_MS` | `15000` | `20000` | `20000` |
| `APP_POLLING_IDLE_MS` | `900000` | `900000` | `900000` |
| `APP_AUTH_JWKS_URL` | `http://localhost:8082/.well-known/jwks.json` | URL JWKS de Auth Staging | **`https://auth.pichanguinha.dev/.well-known/jwks.json`** |
| `APP_AUTH_ISSUER` | `pichanguinha-auth` | `pichanguinha-auth` | `pichanguinha-auth` |
| `APP_AUTH_AUDIENCE` | `pichanguinha-fc` | `pichanguinha-fc` | `pichanguinha-fc` |

---

## 3. Despliegue en Railway (`pichanguinha-fc`)

1. Conecta el repositorio `RGZRDEV/pichanguinha-fc` en Railway indicando la rama (`main` para producción, `develop` para staging).
2. Railway usa `railway.toml` y `Dockerfile` (Java 25 Alpine + healthcheck en `/api/v1/health`).
3. Flyway ejecuta automáticamente `V1__init_schema.sql`, `V2__standings_groups_and_zones.sql` y `V3__create_user_favorites.sql`.
4. En **Settings → Networking**, asocia **`api.pichanguinha.dev`** al puerto **`8080`** y crea su `CNAME` + `TXT` en Cloudflare en modo **Solo DNS (nube gris)**.

---

## 4. Verificación Post-Despliegue

1. `GET https://api.pichanguinha.dev/api/v1/health` → `status: "UP"`, `provider: "api-football"`.
2. `GET https://api.pichanguinha.dev/swagger-ui.html` → OpenAPI 3 interactivo con `ApiKeyAuth` y `BearerAuth`.
3. `GET https://api.pichanguinha.dev/api/v1/me/favorites/teams` sin token → `401 Unauthorized` (RFC 7807 `ProblemDetail`).
4. En `https://www.pichanguinha.dev`, confirmar badge verde **`SSE En Tiempo Real`** y flujo de favoritos `★`.
