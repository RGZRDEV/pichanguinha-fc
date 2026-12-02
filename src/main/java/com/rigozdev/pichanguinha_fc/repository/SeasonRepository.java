package com.rigozdev.pichanguinha_fc.repository;

import com.rigozdev.pichanguinha_fc.entity.Season;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SeasonRepository extends JpaRepository<Season, Long> {
	Optional<Season> findByProviderAndExternalId(String provider, String externalId);
	Optional<Season> findFirstByCompetitionIdAndCurrentTrueOrderByStartDateDesc(Long competitionId);
	Optional<Season> findFirstByCompetitionIdAndProviderAndCurrentTrueOrderByStartDateDesc(Long competitionId, String provider);

	@EntityGraph(attributePaths = {"competition"})
	List<Season> findByCompetitionIdInAndCurrentTrueOrderByStartDateDesc(Collection<Long> competitionIds);

	@EntityGraph(attributePaths = {"competition"})
	List<Season> findByCompetitionIdInAndProviderAndCurrentTrueOrderByStartDateDesc(
			Collection<Long> competitionIds,
			String provider
	);
}
