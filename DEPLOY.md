# Guía de Despliegue y Entornos — Pichanguinha FC (Backend + PostgreSQL)

Esta guía documenta la estrategia de archivos `.env` por instancia (pruebas/local vs producción), los costos y enlaces oficiales de la **Alternativa 1 recomendada (Railway + Vercel)**, y el flujo paso a paso para llevar ambos repositorios a producción.

---

## 1. Costos y enlaces oficiales (Alternativa 1: Railway + Vercel)

| Servicio | Rol | Plan recomendado | Costo aprox. | URL oficial de precios |
| :--- | :--- | :--- | :--- | :--- |
| **Railway** | Backend Spring Boot (Docker Java 25) + PostgreSQL 16 (*always-on*, soporte SSE) | **Hobby** | **$5 USD/mes** (incluye $5 de crédito de consumo; si el uso supera $5 se cobra el excedente por uso) | https://railway.com/pricing |
| **Vercel** | Frontend React + Vite (`pichanguinha-fc-web`) | **Hobby** (personal/no comercial) o **Pro** (comercial) | **$0/mes** (Hobby) / **$20 USD/mes** (Pro) | https://vercel.com/pricing |
| **Cloudflare Pages** *(alternativa frontend)* | Frontend React + Vite si el proyecto es comercial y buscas $0/mes | **Free** | **$0/mes** (permite uso comercial) | https://www.cloudflare.com/plans/developer-platform/ |

> **¿Por qué Railway para el backend?** El backend compila en Java 25, ejecuta un scheduler continuo (`AdaptivePollingScheduler`) y mantiene conexiones **SSE** abiertas. Railway despliega el `Dockerfile` nativamente sin dormir el contenedor.

---

## 2. Mapa estructurado de archivos `.env` e instancias

Nunca subas archivos `.env` con secretos reales a GitHub (`.gitignore` los bloquea automáticamente y solo permite versionar las plantillas `*.example`).

| Instancia / Entorno | Archivo / Origen de variables | Proveedor | Base de datos | Propósito |
| :--- | :--- | :--- | :--- | :--- |
| **1. Local (datos reales)** | `.env` (copiado desde `.env.example`) | `espn` | PostgreSQL 16 en Docker local (`localhost:5432`) | Desarrollo local con datos reales de ESPN |
| **2. Local (demo simulada)** | `.env` + perfil `--spring.profiles.active=dev` (`application-dev.properties`) | `simulated` | PostgreSQL 16 en Docker local (`localhost:5432`) | Demo interactiva con partidos siempre en vivo y botón *Simular Gol* |
| **3. Tests automatizados** | `src/test/resources/application-test.properties` | `simulated` | H2 en memoria (modo PostgreSQL + Flyway) | Tests unitarios e integración sin Docker ni red |
| **4. Producción (Railway)** | Panel **Variables** de Railway (usando `.env.production.example` como guía) | `espn` o `football-data` | PostgreSQL 16 administrado en Railway | Entorno productivo con HTTPS, Flyway y SSE |

### Matriz comparativa de variables: Prueba/Local vs Producción

#### Backend (`pichanguinha-fc`)

| Variable | Valor de prueba / local (`.env.example`) | Valor legítimo en producción (Railway) | Notas |
| :--- | :--- | :--- | :--- |
| `PORT` | *(no requerida; usa `SERVER_PORT=8080`)* | **Automática por Railway** | `application.properties` lee `${PORT:${SERVER_PORT:8080}}` |
| `POSTGRES_HOST` | `localhost` | `${{Postgres.PGHOST}}` | Usa la red privada interna de Railway |
| `POSTGRES_PORT` | `5432` | `${{Postgres.PGPORT}}` | Puerto del servicio PostgreSQL de Railway |
| `POSTGRES_DB` | `pichanguinha_fc` | `${{Postgres.PGDATABASE}}` | Base de datos creada por Railway |
| `POSTGRES_USER` | `pichanguinha` | `${{Postgres.PGUSER}}` | Usuario generado por Railway |
| `POSTGRES_PASSWORD` | `pichanguinha_dev_pwd` | `${{Postgres.PGPASSWORD}}` | Contraseña fuerte generada por Railway |
| `APP_ADMIN_API_KEY` | `dev-pichanguinha-secret-key-2026` | **Clave aleatoria de 32+ bytes** | Protege `/api/v1/admin/**` (generar abajo) |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | `https://tu-app.vercel.app` | URL HTTPS exacta del frontend (o varias separadas por coma) |
| `APP_PROVIDER_MODE` | `espn` (o `simulated` con perfil `dev`) | `espn` (o `football-data`) | No usar `simulated` en producción real |
| `APP_TRACKED_COMPETITIONS` | `PL,CLI,PD,CL,SA` | `PL,CLI,PD,CL,SA` | Códigos de ligas activas |
| `FOOTBALL_DATA_API_KEY` | *(vacío)* | Token oficial *(solo si usas `football-data`)* | Opcional si usas `espn` |
| `APP_POLLING_ENABLED` | `true` | `true` | Mantiene actualización en segundo plano |
| `APP_POLLING_LIVE_MS` | `15000` | `15000` | Intervalo (ms) cuando hay partidos en juego |
| `APP_POLLING_IDLE_MS` | `900000` | `900000` | Intervalo (ms) sin partidos en juego (15 min) |
| `APP_RATE_LIMIT_RPM` | `120` | `120` | Límite de requests/minuto por IP |
| `APP_MAX_SSE_PER_IP` | `10` | `10` | Máximo de conexiones SSE simultáneas por IP |

