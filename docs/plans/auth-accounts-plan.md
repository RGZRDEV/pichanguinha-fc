# Plan Maestro — Arquitectura de 3 Repositorios: Auth (`pichanguinha-auth`), Rutas React y Sesiones Persistentes

> Documento portable en Git (rutas relativas, sin credenciales) sincronizado entre **macOS** y **Windows** en los tres repositorios del proyecto: `pichanguinha-fc-web`, `pichanguinha-auth` y `pichanguinha-fc`.

---

## 1. Objetivo y Arquitectura de 3 Repositorios

Separar limpiamente la **identidad y seguridad** en un microservicio dedicado (**`pichanguinha-auth`**), mantener los **marcadores en vivo, tablas y favoritos** en **`pichanguinha-fc`** como *Resource Server* stateless, e incorporar **React Router + sesiones persistentes** en **`pichanguinha-fc-web`** sin bloquear nunca el acceso público al tablero en vivo.

```mermaid
flowchart LR
    subgraph Browser["Navegador (Chrome / Safari / iOS)"]
        UI["pichanguinha-fc-web (React 19 + React Router v7)\nAccess JWT solo en memoria"]
    end

    subgraph Vercel["Vercel (Same-Origin Edge Proxy + SPA)"]
        PX1["/auth-api/:path* -> pichanguinha-auth"]
        PX2["/api/:path* -> pichanguinha-fc"]
        SPA["/(.*) -> /index.html"]
    end

    subgraph AuthSvc["pichanguinha-auth (Railway · Java 25 + Spring Boot 4.2)"]
        RL["RateLimitFilter (/auth/**)"]
        AC["AuthController\n/register /login /refresh /logout /2fa /recovery"]
        ME_AUTH["Profile & Sessions\n/me/profile /me/password /me/sessions"]
        ADM_AUTH["Admin Users\n/admin/users"]
        JWKS["GET /.well-known/jwks.json\n(Clave Pública RSA)"]
        ARGON["Argon2id + Nimbus RS256 + AES-256-GCM + EmailSender"]
    end

    subgraph CoreSvc["pichanguinha-fc (Railway · Resource Server)"]
        JF["JwtAuthFilter (valida RS256 vía JWKS)\n+ ApiKeyAuthFilter"]
        FOOT["Partidos / Standings / Match Center"]
        FAV_API["/api/v1/me/favorites/** + /api/v1/teams"]
        SSE["SSE /api/v1/stream/matches\n(conexión directa Railway)"]
    end

    subgraph PG["PostgreSQL 16 (Bases/Schemas Aislados)"]
        DB_AUTH[("pichanguinha_auth (Flyway V1)\nusers (UUID), refresh_tokens,\npassword_reset_tokens, user_recovery_codes")]
        DB_CORE[("pichanguinha_fc (Flyway V3)\ncompetitions, matches, standings,\nuser_favorite_teams (user_id UUID)")]
    end

    Browser -->|"HTTPS + Cookie HttpOnly SameSite=Lax"| Vercel
    Browser -.->|"EventSource directo"| SSE
    PX1 --> RL --> AC & ME_AUTH & ADM_AUTH
    AC & ME_AUTH & ADM_AUTH --> ARGON --> DB_AUTH
    PX2 --> JF --> FOOT & FAV_API
    JF -.->|"Cache pública RS256"| JWKS
    FOOT & FAV_API --> DB_CORE
```

---

## 2. Stack Más Favorable y Estándares de Alta Seguridad

