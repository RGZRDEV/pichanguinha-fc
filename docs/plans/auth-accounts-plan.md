# Plan de Implementación — Módulo de Usuarios, Auth (JWT + 2FA + Recovery), Favoritos y Rutas React

> Copia portable en Git para revisión entre **Windows** y **macOS** antes de iniciar la implementación en la rama `feat/auth-accounts` (en ambos repositorios: `pichanguinha-fc` y `pichanguinha-fc-web`).

## Objetivo

Incorporar un sistema completo, seguro y escalable de **cuentas de usuario, autenticación, autorización por roles, perfil, equipos favoritos, recuperación de contraseña y autenticación en dos pasos (2FA TOTP)**, acompañado de una arquitectura de **rutas/páginas con React Router** en `pichanguinha-fc-web` que separe limpiamente cada sección sin obligar al usuario a iniciar sesión para ver marcadores en vivo.

---

## Arquitectura General

```mermaid
flowchart LR
    subgraph Web["pichanguinha-fc-web (React 19 + React Router)"]
        R1["/ (Dashboard en vivo)"]
        R2["/login & /register"]
        R3["/forgot-password & /reset-password"]
        R4["/favoritos (Auth)"]
        R5["/perfil (Perfil + 2FA + Sesiones)"]
        R6["/admin/usuarios (Solo ADMIN)"]
        AC["AuthContext (Access JWT en memoria)"]
    end

    subgraph API["pichanguinha-fc (Spring Boot 4.2 + Java 25)"]
        RL["RateLimitFilter (estricto en /auth/**)"]
        JF["JwtAuthFilter + ApiKeyAuthFilter"]
        AUTH["AuthController (/api/v1/auth/**)"]
        ME["UserProfileController (/api/v1/me/**)"]
        ADM["AdminUserController (/api/v1/admin/users)"]
        TOTP["TotpService (RFC 6238 + AES-GCM)"]
        MAIL["EmailSender (Local log / Resend-SMTP)"]
    end

    subgraph DB["PostgreSQL 16 (Flyway V3)"]
        U["users"]
        RT["refresh_tokens"]
        PR["password_reset_tokens"]
        RC["user_recovery_codes"]
        FAV["user_favorite_teams"]
    end

    Web -->|"Authorization: Bearer JWT + Cookie HttpOnly"| RL --> JF
    JF --> AUTH & ME & ADM
    AUTH --> TOTP & MAIL & U & RT & PR & RC
    ME --> U & FAV & RT
    ADM --> U
```

### Flujo de Autenticación (Access JWT en memoria + Refresh Cookie `HttpOnly` + 2FA)

```mermaid
sequenceDiagram
    actor User as Usuario
    participant FE as React (AuthContext)
    participant BE as Spring Boot API
    participant DB as PostgreSQL

    User->>FE: Ingresa email + password en /login
    FE->>BE: POST /api/v1/auth/login
    BE->>DB: Busca user y valida BCrypt(12)
    alt 2FA desactivado
        BE->>DB: Guarda hash SHA-256 de Refresh Token (family_id)
        BE-->>FE: 200 OK { accessToken (15m), user } + Set-Cookie(refresh_token, HttpOnly)
        FE->>FE: Guarda accessToken en memoria y redirige
    else 2FA activo
        BE-->>FE: 200 OK { requiresTwoFactor: true, challengeToken (5m) }
        User->>FE: Ingresa código TOTP 6 dígitos (o código de respaldo)
        FE->>BE: POST /api/v1/auth/2fa/verify { challengeToken, code }
        BE->>DB: Verifica TOTP (AES-GCM) y emite sesión + Refresh Token
        BE-->>FE: 200 OK { accessToken (15m), user } + Set-Cookie(refresh_token, HttpOnly)
    end
```

---

## Decisiones Pendientes de Confirmación antes de Ejecutar

> [!IMPORTANT]
> **1. Transporte de la cookie `HttpOnly` entre Vercel y Railway (decisión clave para Safari/iOS):**
> Actualmente el frontend corre en `pichanguinha-fc-web.vercel.app` y el backend en `pichanguinha-fc-production.up.railway.app` (dominios distintos).
> - **Opción recomendada:** agregar un rewrite proxy en `vercel.json` (`/api/:path*` → `https://pichanguinha-fc-production.up.railway.app/api/:path*`) para que las llamadas REST compartan origen (*same-origin*) y la cookie use `SameSite=Lax; HttpOnly; Secure` sin bloqueos de Safari/Brave. *(El stream SSE `/api/v1/stream/**` seguirá conectando directo a Railway para no verse limitado por timeouts de proxy de Vercel).*
> - **Alternativa:** usar dominio propio (`app.tudominio.com` + `api.tudominio.com`) o `SameSite=None; Secure` (con riesgo de bloqueo en Safari con prevención de rastreo).

