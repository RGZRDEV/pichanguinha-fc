# ⚽ Pichanguinha FC — Backend Core de Fútbol en Tiempo Real

> **¿Qué es este repositorio en una frase?**
> Es el **"motor deportivo"** de **Pichanguinha FC**: descarga partidos, tablas de posiciones, estadísticas, alineaciones y goleadores desde proveedores de fútbol reales (o simulados), guarda la historia en PostgreSQL, reconcilia posiciones al instante y empuja cada gol en vivo al navegador mediante **Server-Sent Events (SSE)**.

[![Java](https://img.shields.io/badge/Java-25%20LTS-orange?logo=openjdk)](https://openjdk.org/projects/jdk/25/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.0-brightgreen?logo=springboot)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-blue?logo=postgresql)](https://www.postgresql.org/)
[![OpenAPI](https://img.shields.io/badge/Swagger-OpenAPI%203.1-85EA2D?logo=swagger)](https://api.pichanguinha.dev/swagger-ui.html)

---

## 🧭 Tabla de Contenidos

1. [¿Qué hace este repositorio y cómo encaja con los otros dos?](#-qué-hace-este-repositorio-y-cómo-encaja-con-los-otros-dos)
2. [Cómo viajan los datos por dentro (flujo en vivo y favoritos)](#-cómo-viajan-los-datos-por-dentro-flujo-en-vivo-y-favoritos)
3. [Herramientas necesarias en tu computador](#-herramientas-necesarias-en-tu-computador)
4. [Guía paso a paso para levantar el proyecto en otro dispositivo](#-guía-paso-a-paso-para-levantar-el-proyecto-en-otro-dispositivo)
5. [Guía de proveedores y glosario de variables de entorno](#-guía-de-proveedores-y-glosario-de-variables-de-entorno)
6. [Cómo probar goles en vivo al instante (modo simulador)](#-cómo-probar-goles-en-vivo-al-instante-modo-simulador)
7. [Documentación interactiva (Swagger UI / OpenAPI)](#-documentación-interactiva-swagger-ui--openapi)
8. [Ambientes y URLs (Local, Pruebas y Producción)](#-ambientes-y-urls-local-pruebas-y-producción)
9. [Pruebas automatizadas y flujo Git](#-pruebas-automatizadas-y-flujo-git)
10. [Solución de problemas comunes (Troubleshooting)](#-solución-de-problemas-comunes-troubleshooting)

---

## 🎯 ¿Qué hace este repositorio y cómo encaja con los otros dos?

La plataforma **Pichanguinha FC** está dividida en 3 repositorios con responsabilidades limpias y separadas:

| Repositorio | Rol en la arquitectura | Puerto local | Base de datos |
| :--- | :--- | :---: | :--- |
| **`pichanguinha-fc`** *(este repo)* | **Motor deportivo (Resource Server):** sincroniza ligas, sirve REST + SSE en tiempo real, calcula Match Center y guarda favoritos por `user_id`. | `:8080` | `pichanguinha_fc` |
| **[`pichanguinha-auth`](../pichanguinha-auth)** | **Identidad y seguridad:** registro, login (`Argon2id`), cookies `HttpOnly`, 2FA TOTP, recuperación por correo y firma de JWT `RS256`. | `:8082` | `pichanguinha_auth` |
| **[`pichanguinha-fc-web`](../pichanguinha-fc-web)** | **Interfaz web:** React 19 + TypeScript + Vite que consume ambos backends. | `:5173` | Ninguna |

### Competencias cubiertas (9 ligas)
`PL` (Premier League) · `CLI` (Copa Libertadores) · `CHI` (Liga de Primera Chile) · `ARG` (Liga Profesional Argentina) · `MLS` (MLS) · `PD` (La Liga) · `CL` (Champions League) · `SA` (Serie A) · `BL1` (Bundesliga).

---

## 🔄 Cómo viajan los datos por dentro (flujo en vivo y favoritos)

```mermaid
flowchart LR
    Prov["🌍 Proveedor de Fútbol<br/>api-football / espn / simulated"]
    Core["⚽ pichanguinha-fc :8080<br/>SyncService + AdaptivePolling + Reconciliación"]
    DB[("🐘 PostgreSQL 16<br/>DB: pichanguinha_fc")]
    Auth["🔐 pichanguinha-auth :8082<br/>/.well-known/jwks.json"]
    Web["🌐 pichanguinha-fc-web :5173<br/>React + EventSource"]

    Prov -->|"Polling adaptativo<br/>(15s live / 60s kickoff / 15m idle)"| Core
    Core <-->|"Flyway V1..V3 + Tablas + Favoritos"| DB
    Core -->|"Stream SSE /api/v1/stream/matches<br/>(snapshot, match-update, heartbeat)"| Web
    Web -->|"REST /competitions, /matches, /teams + Favoritos (Bearer JWT)"| Core
    Auth -.->|"Entrega llave pública RSA para verificar JWT sin BD de usuarios"| Core
```

### Lo más importante que ocurre internamente
1. **Polling adaptativo inteligente:** cuando hay partidos jugándose (`IN_PLAY` / `PAUSED`), consulta al proveedor cada **15 s**; cuando hay partidos por comenzar pronto (`KICKOFF_WATCH`), cada **60 s**; cuando todo está tranquilo, cada **15 min** para ahorrar cuota de API.
2. **Empuje en tiempo real (`SSE`):** apenas cambia un gol, minuto o estado, `pichanguinha-fc` lo guarda en PostgreSQL y emite un evento `match-update` por `GET /api/v1/stream/matches` para que la web actualice el marcador al instante **sin recargar la página**.
3. **Reconciliación inmediata de tablas:** algunos proveedores tardan entre 15 y 60 minutos en actualizar `/standings` después del pitazo final. Si un partido pasa a `FINISHED` y la tabla oficial aún no lo suma, `StandingsReconciliationService` calcula temporalmente puntos, PJ, GF/GC y diferencia de goles sin duplicarlos cuando el proveedor se pone al día.
4. **Favoritos stateless con `RS256`:** cuando haces clic en `★`, la web envía el `accessToken` emitido por `pichanguinha-auth`. Este backend lo valida localmente contra `GET /.well-known/jwks.json` sin consultar jamás contraseñas ni la base de `pichanguinha_auth`.

---

## 🛠️ Herramientas necesarias en tu computador

| Herramienta | Versión recomendada | ¿Para qué sirve? | Cómo instalar / verificar |
| :--- | :---: | :--- | :--- |
| **Git** | Cualquiera reciente | Clonar los repositorios y gestionar ramas. | `git --version` |
| **Java (JDK)** | **25 LTS** | Compilar y ejecutar Spring Boot 4.2 *(JDK 17 o 21 no compilan).* | **macOS/Linux:** `sdk install java 25.0.5.1.2-amzn`<br/>**Windows:** `winget install EclipseAdoptium.Temurin.25.JDK`<br/>Verificar: `java -version` |
| **Docker** | Desktop / OrbStack / Engine | Levanta PostgreSQL 16 + **Adminer** (interfaz web SQL en `:8081`). | `docker --version` y `docker compose version` |
| **Node.js + npm** *(opcional)* | **20 LTS o superior** | Solo si también levantarás el frontend `pichanguinha-fc-web`. | `node -v` |

---

## 🚀 Guía paso a paso para levantar el proyecto en otro dispositivo

> **Importante:** este repositorio contiene el `docker-compose.yml` que levanta PostgreSQL para **ambos backends** locales (`pichanguinha_fc` y `pichanguinha_auth`).

### Paso 1 — Clonar los repositorios en una carpeta común

```bash
mkdir pichanguinha && cd pichanguinha
git clone https://github.com/RGZRDEV/pichanguinha-fc.git
git clone https://github.com/RGZRDEV/pichanguinha-auth.git
git clone https://github.com/RGZRDEV/pichanguinha-fc-web.git
```

### Paso 2 — Crear `.env` ANTES de levantar Docker (obligatorio)

`docker-compose.yml` exige la variable `POSTGRES_PASSWORD` definida en `.env` (si ejecutas `docker compose up` sin copiar `.env.example` primero, fallará a propósito para evitar levantar bases sin clave).

#### macOS / Linux (`Terminal`)
```bash
cd pichanguinha-fc
cp .env.example .env
docker compose up -d
docker compose ps
```

#### Windows (`PowerShell`)
```powershell
cd pichanguinha-fc
Copy-Item .env.example .env
docker compose up -d
docker compose ps
```

Verifica que `pichanguinha-postgres` aparezca con estado **`healthy`** y `pichanguinha-adminer` corriendo en el puerto **`8081`**.

### Paso 3 — (Recomendado si levantarás login/favoritos) Crear la base de `pichanguinha-auth` y levantarlo primero

Si vas a usar inicio de sesión y estrellas `★` de favoritos en local, crea la segunda base aislada en el mismo PostgreSQL y levanta [`pichanguinha-auth`](../pichanguinha-auth/README.md) en el puerto `8082`:

```bash
docker exec -it pichanguinha-postgres psql -U pichanguinha -d pichanguinha_fc -c "CREATE DATABASE pichanguinha_auth;"
```

*(Si solo quieres probar marcadores públicos sin cuentas ni favoritos, este backend también arranca solo sin error porque el verificador JWKS carga de forma perezosa cuando recibe un Bearer JWT).*

### Paso 4 — Arrancar `pichanguinha-fc` en el puerto `8080`

Spring Boot carga `.env` automáticamente (`spring.config.import=optional:file:.env[.properties]`).

#### macOS / Linux
```bash
# Dentro de pichanguinha-fc/
./gradlew bootRun
```

#### Windows (`PowerShell`)
```powershell
# Dentro de pichanguinha-fc\
.\gradlew.bat bootRun
```

Al arrancar:
1. Flyway ejecuta automáticamente `V1`, `V2` y `V3` creando todo el esquema SQL.
2. Si la base está vacía, `SyncService` descarga de inmediato las 9 ligas desde el proveedor configurado en `APP_PROVIDER_MODE` (`espn` por defecto en `.env.example`, **gratis y sin API key**).

### Paso 5 — Verificar que todo quedó operativo

1. **Estado y telemetría:**
   ```bash
   curl http://localhost:8080/api/v1/health
   ```
2. **Ligas sincronizadas:**
   ```bash
   curl http://localhost:8080/api/v1/competitions
   ```
3. **Stream SSE en vivo:**
   ```bash
   curl -N http://localhost:8080/api/v1/stream/matches
   ```
   Deberías recibir de inmediato `event:connected` seguido de `heartbeat` cada 25 s o goles en vivo.
4. **Swagger UI interactivo:** `http://localhost:8080/swagger-ui.html`
5. **Adminer (ver tablas SQL en el navegador):** `http://localhost:8081` → Sistema: `PostgreSQL` · Servidor: `postgres` · Usuario: `pichanguinha` · Contraseña: `pichanguinha_dev_pwd` · Base de datos: `pichanguinha_fc`.

---

## ⚙️ Guía de proveedores y glosario de variables de entorno

### ¿Qué proveedor deportivo elegir en `APP_PROVIDER_MODE`?

| Valor (`APP_PROVIDER_MODE`) | ¿Necesita API Key? | Recomendado para | Características |
| :--- | :---: | :--- | :--- |
| **`espn`** *(default local)* | ❌ No | **Desarrollo local** | Datos reales de partidos, goles, estadísticas y tablas sin gastar cuota ni crear cuentas. |
| **`simulated`** | ❌ No | **Demos y pruebas SSE** | Genera partidos en vivo artificiales y te permite provocar goles al instante vía `POST /api/v1/admin/simulator/tick`. |
| **`api-football`** | ✅ Sí | **Producción (Plan Pro)** | Fuente oficial `api-sports.io` v3 para las 9 ligas, Match Center completo (`xG`, alineaciones, eventos) y líderes. |
| **`football-data`** | ✅ Sí | **Respaldo plan gratuito** | `football-data.org` v4 (plan gratis 10 req/min con pacing automático). |

### Tabla completa de variables de entorno

| Variable | ¿Qué hace y para qué sirve? | Local (`.env.example`) | Producción (Railway) | ¿Secreta? |
| :--- | :--- | :--- | :--- | :---: |
| `POSTGRES_HOST` / `PORT` / `DB` | Conexión a PostgreSQL (`pichanguinha_fc`). | `localhost` / `5432` / `pichanguinha_fc` | `${PGHOST}` / `${PGPORT}` / `${PGDATABASE}` | No |
| `POSTGRES_USER` | Usuario de PostgreSQL. | `pichanguinha` | `${PGUSER}` | Sí |
| `POSTGRES_PASSWORD` | Contraseña de PostgreSQL (obligatoria en `docker compose up`). | `pichanguinha_dev_pwd` | `${PGPASSWORD}` | **Sí** |
| `ADMINER_PORT` | Puerto del visor web SQL Adminer (solo local). | `8081` | No se despliega | No |
| `SERVER_PORT` | Puerto HTTP de `pichanguinha-fc`. | `8080` | Railway inyecta `PORT` | No |
| `APP_ADMIN_API_KEY` | Clave secreta del header `X-API-Key` para `/api/v1/admin/**`. | `dev-pichanguinha-secret-key-2026` | `openssl rand -hex 32` | **Crítica** |
| `CORS_ALLOWED_ORIGINS` | Orígenes web permitidos (separados por coma) para REST y SSE. | `http://localhost:5173` | `https://www.pichanguinha.dev,https://pichanguinha.dev` | No |
| `APP_RATE_LIMIT_RPM` | Máximo de peticiones por minuto por IP en endpoints públicos. | `120` | `120` | No |
| `APP_MAX_SSE_PER_IP` | Máximo de conexiones SSE abiertas simultáneamente por IP. | `10` | `10` | No |
| `APP_AUTH_JWKS_URL` | URL donde `pichanguinha-auth` publica sus llaves RSA públicas (`/.well-known/jwks.json`). | `http://localhost:8082/.well-known/jwks.json` | `https://auth.pichanguinha.dev/.well-known/jwks.json` | No |
| `APP_AUTH_ISSUER` | `iss` esperado dentro del JWT (debe coincidir con `pichanguinha-auth`). | `pichanguinha-auth` | `pichanguinha-auth` | No |
| `APP_AUTH_AUDIENCE` | `aud` esperado dentro del JWT (debe coincidir con `pichanguinha-auth`). | `pichanguinha-fc` | `pichanguinha-fc` | No |
| `APP_AUTH_PUBLIC_KEY_PEM` | Respaldo opcional de llave pública RSA estática por si JWKS no responde. | *(vacío)* | Opcional | No |
| `APP_AUTH_JWKS_CACHE_MINUTES` | Minutos en caché de las llaves JWKS antes de reconsultar. | `10` | `10` | No |
| `APP_PROVIDER_MODE` | Proveedor activo (`espn`, `simulated`, `api-football`, `football-data`). | `espn` | `api-football` | No |
| `APP_TRACKED_COMPETITIONS` | Códigos de ligas seguidas separados por coma. | `PL,CLI,CHI,ARG,MLS,PD,CL,SA,BL1` | `PL,CLI,CHI,ARG,MLS,PD,CL,SA,BL1` | No |
| `API_FOOTBALL_API_KEY` | Token de `api-sports.io` (solo si `APP_PROVIDER_MODE=api-football`). | *(vacío)* | Tu key Pro | **Crítica** |
| `FOOTBALL_DATA_API_KEY` | Token de `football-data.org` (solo si `APP_PROVIDER_MODE=football-data`). | *(vacío)* | Opcional | **Sí** |
| `APP_POLLING_ENABLED` | Activa/pausa el scheduler automático en segundo plano. | `true` | `true` | No |
| `APP_POLLING_LIVE_MS` | Frecuencia de consulta cuando hay partidos en vivo (ms). | `15000` (15 s) | `15000` (15 s) | No |
| `APP_POLLING_IDLE_MS` | Frecuencia en reposo cuando no hay partidos en juego ni próximos (ms). | `900000` (15 min) | `900000` (15 min) | No |
| `APP_SWAGGER_ENABLED` | Activa `/swagger-ui.html` y `/v3/api-docs`. | `true` | `true` (público en `api.pichanguinha.dev`) | No |

---

## 🧪 Cómo probar goles en vivo al instante (modo simulador)

Si quieres ver en tu pantalla cómo cambian los marcadores en vivo vía SSE sin esperar que exista un partido real jugándose:

1. En `pichanguinha-fc/.env`, cambia temporalmente:
   ```properties
   APP_PROVIDER_MODE=simulated
   ```
2. Reinicia `./gradlew bootRun` y abre `http://localhost:5173/en-vivo` (con el frontend levantado).
3. Dispara un gol instantáneo ejecutando en otra terminal:
   ```bash
   curl -X POST "http://localhost:8080/api/v1/admin/simulator/tick?forceGoal=true" \
     -H "X-API-Key: dev-pichanguinha-secret-key-2026"
   ```
   Verás cambiar el marcador en tiempo real en tu navegador sin recargar la página.

---

## 📘 Documentación interactiva (Swagger UI / OpenAPI)

| Entorno | URL Swagger UI | Contrato JSON |
| :--- | :--- | :--- |
| **Local** | [`http://localhost:8080/swagger-ui.html`](http://localhost:8080/swagger-ui.html) | `http://localhost:8080/v3/api-docs` |
| **Producción** | [`https://api.pichanguinha.dev/swagger-ui.html`](https://api.pichanguinha.dev/swagger-ui.html) | `https://api.pichanguinha.dev/v3/api-docs` |

Dentro de Swagger UI puedes:
- Probar **cualquier endpoint público** (`/competitions/**`, `/matches/**`, `/teams`) directamente con **Try it out**.
- Probar **`/api/v1/me/favorites/**`**: haciendo clic en **Authorize** → **`BearerAuth`** y pegando un `accessToken` JWT obtenido en `pichanguinha-auth`.
- Probar **`/api/v1/admin/**`**: autorizándote con **`ApiKeyAuth`** (`X-API-Key`) o con un Bearer JWT de rol `ADMIN`.

---

## 🌍 Ambientes y URLs (Local, Pruebas y Producción)

| Ambiente | Rama Git | URL Core API | Swagger UI | Proveedor fútbol | Base de datos |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **1. Local** | `feat/*`, `fix/*`, `docs/*` | `http://localhost:8080` | [`localhost:8080/swagger-ui.html`](http://localhost:8080/swagger-ui.html) | `espn` / `simulated` | Docker `pichanguinha_fc` |
| **2. Pruebas / Staging** | **`develop`** | URL de Railway `staging` | Habilitado (`APP_SWAGGER_ENABLED=true`) | `simulated` / `espn` | `PostgresStaging` |
| **3. Producción** | **`main`** (tags `vX.Y.Z`) | `https://api.pichanguinha.dev` | [`api.pichanguinha.dev/swagger-ui.html`](https://api.pichanguinha.dev/swagger-ui.html) | **`api-football`** Pro | `Postgres` (Railway) |

📖 **Guías relacionadas:**
- [Estrategia de Entornos (`docs/ENVIRONMENTS.md`)](./docs/ENVIRONMENTS.md)
- [Despliegue en Railway + Cloudflare DNS (`DEPLOY.md`)](./DEPLOY.md)
- [Historial de Versiones (`CHANGELOG.md`)](./CHANGELOG.md)

---

## ✅ Pruebas automatizadas y flujo Git

```bash
# Ejecuta la suite completa (unitarias + integración MockMvc + JWKS + OpenAPI + reconciliación):
./gradlew test
```

En Windows:
```powershell
.\gradlew.bat test
```

Flujo Git obligatorio: `rama feat/* o fix/* o docs/* desde develop` → `./gradlew test` 100% en verde → merge `--no-ff` a `develop` (Staging) → merge `--no-ff` a `main` + tag SemVer anotado `vX.Y.Z` (Producción).

---

## 🛟 Solución de problemas comunes (Troubleshooting)

| Síntoma / Error | Causa probable | Solución |
| :--- | :--- | :--- |
| `POSTGRES_PASSWORD must be set in local environment` al hacer `docker compose up` | Olvidaste copiar `.env.example` → `.env` antes de levantar Docker. | Ejecuta `cp .env.example .env` (o `Copy-Item .env.example .env` en Windows) y vuelve a correr `docker compose up -d`. |
| Error de compilación `invalid source release: 25` | Tu terminal está usando JDK 17 o 21 en lugar de **Java 25**. | Activa JDK 25 (`sdk use java 25.0.5.1.2-amzn` en macOS/Linux o configura `JAVA_HOME` en Windows). |
| `401 Unauthorized` al probar `GET /api/v1/me/favorites/teams` | `pichanguinha-auth` no está corriendo en `:8082`, o el `accessToken` expiró (15 min), o el JWT se firmó con otra llave tras reiniciar `auth`. | Asegúrate de que `:8082` esté arriba, vuelve a hacer login/refresh en el frontend y reintenta. |
| `Bind for 0.0.0.0:5432 failed: port is already allocated` | Ya tienes otro PostgreSQL instalado localmente ocupando el puerto `5432`. | Detén tu PostgreSQL local o cambia `POSTGRES_PORT=5433` en `.env` (en ambos backends si usan el mismo contenedor). |
| El frontend muestra `Failed to fetch` o error CORS | `CORS_ALLOWED_ORIGINS` en `pichanguinha-fc/.env` no incluye la URL del frontend. | En local asegúrate de tener `CORS_ALLOWED_ORIGINS=http://localhost:5173`. |