| Capa | Elección definitiva | Por qué es la opción más favorable |
| :--- | :--- | :--- |
| **Runtime y Framework de Auth** | **Java 25 + Spring Boot 4.2 + Spring Security 7** (`pichanguinha-auth`) | Misma plataforma, Gradle, Docker multi-stage y CI que `pichanguinha-fc`; elimina fricción entre macOS/Windows y aporta la pila de seguridad más auditada en entornos empresariales/fintech. |
| **Hashing de contraseñas** | **`Argon2id`** (`Argon2PasswordEncoder` vía `org.bouncycastle:bcprov-jdk18on`) | Estándar **#1 recomendado por OWASP**: resistente a ataques paralelos por GPU/ASIC (*memory-hard*), con salt único aleatorio por usuario. |
| **Firma de Access Token** | **`RS256` (RSA 2048/3072 bits) + `/.well-known/jwks.json`** (`nimbus-jose-jwt`) | Criptografía **asimétrica**: solo `pichanguinha-auth` posee la clave privada para emitir tokens; `pichanguinha-fc` solo descarga la clave pública JWKS (con `kid` para rotación sin caída). |
| **Almacenamiento de Access Token en React** | **Solo en memoria (`AuthContext`)**, TTL corto **15 min** | Inmune a robo masivo vía XSS en `localStorage` o `sessionStorage`. |
| **Sesión persistente (Refresh Token)** | **Token opaco aleatorio (32 bytes `SecureRandom`)**, hash **SHA-256** en BD | Cookie **`HttpOnly; Secure; SameSite=Lax; Path=/auth-api/v1/auth`** (30 días), con **rotación en cada uso** y **detección de robo/reuso por `family_id`** (con ventana de gracia de ~10 s ante reintentos de red móvil). |
| **Identificador de usuario** | **`UUID`** (`users.id`) | Desacopla `pichanguinha-auth` de `pichanguinha-fc`, evita enumeración de cantidad de usuarios (`/users/1`, `/users/2`) y elimina FKs entre bases de datos. |
| **2FA TOTP (RFC 6238)** | Secreto Base32 (160 bits) cifrado con **AES-256-GCM** + QR generado en cliente (`qrcode`) + 8 códigos de respaldo (`Argon2id`) | Cifrado autenticado en reposo en BD; el secreto TOTP para QR nunca viaja a servicios externos de terceros. |
| **Correos de recuperación** | Interfaz `EmailSender`: `LoggingEmailSender` (local/test) + `ResendEmailSender` (HTTPS API en Railway) | Funciona en local sin credenciales SMTP y evita bloqueos de puertos SMTP en proveedores cloud. |
| **Base de datos** | **PostgreSQL 16** (mismo servidor físico, base/schema `pichanguinha_auth` aislado) + **Flyway** | Aislamiento estricto con `ddl-auto=validate`; cada servicio es dueño exclusivo de sus tablas y migraciones (`V1` en auth, `V3` en core). |

---

## 3. Flujos Detallados: Registro, Login, Persistencia y Autorización

### 3.1. Creación de Usuario (`POST /auth-api/v1/auth/register`)

1. **Frontend (`/register`):** valida formato de email, username (`[a-zA-Z0-9._-]`, 3–40 caracteres), nombre visible y fortaleza mínima de contraseña (mín. 10 caracteres, mayúscula, minúscula y dígito/símbolo).
2. **Backend (`pichanguinha-auth`):**
   - Pasa por `RateLimitFilter` estricto (`15 req/min` por IP en `/api/v1/auth/**`).
   - Normaliza email (`trim().toLowerCase(Locale.ROOT)`) y username.
   - Verifica unicidad en `users`; ante conflicto devuelve `409 Conflict` (`ProblemDetail`).
   - Hashea la contraseña con **`Argon2id`** y genera `id` `UUID`.
   - Asigna rol **`USER`** por defecto (solo promueve a `ADMIN` al registrar si el email coincide exactamente con `APP_BOOTSTRAP_ADMIN_EMAIL`).
   - Crea sesión inmediatamente: emite **Access JWT (`RS256`, 15 min)** en el JSON + **Refresh Token opaco** en cookie **`HttpOnly; Secure; SameSite=Lax`**.
3. **Frontend:** guarda el `accessToken` en memoria dentro de `AuthContext`, carga perfil y redirige a `/` (o a la ruta protegida que intentaba visitar).

### 3.2. Inicio de Sesión (`/login`) y Verificación 2FA

