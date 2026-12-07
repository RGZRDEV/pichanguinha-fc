package com.rigozdev.pichanguinha_fc.config;

import com.rigozdev.pichanguinha_fc.security.JwksJwtVerifier;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

	private final AppProperties appProperties;
	private final JwksJwtVerifier jwksJwtVerifier;

	public SecurityConfig(AppProperties appProperties, JwksJwtVerifier jwksJwtVerifier) {
		this.appProperties = appProperties;
		this.jwksJwtVerifier = jwksJwtVerifier;
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		var rateLimitFilter = new RateLimitFilter(appProperties.security().rateLimit().requestsPerMinute());
		var apiKeyAuthFilter = new ApiKeyAuthFilter(appProperties.security().adminApiKey());
		var jwtAuthFilter = new JwtAuthFilter(jwksJwtVerifier);

		return http
				.csrf(AbstractHttpConfigurer::disable)
				.cors(Customizer.withDefaults())
				.sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.headers(headers -> headers
						.contentTypeOptions(Customizer.withDefaults())
						.frameOptions(frame -> frame.deny())
						.referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
				)
				.exceptionHandling(ex -> ex
						.authenticationEntryPoint((request, response, authException) -> {
							response.setStatus(HttpStatus.UNAUTHORIZED.value());
							response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
							response.getWriter().write("""
									{"type":"about:blank","title":"Unauthorized","status":401,"detail":"Authentication is required (Bearer JWT or X-API-Key)."}
									""");
						})
						.accessDeniedHandler((request, response, accessDeniedException) -> {
							response.setStatus(HttpStatus.FORBIDDEN.value());
							response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
							response.getWriter().write("""
									{"type":"about:blank","title":"Forbidden","status":403,"detail":"Access denied."}
									""");
						})
				)
				.authorizeHttpRequests(auth -> auth
						.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
						.requestMatchers(HttpMethod.GET,
								"/api/v1/health",
								"/api/v1/competitions",
								"/api/v1/competitions/**",
								"/api/v1/matches/**",
								"/api/v1/standings/**",
								"/api/v1/teams",
								"/api/v1/teams/**",
								"/api/v1/stream/**",
								"/v3/api-docs",
								"/v3/api-docs/**",
								"/swagger-ui.html",
								"/swagger-ui/**"
						).permitAll()
						.requestMatchers("/api/v1/me/**").authenticated()
						.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
						.anyRequest().denyAll()
				)
				.addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
				.addFilterBefore(apiKeyAuthFilter, UsernamePasswordAuthenticationFilter.class)
				.addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
				.build();
	}

	@Bean
	public UserDetailsService userDetailsService() {
		return username -> {
			throw new UsernameNotFoundException("Interactive user login is handled by pichanguinha-auth.");
		};
	}

	@Bean
	public CorsConfigurationSource corsConfigurationSource() {
		CorsConfiguration config = new CorsConfiguration();
		List<String> origins = appProperties.security().corsAllowedOrigins();
		config.setAllowedOrigins(origins != null && !origins.isEmpty() ? origins : List.of("http://localhost:5173"));
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "X-API-Key", "Cache-Control", "Last-Event-ID"));
		config.setExposedHeaders(List.of("Retry-After"));
		config.setAllowCredentials(false);
		config.setMaxAge(3600L);

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/api/**", config);
		return source;
	}
}
