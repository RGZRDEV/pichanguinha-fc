package com.rigozdev.pichanguinha_fc.controller;

import com.rigozdev.pichanguinha_fc.dto.CompetitionResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.dto.StandingResponse;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.service.QueryService;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/competitions")
@Validated
public class CompetitionController {

	private final QueryService queryService;

	public CompetitionController(QueryService queryService) {
		this.queryService = queryService;
	}

	@GetMapping
	public List<CompetitionResponse> listCompetitions() {
		return queryService.getCompetitions();
	}

	@GetMapping("/{code}/matches")
	public List<MatchResponse> getMatches(
			@PathVariable @Pattern(regexp = "^[A-Za-z0-9_-]{2,16}$") String code,
			@RequestParam(required = false) MatchStatus status,
			@RequestParam(required = false) Integer matchday
	) {
		return queryService.getMatchesByCompetition(code, status, matchday);
	}

	@GetMapping("/{code}/standings")
	public List<StandingResponse> getStandings(
			@PathVariable @Pattern(regexp = "^[A-Za-z0-9_-]{2,16}$") String code
	) {
		return queryService.getStandingsByCompetition(code);
	}
}