```mermaid
sequenceDiagram
    actor U as Usuario
    participant FE as React (AuthContext)
    participant PX as Vercel Proxy (/auth-api/*)
    participant AUTH as pichanguinha-auth
    participant DB as DB pichanguinha_auth

    U->>FE: Ingresa email/username + contraseña en /login
    FE->>PX: POST /auth-api/v1/auth/login (credentials: include)
    PX->>AUTH: POST /api/v1/auth/login
    AUTH->>DB: Busca usuario y verifica hash Argon2id
    alt Credenciales inválidas o cuenta deshabilitada
        AUTH-->>FE: 401 "Credenciales inválidas" (anti-enumeración)
    else 2FA desactivado
        AUTH->>DB: Inserta refresh_token (SHA-256 + family_id)
        AUTH-->>FE: 200 { accessToken (15m), user } + Set-Cookie(refresh_token, HttpOnly)
        FE->>FE: Guarda accessToken en memoria y redirige
    else 2FA activado
        AUTH-->>FE: 200 { requiresTwoFactor: true, challengeToken (5m, scope=2FA_PENDING) }
        U->>FE: Ingresa código TOTP 6 dígitos o código de respaldo
        FE->>PX: POST /auth-api/v1/auth/2fa/verify
        PX->>AUTH: Valida TOTP (AES-GCM, ventana ±1 paso) o quema recovery code
        AUTH->>DB: Inserta refresh_token (SHA-256 + family_id)
        AUTH-->>FE: 200 { accessToken (15m), user } + Set-Cookie(refresh_token, HttpOnly)
    end
```

### 3.3. Persistencia de Sesión al Recargar (`F5`) y Auto-Refresh Silencioso

1. **Al recargar la página o abrir la app al día siguiente:**
   - La memoria de JS se limpia (`accessToken === null`), pero la cookie `refresh_token` (`HttpOnly`) sigue viva en el navegador.
   - Al montar `AuthProvider`, se ejecuta automáticamente **`POST /auth-api/v1/auth/refresh`** (`isBootstrapping = true`).
   - `pichanguinha-auth` valida la cookie (`SHA-256(rawToken)`), verifica expiración/revocación, **rota** el refresh token (emite uno nuevo en `Set-Cookie` y marca el anterior como reemplazado) y devuelve un nuevo **`accessToken` + `user`**.
   - `RequireAuth` espera a que termine `isBootstrapping` antes de decidir si redirige a `/login` (cero parpadeos al recargar `/perfil` o `/favoritos`).
2. **Al expirar el Access Token tras 15 min de uso:**
   - Si una llamada protegida responde `401 Unauthorized`, el cliente HTTP invoca **`refreshSessionOnce()`** usando una **promesa singleton compartida (`refreshPromise`)**: si 3 peticiones fallan a la vez por `401`, solo se dispara **un** `POST /refresh` y las 3 peticiones se reintentan con el nuevo Bearer token.
3. **Cierre de sesión (`/logout` y `/logout-all`):** revoca la familia actual (o todas las sesiones del usuario en todos los dispositivos) y limpia la cookie (`Max-Age=0`).

### 3.4. Autorización Cruzada en `pichanguinha-fc`

- `pichanguinha-fc` descarga y cachea `GET {APP_AUTH_JWKS_URL}/.well-known/jwks.json`.
- `JwtAuthFilter` valida firma `RS256`, `iss` (`pichanguinha-auth`), `aud` y `exp`.
- Extrae `sub` (`UUID` del usuario) y `role` (`ROLE_USER` / `ROLE_ADMIN`) para poblar `SecurityContextHolder`.
- La tabla `user_favorite_teams(user_id UUID NOT NULL, team_id BIGINT NOT NULL REFERENCES teams(id))` vive en `pichanguinha-fc` (Flyway `V3`), permitiendo consultar los partidos de tus favoritos en una sola consulta SQL sin llamadas internas entre backends.

---

## 4. Matriz de Posibles Errores, Contratiempos y Mitigaciones

