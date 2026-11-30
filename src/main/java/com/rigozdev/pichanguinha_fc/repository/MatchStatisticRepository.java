package com.rigozdev.pichanguinha_fc.repository;

import com.rigozdev.pichanguinha_fc.entity.MatchStatistic;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MatchStatisticRepository extends JpaRepository<MatchStatistic, Long> {
	Optional<MatchStatistic> findByMatchIdAndTeamId(Long matchId, Long teamId);

	@EntityGraph(attributePaths = {"team"})
	List<MatchStatistic> findByMatchId(Long matchId);

	@EntityGraph(attributePaths = {"team", "match"})
	List<MatchStatistic> findByMatchIdIn(Collection<Long> matchIds);
}