> [!IMPORTANT]
> **2. Envío de correos para Recuperación de Contraseña:**
> El backend incluirá una interfaz `EmailSender` desacoplada:
> - En **local / tests:** `LoggingEmailSender` imprimirá el enlace de recuperación en consola para probar todo de punta a punta sin credenciales.
> - En **producción (Railway):** definir si se integra **Resend** (API HTTPS gratuita hasta 3.000 correos/mes, ideal en Railway) o **SMTP tradicional** (`spring-boot-starter-mail`).

> [!IMPORTANT]
> **3. Ritmo de entrega sobre `feat/auth-accounts`:**
> - **Opción A:** implementar las 3 fases seguidas en commits separados por fase.
> - **Opción B:** entregar y probar en local fase por fase:
>   - **Fase 1:** Rutas React + Registro/Login + Hashing BCrypt + JWT/Refresh `HttpOnly` + Perfil + Visibilidad de roles + Panel Admin de usuarios paginado.
>   - **Fase 2:** Equipos favoritos (BD + API + página `/favoritos` + estrella `★` rápida en tabla y modal).
>   - **Fase 3:** Recuperación de contraseña (`/forgot-password` & `/reset-password`) + 2FA TOTP (QR generado 100% en cliente + 8 códigos de respaldo + verificación en `/login`).

---

## Cambios Propuestos

### 1. Base de Datos — Migración Flyway `V3` (`pichanguinha-fc`)

#### [NEW] `src/main/resources/db/migration/V3__create_auth_and_favorites.sql`
Crea las tablas nuevas sin tocar `V1` ni `V2`, totalmente compatibles con PostgreSQL 16 y H2 en modo PostgreSQL:

```sql
CREATE TABLE users (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    email VARCHAR(160) NOT NULL UNIQUE,
    username VARCHAR(40) NOT NULL UNIQUE,
    display_name VARCHAR(80) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'USER',
    preferred_competition_code VARCHAR(16),
    bio VARCHAR(240),
    totp_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    totp_secret_encrypted VARCHAR(255),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_login_at TIMESTAMP WITH TIME ZONE
);

CREATE TABLE refresh_tokens (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    family_id VARCHAR(36) NOT NULL,
    user_agent VARCHAR(255),
    ip_address VARCHAR(64),
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    revoked_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE password_reset_tokens (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE user_recovery_codes (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    code_hash VARCHAR(100) NOT NULL,
    used_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE user_favorite_teams (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    team_id BIGINT NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_user_favorite_team UNIQUE (user_id, team_id)
);

CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens(user_id);
CREATE INDEX idx_refresh_tokens_family_id ON refresh_tokens(family_id);
CREATE INDEX idx_password_reset_user_id ON password_reset_tokens(user_id);
CREATE INDEX idx_recovery_codes_user_id ON user_recovery_codes(user_id);
CREATE INDEX idx_user_favorite_teams_user_id ON user_favorite_teams(user_id);
```

---

### 2. Backend — Seguridad, Auth, 2FA, Recovery, Favoritos y Admin (`pichanguinha-fc`)

#### [MODIFY] `build.gradle`
- Agregar `implementation 'com.nimbusds:nimbus-jose-jwt:10.0.2'` (firma y verificación HS256 estándar, ligera y compatible con Java 25).

#### [MODIFY] `src/main/java/com/rigozdev/pichanguinha_fc/config/AppProperties.java`, `src/main/resources/application.properties`, `.env.example`, `.env.production.example`
- Agregar bloque `app.auth`:
  - `jwtSecret` (`APP_JWT_SECRET`, mínimo 32 bytes; validado al arranque en producción)
  - `totpEncryptionKey` (`APP_TOTP_ENCRYPTION_KEY`, clave AES-256-GCM para cifrar secretos 2FA en BD)
  - `accessTokenTtlMinutes` (default `15`)
  - `refreshTokenTtlDays` (default `30`)
  - `cookieSecure` (`APP_AUTH_COOKIE_SECURE`, `false` en local HTTP / `true` en producción HTTPS)
  - `cookieSameSite` (`APP_AUTH_COOKIE_SAME_SITE`, `Lax` por defecto)
  - `frontendBaseUrl` (`APP_FRONTEND_BASE_URL`, para construir el enlace `/reset-password?token=...`)
  - `bootstrapAdminEmail` (`APP_BOOTSTRAP_ADMIN_EMAIL`, opcional)
  - `mail.provider` (`log` | `resend`), `mail.resendApiKey`, `mail.from`

