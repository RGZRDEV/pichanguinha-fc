package com.rigozdev.pichanguinha_fc.repository;

import com.rigozdev.pichanguinha_fc.entity.Standing;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StandingRepository extends JpaRepository<Standing, Long> {

	Optional<Standing> findBySeasonIdAndTeamId(Long seasonId, Long teamId);

	@EntityGraph(attributePaths = {"team", "season", "season.competition"})
	List<Standing> findBySeasonIdOrderByGroupOrderAscPositionAsc(Long seasonId);
}
