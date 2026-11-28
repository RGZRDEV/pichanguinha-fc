package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.service.QueryService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/matches")
public class MatchController {

	private final QueryService queryService;

	public MatchController(QueryService queryService) {
		this.queryService = queryService;
	}

	@GetMapping("/live")
	public List<MatchResponse> getLiveMatches() {
		return queryService.getLiveMatches();
	}

	@GetMapping("/{id}")
	public MatchResponse getMatch(@PathVariable Long id) {
		return queryService.getMatchById(id);
	}
}