#### [MODIFY] `SecurityConfig.java`, `RateLimitFilter.java`, `OpenApiConfig.java`, `GlobalExceptionHandler.java`
- Registrar bean `PasswordEncoder` (`new BCryptPasswordEncoder(12)`).
- Agregar `JwtAuthFilter` antes de `UsernamePasswordAuthenticationFilter` (convive con `ApiKeyAuthFilter` para `/api/v1/admin/**`).
- Actualizar reglas de autorización (manteniendo *default-deny*):
  - `POST /api/v1/auth/register`, `/login`, `/refresh`, `/logout`, `/2fa/verify`, `/forgot-password`, `/reset-password` → `permitAll()` con **rate limit estricto** (`15 req/min` por IP en `/api/v1/auth/**` para mitigar fuerza bruta).
  - `/api/v1/me/**` → `authenticated()` (`USER` o `ADMIN`).
  - `/api/v1/teams` (`GET` con búsqueda `?q=...` para selector de favoritos) → `permitAll()`.
  - `/api/v1/admin/**` → `hasRole("ADMIN")` (accesible por usuario autenticado con rol `ADMIN` **o** por `X-API-Key` en endpoints técnicos).
- Actualizar CORS: métodos `GET, POST, PUT, PATCH, DELETE, OPTIONS`, headers permitidos incluyendo `Authorization`, y `allowCredentials(true)`.
- Registrar esquema `BearerAuth` en `OpenApiConfig` junto a `ApiKeyAuth`.
- Manejar `UnauthorizedException` (`401`) y `ConflictException` (`409`) como RFC 7807 `ProblemDetail` en `GlobalExceptionHandler`.

#### [NEW] Entidades y Repositorios (`entity/` y `repository/`)
- `UserRole` (`USER`, `ADMIN`), `UserAccount` (`users`), `RefreshToken`, `PasswordResetToken`, `UserRecoveryCode`, `UserFavoriteTeam`.
- `UserAccountRepository` (búsqueda case-insensitive por email/username, paginación `Page<UserAccount>` para admin), `RefreshTokenRepository`, `PasswordResetTokenRepository`, `UserRecoveryCodeRepository`, `UserFavoriteTeamRepository` (con `@EntityGraph(attributePaths = {"team"})`).

#### [NEW] Servicios (`service/auth/` y `service/`)
- `JwtService`: firma y verificación HS256 de Access Tokens (`15m`) y `2FA_PENDING` Challenge Tokens (`5m`).
- `TotpService`: generación de secreto Base32 (160 bits), cifrado/descifrado AES-256-GCM en reposo, verificación RFC 6238 (`HmacSHA1`, 6 dígitos, ventana ±1 paso) y generación de URI `otpauth://totp/Pichanguinha%20FC:...`.
- `AuthService`: registro (normalización de email, validación de contraseña robusta, `BCrypt(12)`, bootstrap admin si coincide email), login (mensaje genérico `"Credenciales inválidas"` para evitar enumeración), rotación de Refresh Token con detección de reuso por `familyId`, logout (individual y global), inicio/confirmación/desactivación de 2FA con 8 códigos de respaldo, y solicitud/confirmación de recuperación de contraseña (respuesta siempre 200 genérica en `forgot-password`).
- `EmailSender` + `LoggingEmailSender` + `ResendEmailSender` (HTTP vía `RestClient` de Spring, sin dependencias extra).
- `UserProfileService`: consulta/edición segura de perfil (`displayName`, `bio`, `preferredCompetitionCode` — **nunca** permite auto-modificar `role` ni `enabled`), listado/revocación de sesiones activas y gestión de equipos favoritos (`listFavorites`, `addFavorite`, `removeFavorite`, `getFavoriteMatches`).
- `AdminUserService`: listado paginado `PageResponse<AdminUserResponse>` con filtro `q`, cambio de rol (`USER` ↔ `ADMIN`, impidiendo quitar el último `ADMIN` activo) y activación/desactivación de cuentas.

#### [NEW] Controladores y DTOs (`controller/` y `dto/`)
- `AuthController` (`/api/v1/auth/**`): `POST /register`, `/login`, `/2fa/verify`, `/refresh`, `/logout`, `/logout-all`, `/forgot-password`, `/reset-password`.
- `UserProfileController` (`/api/v1/me/**`): `GET/PATCH /profile`, `PUT /password`, `GET /sessions`, `DELETE /sessions/{id}`, `POST /2fa/setup`, `POST /2fa/confirm`, `DELETE /2fa`, `GET /favorites/teams`, `PUT/DELETE /favorites/teams/{teamId}`, `GET /favorites/matches`.
- `AdminUserController` (`/api/v1/admin/users`): `GET /api/v1/admin/users?page=0&size=20&q=...`, `PATCH /{id}/role`, `PATCH /{id}/status`.
- `TeamController` (`GET /api/v1/teams?q=...&competition=...`) para el buscador rápido de equipos favoritos.
- DTOs como Java `record` con Jakarta Validation (`@Email`, `@Size`, `@Pattern`, `@NotBlank`).

