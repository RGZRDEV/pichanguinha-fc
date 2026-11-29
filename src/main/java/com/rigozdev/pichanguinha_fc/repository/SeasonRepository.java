package com.rigozdev.pichanguinha_fc.repository;

import com.rigozdev.pichanguinha_fc.entity.Season;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SeasonRepository extends JpaRepository<Season, Long> {
	Optional<Season> findByProviderAndExternalId(String provider, String externalId);
	Optional<Season> findFirstByCompetitionIdAndCurrentTrueOrderByStartDateDesc(Long competitionId);
}