#### Frontend (`pichanguinha-fc-web`)

| Variable | Valor de prueba / local (`.env.example`) | Valor legítimo en producción (Vercel) | Notas |
| :--- | :--- | :--- | :--- |
| `VITE_API_BASE_URL` | `http://localhost:8080/api/v1` | `https://tu-backend.up.railway.app/api/v1` | Se inyecta en tiempo de build; nunca incluir secretos en variables `VITE_*` |

### Cómo generar una `APP_ADMIN_API_KEY` segura para producción

En **PowerShell**:
```powershell
[Convert]::ToBase64String((1..32 | ForEach-Object { Get-Random -Minimum 0 -Maximum 256 }))
```

En **Linux / macOS / Git Bash**:
```bash
openssl rand -base64 32
```

---

## 3. Flujo paso a paso para contratar y desplegar

### Fase A — Contratar y levantar PostgreSQL + Backend en Railway

1. **Crear cuenta y plan:**
   - Entra a https://railway.com y regístrate con tu cuenta de **GitHub**.
   - En **Billing / Plans** (https://railway.com/pricing), activa el plan **Hobby ($5/mes)** asociando tu tarjeta.
2. **Crear proyecto y base de datos:**
   - Haz clic en **New Project -> Deploy PostgreSQL** (espera a que el servicio `Postgres` esté *Online*).
   - *(No necesitas correr scripts SQL manualmente; Flyway aplicará `V1__init_schema.sql` al arrancar el backend).*
3. **Agregar el repositorio del backend:**
   - Dentro del mismo proyecto, haz clic en **+ New -> GitHub Repo** y selecciona `RGZRDEV/pichanguinha-fc`.
   - En **Settings -> Source**, selecciona la rama que quieras desplegar (`main` o `develop`).
   - Railway detectará automáticamente `railway.toml` y `Dockerfile` (Java 25 + healthcheck en `/api/v1/health`).
4. **Configurar variables de entorno del backend:**
   - Entra al servicio `pichanguinha-fc` -> pestaña **Variables** y carga las variables de `.env.production.example` (usando `${{Postgres.PGHOST}}`, `${{Postgres.PGPORT}}`, `${{Postgres.PGDATABASE}}`, `${{Postgres.PGUSER}}`, `${{Postgres.PGPASSWORD}}` y tu `APP_ADMIN_API_KEY` generada).
   - Deja temporalmente `CORS_ALLOWED_ORIGINS=http://localhost:5173` hasta tener la URL de Vercel.
5. **Generar dominio público HTTPS:**
   - Entra a **Settings -> Networking -> Generate Domain**.
   - Railway te dará una URL como `https://pichanguinha-fc-production.up.railway.app`.
   - Verifica en el navegador: `https://TU-DOMINIO.up.railway.app/api/v1/health` -> debe responder `{"status":"UP", ...}`.

### Fase B — Desplegar el Frontend en Vercel

1. **Crear cuenta e importar repositorio:**
   - Entra a https://vercel.com y regístrate con **GitHub** (plan **Hobby** gratis para uso personal o **Pro** si es comercial; ver https://vercel.com/pricing).
   - Haz clic en **Add New -> Project** e importa `RGZRDEV/pichanguinha-fc-web`.
2. **Configurar build y variable de entorno:**
   - Framework Preset: **Vite** (detectado automáticamente gracias a `vercel.json`).
   - En **Environment Variables**, agrega:
     - `VITE_API_BASE_URL` = `https://TU-DOMINIO.up.railway.app/api/v1` (sin barra final `/`).
   - Haz clic en **Deploy**.
3. **Cerrar el círculo de CORS en Railway:**
   - Copia la URL pública que te asignó Vercel (ej. `https://pichanguinha-fc-web.vercel.app`).
   - Vuelve a Railway -> servicio `pichanguinha-fc` -> **Variables** y actualiza:
     - `CORS_ALLOWED_ORIGINS` = `https://pichanguinha-fc-web.vercel.app` (si agregas dominio propio, separa por coma: `https://pichanguinha-fc-web.vercel.app,https://tudominio.com`).
   - Railway re-desplegará el backend automáticamente en segundos.

---

## 4. Verificación post-despliegue y acceso con DBeaver

1. Abre tu frontend en Vercel y verifica:
   - Badge verde **`SSE En Tiempo Real`** en la barra superior.
   - Competiciones, partidos y tabla de posiciones cargados desde PostgreSQL.
2. **Conectarte a PostgreSQL de Railway desde DBeaver:**
   - En Railway -> servicio `Postgres` -> pestaña **Variables**, busca los datos de conexión pública (`PGHOST` público / `RAILWAY_TCP_PROXY_DOMAIN` y `RAILWAY_TCP_PROXY_PORT`, junto con `PGDATABASE`, `PGUSER`, `PGPASSWORD`).
   - En DBeaver crea una nueva conexión PostgreSQL con ese host y puerto públicos (con SSL habilitado si lo requiere).
3. **Notas de escalamiento:**
   - Mantén el backend en **1 réplica** en Railway (suficiente para cientos/miles de usuarios simultáneos). Si en el futuro escalas a múltiples réplicas, agrega ShedLock (para el scheduler) y Redis Pub/Sub (para sincronizar SSE y rate limiting entre instancias).