| # | Posible error o contratiempo | Impacto | Mitigación de diseño incluida |
| :-: | :--- | :--- | :--- |
| 1 | **Bloqueo de cookies cross-site en Safari / iOS / Brave** (`vercel.app` ↔ `railway.app`) | La sesión se pierde al recargar (`F5`) en iPhone/Mac porque Safari bloquea cookies `SameSite=None` de terceros. | Rewrites **same-origin** en `vercel.json`: `/auth-api/:path*` → `pichanguinha-auth` y `/api/:path*` → `pichanguinha-fc`. El navegador ve todo bajo el mismo dominio y usa **`SameSite=Lax; HttpOnly; Secure`**. |
| 2 | **Orden de rewrites en `vercel.json` + cortes de SSE** | Si el fallback SPA `/(.*) -> /index.html` va primero, intercepta `/api/*` y devuelve HTML. Si SSE pasa por Vercel Edge, se corta por timeout. | Colocar `/auth-api/:path*` y `/api/:path*` **antes** de `/(.*) -> /index.html`. Mantener el stream **SSE `/api/v1/stream/**` directo a Railway** sin pasar por el proxy de Vercel. |
| 3 | **CORS con `allowCredentials(true)`** | El navegador rechaza respuestas con cookie si `Access-Control-Allow-Origin` es `*` o si falta `Authorization` en `allowedHeaders`. | Configurar `APP_CORS_ALLOWED_ORIGINS` con orígenes explícitos (ej. `http://localhost:5173`, `https://pichanguinha-fc-web.vercel.app`), `allowCredentials(true)` y headers `Authorization, Content-Type`. |
| 4 | **Falsa detección de robo de Refresh Token por peticiones paralelas o red móvil inestable** | Al expirar el JWT, 2 requests simultáneos o un reintento de red tras microcorte disparan `/refresh` con el token anterior y revocan toda la sesión por error. | Cola singleton **`refreshPromise`** en React (`authApi.ts`) **+** **ventana de gracia de ~10 segundos** en `pichanguinha-auth` para tokens recién rotados antes de revocar el `family_id`. |
| 5 | **Orden de arranque entre `pichanguinha-fc` y `pichanguinha-auth` para leer JWKS** | Si `pichanguinha-fc` exige descargar `/.well-known/jwks.json` al iniciar y `pichanguinha-auth` aún está desplegando en Railway, `pichanguinha-fc` falla al arrancar. | Carga **perezosa (*lazy*)** y refresco periódico en memoria en `pichanguinha-fc` (con fallback opcional `APP_AUTH_PUBLIC_KEY_PEM` si falla la red), sin bloquear nunca el arranque del servicio de partidos. |
| 6 | **Parpadeo a `/login` al recargar `/perfil` o `/favoritos`** | React renderiza `RequireAuth` antes de que termine el primer `/refresh` y expulsa al usuario a `/login` aunque tenga sesión válida. | Estado explícito **`isBootstrapping`** en `AuthContext`: mientras está en curso el `/refresh` inicial, `RouteGuards` muestra un skeleton/spinner neutro antes de redirigir. |
| 7 | **Conflicto de historial Flyway o tablas al compartir PostgreSQL** | Dos servicios apuntando al mismo `public` schema chocan en `flyway_schema_history`. | Crear base de datos separada **`pichanguinha_auth`** (o schema dedicado `auth` con `spring.flyway.schemas=auth`) para `pichanguinha-auth`, completamente aislada de `pichanguinha_fc`. |
| 8 | **Pérdida de clave privada RSA o filtración en Git** | Si Railway regenera una clave RSA efímera en cada deploy, invalida los tokens activos; si una `.pem` llega a Git, compromete toda la auth. | `.gitignore` bloquea `.env`, `*.pem`, `*.key`, `*.p12`, `*.jks`. En producción la clave RSA se inyecta por variable de entorno (`APP_JWT_PRIVATE_KEY_PEM`) y falla rápido al arrancar si falta; en `dev`/`test` local se genera automáticamente en memoria si no se define. |
| 9 | **Desfase de reloj (*clock skew*) en 2FA TOTP** | Un usuario con reloj adelantado/atrasado 15–30 s ve códigos válidos rechazados. | Verificación RFC 6238 con tolerancia de **±1 paso (30 s)** y registro del último paso usado por usuario para impedir reuso del mismo código de 6 dígitos. |
| 10 | **Fuerza bruta y enumeración de cuentas** | Atacantes prueban listas de emails/claves o detectan qué correos existen por tiempos/mensajes de error. | Rate limit estricto en `/auth/**` (15 req/min/IP), bloqueo temporal tras N fallos, mensajes idénticos `"Credenciales inválidas"` en `/login` y respuesta `200` genérica en `/forgot-password`. |