#### [NEW] `.github/workflows/ci.yml` en `pichanguinha-fc`
- Workflow CI de solo verificación en `push`/`pull_request` (`main`, `develop`) con Java 25 ejecutando `./gradlew test`.

---

### 3. Frontend — React Router, AuthContext, Formularios, Favoritos, Perfil, 2FA y Admin (`pichanguinha-fc-web`)

#### [MODIFY] `package.json` & `vercel.json`
- Agregar `react-router-dom` (v7) para navegación multi-página y `qrcode` (+ `@types/qrcode`) para generar el **código QR 2FA 100% en el navegador** (sin enviar nunca el secreto TOTP a terceros).
- Si se aprueba la opción de proxy en `vercel.json`, agregar rewrite `/api/:path*` → Railway antes del fallback SPA `/(.*) -> /index.html`.

#### [NEW] Arquitectura de Rutas y Contexto (`src/context/`, `src/components/auth/`, `src/pages/`)
- `src/types/auth.ts`: tipos estrictos para `UserProfile`, `UserRole`, `AuthResponse`, `TwoFactorSetupResponse`, `SessionInfo`, `PageResponse<T>`, `AdminUserRow`.
- `src/services/authApi.ts` + actualización de `src/services/api.ts`: soporte `credentials: 'include'`, `Authorization: Bearer <accessToken>` y **auto-refresh silencioso en 401** con cola única.
- `src/context/AuthContext.tsx`: mantiene `accessToken` solo en memoria, restaura sesión vía `POST /api/v1/auth/refresh`, expone `user`, `isAuthenticated`, `isAdmin`, `favoriteTeamIds`, `toggleFavoriteTeam`, `login`, `verifyTwoFactor`, `register`, `logout`, `refreshProfile`.
- `src/components/auth/RouteGuards.tsx`: `RequireAuth`, `RequireAdmin`, `GuestOnly`.
- Refactor de `src/App.tsx` y `src/main.tsx` con `BrowserRouter`, layout compartido (menú de usuario en cabecera con badge de rol `USER`/`ADMIN`) y rutas `React.lazy`:
  - `/` → `DashboardPage` (dashboard en tiempo real actual intacto)
  - `/login` → `LoginPage` (autofill, toggle clave, paso 2FA de 6 dígitos / código de respaldo y enlace a recuperación)
  - `/register` → `RegisterPage` (validación en vivo + barra de fortaleza de contraseña)
  - `/forgot-password` y `/reset-password` → flujo completo de recuperación
  - `/favoritos` → `FavoritesPage` (partidos de tus equipos + buscador instantáneo)
  - `/perfil` → `ProfilePage` (Datos y Preferencias con rol visible solo lectura para `USER`, Seguridad/2FA QR + 8 códigos de respaldo + cambio de clave, y Sesiones activas)
  - `/admin/usuarios` → `AdminUsersPage` (solo `ADMIN`: búsqueda, tabla paginada, cambio de rol y estado)
- Estrella `★` discreta en `src/components/StandingsTable.tsx` y `src/components/MatchCenterModal.tsx` para marcar/desmarcar equipos favoritos con actualización optimista.

---

## Plan de Verificación

### Pruebas Automatizadas
- **Backend (`pichanguinha-fc`):** `./gradlew test` (macOS/Linux) o `.\gradlew.bat test` (Windows) — nuevas suites `AuthAndSecurityIntegrationTest`, `TwoFactorAndRecoveryIntegrationTest`, `FavoritesAndAdminRolesIntegrationTest` y `TotpServiceTest`.
- **Frontend (`pichanguinha-fc-web`):** `npm run lint`, `npm run test`, `npm run build` — nuevas suites `LoginPage.test.tsx`, `RegisterPage.test.tsx`, `ProfilePage.test.tsx` y `RouteGuards.test.tsx`.

### Verificación Manual End-to-End
1. Levantar PostgreSQL local (`docker compose up -d`) + backend simulado (`dev`) + frontend (`npm run dev`).
2. Registrar un usuario desde `/register`, comprobar badge de rol `USER` solo lectura en `/perfil` y bloqueo de `/admin/usuarios`.
3. Marcar equipos con `★` en la tabla de posiciones y verificar `/favoritos`.
4. Activar **2FA** en `/perfil` con Google Authenticator / Authy, guardar códigos de respaldo, cerrar sesión y reingresar por `/login`.
5. Probar `/forgot-password` → enlace en consola del backend → `/reset-password?token=...` → login con la nueva clave.
6. Promover/registrar cuenta `ADMIN` (`APP_BOOTSTRAP_ADMIN_EMAIL`), entrar a `/admin/usuarios`, verificar paginación y cambio de rol.
