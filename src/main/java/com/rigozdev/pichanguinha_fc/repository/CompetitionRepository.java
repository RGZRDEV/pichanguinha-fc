package com.rigozdev.pichanguinha_fc.repository;

import com.rigozdev.pichanguinha_fc.entity.Competition;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CompetitionRepository extends JpaRepository<Competition, Long> {
	Optional<Competition> findByCodeIgnoreCase(String code);
	Optional<Competition> findByProviderAndExternalId(String provider, String externalId);
	List<Competition> findAllByOrderByNameAsc();
	List<Competition> findByProviderOrderByNameAsc(String provider);
	boolean existsByProvider(String provider);
}