---

## 5. Hoja de Ruta por Fases y Ramas

### Fase 1 — Integración Clara de Rutas en `pichanguinha-fc-web` (`feat/react-router-architecture`)
- Instalar `react-router-dom` v7.
- Refactorizar `App.tsx` en un shell/layout compartido + **`DashboardPage`** en `/` manteniendo intactos marcadores en vivo, SSE, tabla proyectada y Centro del Partido.
- Definir rutas claras:
  - `/` → `DashboardPage` (pública)
  - `/login`, `/register`, `/forgot-password`, `/reset-password` → vistas públicas para invitados
  - `/favoritos`, `/perfil` → rutas protegidas (en Fase 1 con vista base/placeholder de estado de auth, listas para conectar en Fase 3)
  - `/admin/usuarios` → ruta exclusiva `ADMIN`
  - `*` → página `NotFoundPage` limpia con retorno a `/`
- Actualizar `vercel.json` (rewrites preparados y fallback SPA) y agregar pruebas de navegación con `MemoryRouter`.

### Fase 2 — Core de Identidad en `pichanguinha-auth` (`feat/auth-service-core`)
- Scaffold Maven/Gradle **Java 25 + Spring Boot 4.2 + Spring Security + PostgreSQL + Flyway**.
- Migración `V1__init_auth_schema.sql`: `users` (`UUID`), `refresh_tokens`, `password_reset_tokens`, `user_recovery_codes`.
- `Argon2idPasswordEncoder`, `RsaJwtService` (`RS256` + `/.well-known/jwks.json`), `RateLimitFilter` en `/api/v1/auth/**`.
- Endpoints: `/register`, `/login`, `/refresh` (rotación + cookie `HttpOnly; SameSite=Lax`), `/logout`, `/logout-all`, `/me/profile`, `/me/password`, `/me/sessions` (listar/revocar), `/admin/users` (paginado + cambio rol/estado).
- Suite completa de tests de integración + GitHub Actions CI.

### Fase 3 — Sesiones Persistentes y Formularios Reales en `pichanguinha-fc-web`
- Implementar `src/services/authApi.ts` y cliente HTTP con `credentials: 'include'`, header `Authorization: Bearer` y cola singleton `refreshPromise` en `401`.
- Implementar `AuthContext` (`isBootstrapping`, auto-refresh al recargar, estado de usuario y rol) y `RouteGuards` (`RequireAuth`, `RequireAdmin`, `GuestOnly`).
- Conectar `LoginPage`, `RegisterPage` (con barra de fortaleza), `ProfilePage` (datos, sesiones activas y cambio de clave) y `AdminUsersPage`.

### Fase 4 — Resource Server JWKS + Equipos Favoritos en `pichanguinha-fc` (`feat/jwt-resource-server-favorites`)
- Agregar verificación `RS256` vía `/.well-known/jwks.json` (`JwtAuthFilter`) coexistiendo con `ApiKeyAuthFilter` en `/api/v1/admin/**`.
- Migración Flyway **`V3__create_user_favorites.sql`**: `user_favorite_teams(id, user_id UUID, team_id BIGINT REFERENCES teams(id), created_at)`.
- Endpoints `/api/v1/teams?q=...` y `/api/v1/me/favorites/teams` + `/api/v1/me/favorites/matches`.
- Activar `FavoritesPage` (`/favoritos`) y estrella `★` rápida en `StandingsTable` y `MatchCenterModal`.

### Fase 5 — Recuperación de Contraseña y 2FA TOTP Completo
- `EmailSender` (`LoggingEmailSender` en local + `ResendEmailSender` en producción) + flujos `/forgot-password` y `/reset-password?token=...`.
- `TotpService` (AES-256-GCM + RFC 6238), `qrcode` en cliente para QR 2FA, 8 códigos de respaldo y paso 2FA en `/login`.
