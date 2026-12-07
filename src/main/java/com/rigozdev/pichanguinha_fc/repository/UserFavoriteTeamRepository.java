package com.rigozdev.pichanguinha_fc.repository;

import com.rigozdev.pichanguinha_fc.entity.UserFavoriteTeam;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserFavoriteTeamRepository extends JpaRepository<UserFavoriteTeam, Long> {

	@EntityGraph(attributePaths = {"team"})
	List<UserFavoriteTeam> findByUserIdOrderByCreatedAtDesc(UUID userId);

	boolean existsByUserIdAndTeamId(UUID userId, Long teamId);

	void deleteByUserIdAndTeamId(UUID userId, Long teamId);
}
