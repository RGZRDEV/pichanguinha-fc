package com.rigozdev.pichanguinha_fc.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

	@Test
	void enforcesRateLimitByRemoteAddrAndIgnoresSpoofedForwardedFor() throws Exception {
		MutableClock clock = new MutableClock(1_000_000L);
		RateLimitFilter filter = new RateLimitFilter(10, clock);

		for (int i = 0; i < 10; i++) {
			MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/health");
			req.setRemoteAddr("198.51.100.10");
			req.addHeader("X-Forwarded-For", "203.0.113." + i);
			MockHttpServletResponse res = new MockHttpServletResponse();

			filter.doFilter(req, res, new MockFilterChain());
			assertThat(res.getStatus()).isEqualTo(200);
		}

		MockHttpServletRequest blockedReq = new MockHttpServletRequest("GET", "/api/v1/health");
		blockedReq.setRemoteAddr("198.51.100.10");
		blockedReq.addHeader("X-Forwarded-For", "203.0.113.99");
		MockHttpServletResponse blockedRes = new MockHttpServletResponse();

		filter.doFilter(blockedReq, blockedRes, new MockFilterChain());

		assertThat(blockedRes.getStatus()).isEqualTo(429);
		assertThat(blockedRes.getHeader("Retry-After")).isNotBlank();
		assertThat(blockedRes.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		assertThat(filter.trackedClientCount()).isEqualTo(1);
	}

	@Test
	void evictsExpiredWindowsAfterWindowElapses() throws Exception {
		MutableClock clock = new MutableClock(1_000_000L);
		RateLimitFilter filter = new RateLimitFilter(10, clock);

		for (int i = 0; i < 5; i++) {
			MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/health");
			req.setRemoteAddr("192.0.2." + i);
			filter.doFilter(req, new MockHttpServletResponse(), new MockFilterChain());
		}
		assertThat(filter.trackedClientCount()).isEqualTo(5);

		clock.advanceMillis(RateLimitFilter.WINDOW_MILLIS + 1_000L);

		MockHttpServletRequest freshReq = new MockHttpServletRequest("GET", "/api/v1/health");
		freshReq.setRemoteAddr("198.51.100.42");
		MockHttpServletResponse freshRes = new MockHttpServletResponse();
		filter.doFilter(freshReq, freshRes, new MockFilterChain());

		assertThat(freshRes.getStatus()).isEqualTo(200);
		assertThat(filter.trackedClientCount()).isEqualTo(1);
	}

	private static final class MutableClock extends Clock {
		private final AtomicLong millis;

		private MutableClock(long initialMillis) {
			this.millis = new AtomicLong(initialMillis);
		}

		void advanceMillis(long delta) {
			millis.addAndGet(delta);
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return Instant.ofEpochMilli(millis.get());
		}
	}
}
