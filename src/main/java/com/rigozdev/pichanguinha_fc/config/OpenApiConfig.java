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

								### Competiciones Soportadas (9 ligas)
								`PL` (Premier League), `CLI` (Copa Libertadores), `CHI` (Liga de Primera Chile), `ARG` (Liga Profesional Argentina), `MLS` (MLS), `PD` (La Liga), `CL` (Champions League), `SA` (Serie A), `BL1` (Bundesliga).

								### Arquitectura y Seguridad
								- **Endpoints públicos (`/api/v1/health`, `/competitions/**`, `/matches/**`, `/teams/**`, `/stream/**`):** acceso libre sujeto a rate limit por IP (`APP_RATE_LIMIT_RPM`) y límite SSE concurrente (`APP_MAX_SSE_PER_IP`).
								- **Resource Server JWT (`BearerAuth`):** `/api/v1/me/favorites/**` valida Access Tokens `RS256` emitidos por [`pichanguinha-auth`](https://auth.pichanguinha.dev/.well-known/jwks.json) de forma stateless mediante JWKS.
								- **Administración (`/api/v1/admin/**`):** acepta `X-API-Key` (`ApiKeyAuth`) o Bearer JWT con rol `ADMIN`.
								- **Proveedores configurables:** `api-football` (producción Pro), `espn` (desarrollo sin key), `football-data` y `simulated`.
								- **Errores estandarizados:** respuestas **RFC 7807 (`application/problem+json`)**.
								"""))
				.servers(List.of(
						new Server().url("/").description("Servidor actual (auto-detectado: Local, Staging o Producción)"),
						new Server().url("https://api.pichanguinha.dev").description("Producción (Railway)"),
						new Server().url("http://localhost:8080").description("Desarrollo Local")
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
