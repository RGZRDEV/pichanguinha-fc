package com.rigozdev.pichanguinha_fc.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

public class RateLimitFilter extends OncePerRequestFilter {

	static final long WINDOW_MILLIS = 60_000L;
	private static final int EVICTION_SIZE_THRESHOLD = 512;

	private final int maxRequestsPerMinute;
	private final Clock clock;
	private final ConcurrentHashMap<String, ClientWindow> windows = new ConcurrentHashMap<>();
	private final AtomicLong lastEvictionMillis;

	public RateLimitFilter(int maxRequestsPerMinute) {
		this(maxRequestsPerMinute, Clock.systemUTC());
	}

	RateLimitFilter(int maxRequestsPerMinute, Clock clock) {
		this.maxRequestsPerMinute = Math.max(10, maxRequestsPerMinute);
		this.clock = clock;
		this.lastEvictionMillis = new AtomicLong(clock.millis());
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain
	) throws ServletException, IOException {
		String clientIp = extractClientIp(request);
		long now = clock.millis();
		evictExpiredIfNeeded(now);

		ClientWindow window = windows.compute(clientIp, (ip, existing) -> {
			if (existing == null || now - existing.windowStartMillis() >= WINDOW_MILLIS) {
				return new ClientWindow(now, new AtomicInteger(1));
			}
			existing.count().incrementAndGet();
			return existing;
		});

		if (window.count().get() > maxRequestsPerMinute) {
			long retryAfterSeconds = Math.max(1, (WINDOW_MILLIS - (now - window.windowStartMillis())) / 1000);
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

	private void evictExpiredIfNeeded(long now) {
		long last = lastEvictionMillis.get();
		boolean intervalElapsed = now - last >= WINDOW_MILLIS;
		boolean aboveThreshold = windows.size() >= EVICTION_SIZE_THRESHOLD;
		if ((intervalElapsed || aboveThreshold) && lastEvictionMillis.compareAndSet(last, now)) {
			windows.entrySet().removeIf(entry -> now - entry.getValue().windowStartMillis() >= WINDOW_MILLIS);
		}
	}

	private String extractClientIp(HttpServletRequest request) {
		// server.forward-headers-strategy=framework resolves trusted proxy headers into remoteAddr safely.
		String remoteAddr = request.getRemoteAddr();
		return (remoteAddr != null && !remoteAddr.isBlank()) ? remoteAddr.trim() : "unknown";
	}

	int trackedClientCount() {
		return windows.size();
	}

	private record ClientWindow(long windowStartMillis, AtomicInteger count) {}
}
