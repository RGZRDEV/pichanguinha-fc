package com.rigozdev.pichanguinha_fc.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class ApiKeyAuthFilter extends OncePerRequestFilter {

	public static final String API_KEY_HEADER = "X-API-Key";

	private final byte[] expectedKeyBytes;

	public ApiKeyAuthFilter(String adminApiKey) {
		this.expectedKeyBytes = adminApiKey == null
				? new byte[0]
				: adminApiKey.getBytes(StandardCharsets.UTF_8);
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		String path = request.getRequestURI();
		return path == null || !path.startsWith("/api/v1/admin/");
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain
	) throws ServletException, IOException {
		String providedKey = request.getHeader(API_KEY_HEADER);

		if (expectedKeyBytes.length > 0 && providedKey != null && !providedKey.isBlank()) {
			byte[] providedBytes = providedKey.getBytes(StandardCharsets.UTF_8);
			if (MessageDigest.isEqual(expectedKeyBytes, providedBytes)) {
				var auth = new UsernamePasswordAuthenticationToken(
						"admin-api-client",
						null,
						List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
				);
				SecurityContextHolder.getContext().setAuthentication(auth);
			}
		}

		filterChain.doFilter(request, response);
	}
}
