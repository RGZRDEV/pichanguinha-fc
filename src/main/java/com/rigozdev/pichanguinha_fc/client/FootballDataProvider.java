package com.rigozdev.pichanguinha_fc.client;

import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalCompetition;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalMatch;
import com.rigozdev.pichanguinha_fc.client.ExternalFootballModels.ExternalStanding;
import java.util.List;

public interface FootballDataProvider {

	String providerName();

	ExternalCompetition fetchCompetition(String competitionCode);

	List<ExternalMatch> fetchMatches(String competitionCode);

	List<ExternalMatch> fetchLiveMatches(List<String> competitionCodes);

	List<ExternalStanding> fetchStandings(String competitionCode);
}
