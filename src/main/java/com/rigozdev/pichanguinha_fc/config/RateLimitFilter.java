package com.rigozdev.pichanguinha_fc.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

public class RateLimitFilter extends OncePerRequestFilter {

	private static final long WINDOW_MILLIS = 60_000L;

	private final int maxRequestsPerMinute;
	private final ConcurrentHashMap<String, ClientWindow> windows = new ConcurrentHashMap<>();

	public RateLimitFilter(int maxRequestsPerMinute) {
		this.maxRequestsPerMinute = Math.max(10, maxRequestsPerMinute);
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain
	) throws ServletException, IOException {
		String clientIp = extractClientIp(request);
		long now = Instant.now().toEpochMilli();

		ClientWindow window = windows.compute(clientIp, (ip, existing) -> {
			if (existing == null || now - existing.windowStartMillis >= WINDOW_MILLIS) {
				return new ClientWindow(now, new AtomicInteger(1));
			}
			existing.count.incrementAndGet();
			return existing;
		});

		if (window.count.get() > maxRequestsPerMinute) {
			long retryAfterSeconds = Math.max(1, (WINDOW_MILLIS - (now - window.windowStartMillis)) / 1000);
			response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
			response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
			response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
			response.getWriter().write("""
					{"type":"about:blank","title":"Too Many Requests","status":429,"detail":"Rate limit exceeded. Please retry shortly."}
					""");
			return;
		}

		filterChain.doFilter(request, response);
	}

	private String extractClientIp(HttpServletRequest request) {
		String forwarded = request.getHeader("X-Forwarded-For");
		if (forwarded != null && !forwarded.isBlank()) {
			return forwarded.split(",")[0].trim();
		}
		return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
	}

	private record ClientWindow(long windowStartMillis, AtomicInteger count) {}
}
