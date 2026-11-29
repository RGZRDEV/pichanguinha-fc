package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.dto.MatchResponse;
import com.rigozdev.pichanguinha_fc.dto.StandingResponse;
import java.util.List;

public final class LiveEvents {

	private LiveEvents() {}

	public record MatchUpdatedEvent(String competitionCode, MatchResponse match) {}

	public record StandingsUpdatedEvent(String competitionCode, List<StandingResponse> standings) {}
}
