package com.rigozdev.pichanguinha_fc.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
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
						.description("""
								API REST y streaming SSE en tiempo real para marcadores de fútbol, estadísticas de partidos, tablas de posiciones y favoritos por usuario.
								Los endpoints públicos están bajo `/api/v1/**`; `/api/v1/me/**` requiere Bearer JWT RS256 emitido por `pichanguinha-auth`; `/api/v1/admin/**` acepta `X-API-Key` o Bearer JWT con rol `ADMIN`.
								"""))
				.components(new Components()
						.addSecuritySchemes(ADMIN_API_KEY_SCHEME, new SecurityScheme()
								.name(ApiKeyAuthFilter.API_KEY_HEADER)
								.type(SecurityScheme.Type.APIKEY)
								.in(SecurityScheme.In.HEADER)
								.description("Clave de administración para endpoints `/api/v1/admin/**`"))
						.addSecuritySchemes(BEARER_JWT_SCHEME, new SecurityScheme()
								.type(SecurityScheme.Type.HTTP)
								.scheme("bearer")
								.bearerFormat("JWT")
								.description("Access Token JWT RS256 emitido por pichanguinha-auth")));
	}
}
