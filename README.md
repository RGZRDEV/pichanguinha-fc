# Pichanguinha FC — Backend API

Backend en **Java 25 + Spring Boot 4.2 + PostgreSQL 16 (Docker)** para ingerir, almacenar en una base de datos relacional estructurada y transmitir **en tiempo real (SSE)** resultados, estadísticas y tablas de posiciones de ligas de fútbol (Premier League, CONMEBOL Libertadores, La Liga, Champions League, Serie A).

## 🌐 Demo en Producción

| Componente | URL en producción | Plataforma |
| :--- | :--- | :--- |
| **Aplicación Web (Frontend)** | https://pichanguinha-fc-web.vercel.app | Vercel |
| **API Health Check** | https://pichanguinha-fc-production.up.railway.app/api/v1/health | Railway |
| **Competiciones (JSON)** | https://pichanguinha-fc-production.up.railway.app/api/v1/competitions | Railway + PostgreSQL 16 |
| **Partidos en Vivo (JSON)** | https://pichanguinha-fc-production.up.railway.app/api/v1/matches/live | Railway + PostgreSQL 16 |

- **Repositorio Frontend:** https://github.com/RGZRDEV/pichanguinha-fc-web
- **Guía de despliegue y entornos:** [`DEPLOY.md`](./DEPLOY.md)

## Stack tecnológico

- **Lenguaje / Runtime:** Java 25 (compila y corre también sobre JDK 26)
- **Framework:** Spring Boot 4.2.0 (`webmvc`, `data-jpa`, `flyway`, `security`, `validation`)
- **Base de datos:** PostgreSQL 16 + Adminer (via Docker Compose) + Migraciones Flyway (`V1__init_schema.sql`)
- **Tiempo real:** Polling adaptativo en backend + Push inmediato por **Server-Sent Events (`text/event-stream`)** después del commit en PostgreSQL
- **Seguridad:** Spring Security 7 stateless, CORS estricto, Rate Limiting por IP, cabeceras seguras y endpoints `/api/v1/admin/**` protegidos por `X-API-Key`

## Variables de entorno requeridas

Define estas variables en tu entorno local copiando `.env.example` a `.env` (nunca subas `.env` con secretos reales al repositorio).
Para la guía completa de entornos (pruebas vs producción) y despliegue en **Railway + Vercel**, revisa [`DEPLOY.md`](./DEPLOY.md) y `.env.production.example`.

| Variable | Descripción |
| :--- | :--- |
| `POSTGRES_DB` | Nombre de la base de datos (ej. `pichanguinha_fc`) |
| `POSTGRES_USER` | Usuario de PostgreSQL |
| `POSTGRES_PASSWORD` | Contraseña de PostgreSQL (obligatoria) |
| `APP_ADMIN_API_KEY` | Clave secreta para el header `X-API-Key` en `/api/v1/admin/**` |
| `CORS_ALLOWED_ORIGINS` | Orígenes permitidos (ej. `http://localhost:5173`) |
| `APP_PROVIDER_MODE` | Proveedor activo: `espn`, `football-data` o `simulated` |
| `APP_TRACKED_COMPETITIONS` | Códigos separados por coma (ej. `PL,CLI,PD,CL,SA`) |
| `FOOTBALL_DATA_API_KEY` | Token opcional si usas `APP_PROVIDER_MODE=football-data` |

## Puesta en marcha local

### 1. Levantar PostgreSQL y Adminer con Docker
```powershell
docker compose up -d
docker compose ps
```
- **PostgreSQL:** `localhost:5432`
- **Adminer (UI web para ver tablas y SQL):** `http://localhost:8081`

### 2. Ejecutar tests y arrancar el backend
```powershell
.\gradlew.bat test
.\gradlew.bat bootRun
```

## Endpoints principales

| Método | Ruta | Acceso | Descripción |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/health` | Público | Estado del servicio, proveedor activo y conexiones SSE |
| `GET` | `/api/v1/competitions` | Público | Lista de ligas almacenadas en PostgreSQL |
| `GET` | `/api/v1/competitions/{code}/matches` | Público | Partidos y estadísticas por liga (`?status=`, `?matchday=`) |
| `GET` | `/api/v1/competitions/{code}/standings` | Público | Tabla de posiciones actualizada |
| `GET` | `/api/v1/matches/live` | Público | Todos los partidos en juego |
| `GET` | `/api/v1/stream/matches?competition={code}` | Público | Stream **SSE** en tiempo real (`match-update`, `standings-update`) |
| `POST` | `/api/v1/admin/sync/competitions/{code}` | `X-API-Key` | Fuerza sincronización completa de una liga |
| `POST` | `/api/v1/admin/sync/live` | `X-API-Key` | Fuerza sincronización de partidos en vivo |
| `POST` | `/api/v1/admin/simulator/tick?forceGoal=true` | `X-API-Key` | Avanza el simulador en vivo (solo modo `simulated`) |
