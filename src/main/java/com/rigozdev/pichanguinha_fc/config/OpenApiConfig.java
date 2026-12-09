package com.rigozdev.pichanguinha_fc.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

	public static final String ADMIN_API_KEY_SCHEME = "ApiKeyAuth";
	public static final String BEARER_JWT_SCHEME = "BearerAuth";

	@Bean
	public OpenAPI pichanguinhaOpenApi(ObjectProvider<BuildProperties> buildPropertiesProvider) {
		BuildProperties buildProperties = buildPropertiesProvider.getIfAvailable();
		String appVersion = buildProperties != null ? buildProperties.getVersion() : "dev";

		return new OpenAPI()
				.info(new Info()
						.title("Pichanguinha FC API")
						.version(appVersion)
						.contact(new Contact()
								.name("Pichanguinha FC")
								.url("https://www.pichanguinha.dev"))
						.description("""
								API REST y streaming **SSE (Server-Sent Events)** en tiempo real para marcadores de fútbol, Match Center completo, tablas de posiciones con reconciliación inmediata y seguimiento de equipos favoritos.

								### Rol en el ecosistema de 3 repositorios
								- **`pichanguinha-fc`** *(este servicio, puerto `8080`)*: sincroniza ligas, partidos, tablas y goleadores desde proveedores deportivos (`api-football`, `espn`, `football-data` o `simulated`), los guarda en `pichanguinha_fc` y transmite goles al instante por SSE.
								- **`pichanguinha-auth`** (puerto `8082` / `auth.pichanguinha.dev`): microservicio independiente que gestiona usuarios y firma Access Tokens JWT `RS256`. Este servidor solo consulta su endpoint público `GET /.well-known/jwks.json` para validar tokens sin compartir secretos.
								- **`pichanguinha-fc-web`** (puerto `5173` / `www.pichanguinha.dev`): interfaz React que consume estas rutas para mostrar marcadores, Match Center, favoritos y stream en vivo.

								### Cómo probar esta API desde Swagger UI (paso a paso)
								1. **Elige el servidor en el menú `Servers`:** `/` ejecuta contra el mismo servidor donde abriste Swagger UI (recomendado); `https://api.pichanguinha.dev` apunta a Producción y `http://localhost:8080` a tu entorno local.
								2. **Endpoints públicos (`/health`, `/competitions/**`, `/matches/**`, `/teams`):** haz clic en **Try it out** → **Execute** directamente sin credenciales.
								3. **Favoritos (`/api/v1/me/favorites/**`):** primero inicia sesión en `pichanguinha-auth`, copia el `accessToken`, haz clic arriba a la derecha en **Authorize** → pega el token en **`BearerAuth`** (sin escribir `Bearer `) y vuelve aquí para probar.
								4. **Administración (`/api/v1/admin/**`):** en **Authorize**, ingresa la clave en **`ApiKeyAuth`** (`X-API-Key`, en local `dev-pichanguinha-secret-key-2026`) **o** autentícate con un JWT **`BearerAuth`** de rol `ADMIN`.
								5. **Stream SSE (`GET /api/v1/stream/matches`):** al ser una conexión abierta continua (`text/event-stream`), Swagger UI se quedará esperando eventos; pruébalo mejor en consola con `curl -N http://localhost:8080/api/v1/stream/matches`.

								### Competiciones Soportadas (9 ligas)
								`PL` (Premier League), `CLI` (Copa Libertadores), `CHI` (Liga de Primera Chile), `ARG` (Liga Profesional Argentina), `MLS` (MLS), `PD` (La Liga), `CL` (Champions League), `SA` (Serie A), `BL1` (Bundesliga).

								### Arquitectura y Seguridad
								- **Endpoints públicos (`/api/v1/health`, `/competitions/**`, `/matches/**`, `/teams/**`, `/stream/**`):** acceso libre sujeto a rate limit por IP (`APP_RATE_LIMIT_RPM`) y límite SSE concurrente (`APP_MAX_SSE_PER_IP`).
								- **Resource Server JWT (`BearerAuth`):** `/api/v1/me/favorites/**` valida Access Tokens `RS256` emitidos por [`pichanguinha-auth`](https://auth.pichanguinha.dev/.well-known/jwks.json) de forma stateless mediante JWKS.
								- **Administración (`/api/v1/admin/**`):** acepta `X-API-Key` (`ApiKeyAuth`) o Bearer JWT con rol `ADMIN`.
								- **Proveedores configurables:** `api-football` (producción Pro), `espn` (desarrollo sin API key), `football-data` y `simulated` (demo con goles forzados).
								- **Errores estandarizados:** respuestas **RFC 7807 (`application/problem+json`)**.
								"""))
				.servers(List.of(
						new Server().url("/").description("Servidor actual (auto-detectado: Local, Staging o Producción)"),
						new Server().url("https://api.pichanguinha.dev").description("Producción — Railway (dominio personalizado)"),
						new Server().url("http://localhost:8080").description("Desarrollo Local — Gradle bootRun (puerto 8080)")
				))
				.components(new Components()
						.addSecuritySchemes(ADMIN_API_KEY_SCHEME, new SecurityScheme()
								.name(ApiKeyAuthFilter.API_KEY_HEADER)
								.type(SecurityScheme.Type.APIKEY)
								.in(SecurityScheme.In.HEADER)
								.description("Clave de administración `X-API-Key` para `/api/v1/admin/**`."))
						.addSecuritySchemes(BEARER_JWT_SCHEME, new SecurityScheme()
								.type(SecurityScheme.Type.HTTP)
								.scheme("bearer")
								.bearerFormat("JWT")
								.description("Access Token JWT RS256 emitido por `pichanguinha-auth` (requerido en `/api/v1/me/**`; opcional con rol `ADMIN` en `/api/v1/admin/**`).")));
	}
}
