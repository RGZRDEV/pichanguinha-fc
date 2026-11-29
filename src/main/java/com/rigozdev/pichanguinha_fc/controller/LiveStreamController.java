package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.service.LiveStreamService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/stream")
public class LiveStreamController {

	private final LiveStreamService liveStreamService;

	public LiveStreamController(LiveStreamService liveStreamService) {
		this.liveStreamService = liveStreamService;
	}

	@GetMapping(value = "/matches", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter streamMatches(
			@RequestParam(required = false) String competition,
			HttpServletRequest request,
			HttpServletResponse response
	) {
		response.setHeader("Cache-Control", "no-cache, no-transform");
		response.setHeader("X-Accel-Buffering", "no");

		String forwarded = request.getHeader("X-Forwarded-For");
		String clientIp = (forwarded != null && !forwarded.isBlank())
				? forwarded.split(",")[0].trim()
				: request.getRemoteAddr();
		return liveStreamService.subscribe(competition, clientIp != null ? clientIp : "unknown");
	}
}
