package com.rigozdev.pichanguinha_fc.repository;

import com.rigozdev.pichanguinha_fc.entity.Match;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MatchRepository extends JpaRepository<Match, Long> {

	Optional<Match> findByProviderAndExternalId(String provider, String externalId);

	@EntityGraph(attributePaths = {"competition", "season", "homeTeam", "awayTeam"})
	List<Match> findByCompetitionCodeIgnoreCaseOrderByUtcDateAsc(String competitionCode);

	@EntityGraph(attributePaths = {"competition", "season", "homeTeam", "awayTeam"})
	List<Match> findByProviderAndCompetitionCodeIgnoreCaseOrderByUtcDateAsc(String provider, String competitionCode);

	@EntityGraph(attributePaths = {"competition", "season", "homeTeam", "awayTeam"})
	List<Match> findByCompetitionCodeIgnoreCaseAndStatusOrderByUtcDateAsc(String competitionCode, MatchStatus status);

	@EntityGraph(attributePaths = {"competition", "season", "homeTeam", "awayTeam"})
	List<Match> findByProviderAndCompetitionCodeIgnoreCaseAndStatusOrderByUtcDateAsc(
			String provider,
			String competitionCode,
			MatchStatus status
	);

	@EntityGraph(attributePaths = {"competition", "season", "homeTeam", "awayTeam"})
	List<Match> findByCompetitionCodeIgnoreCaseAndMatchdayOrderByUtcDateAsc(String competitionCode, Integer matchday);

	@EntityGraph(attributePaths = {"competition", "season", "homeTeam", "awayTeam"})
	List<Match> findByProviderAndCompetitionCodeIgnoreCaseAndMatchdayOrderByUtcDateAsc(
			String provider,
			String competitionCode,
			Integer matchday
	);

	@EntityGraph(attributePaths = {"competition", "season", "homeTeam", "awayTeam"})
	List<Match> findByCompetitionCodeIgnoreCaseAndStatusAndMatchdayOrderByUtcDateAsc(
			String competitionCode,
			MatchStatus status,
			Integer matchday
	);

	@EntityGraph(attributePaths = {"competition", "season", "homeTeam", "awayTeam"})
	List<Match> findByProviderAndCompetitionCodeIgnoreCaseAndStatusAndMatchdayOrderByUtcDateAsc(
			String provider,
			String competitionCode,
			MatchStatus status,
			Integer matchday
	);

	@EntityGraph(attributePaths = {"competition", "season", "homeTeam", "awayTeam"})
	List<Match> findByStatusInOrderByUtcDateAsc(Collection<MatchStatus> statuses);

	@EntityGraph(attributePaths = {"competition", "season", "homeTeam", "awayTeam"})
	List<Match> findByProviderAndStatusInOrderByUtcDateAsc(String provider, Collection<MatchStatus> statuses);

	@EntityGraph(attributePaths = {"competition", "season", "homeTeam", "awayTeam"})
	Optional<Match> findWithDetailsById(Long id);

	long countByStatusIn(Collection<MatchStatus> statuses);

	long countByProviderAndStatusIn(String provider, Collection<MatchStatus> statuses);

	boolean existsByProviderAndStatusInAndUtcDateBetween(
			String provider,
			Collection<MatchStatus> statuses,
			Instant start,
			Instant end
	);

	@EntityGraph(attributePaths = {"competition", "season", "homeTeam", "awayTeam"})
	@Query("""
			SELECT m FROM Match m
			WHERE m.provider = :provider
			  AND (m.homeTeam.id IN :teamIds OR m.awayTeam.id IN :teamIds)
			ORDER BY m.utcDate ASC
			""")
	List<Match> findByProviderAndTeamIdsOrderByUtcDateAsc(
			@Param("provider") String provider,
			@Param("teamIds") Collection<Long> teamIds
	);
}
