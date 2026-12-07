package com.rigozdev.pichanguinha_fc.repository;

import com.rigozdev.pichanguinha_fc.entity.Team;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TeamRepository extends JpaRepository<Team, Long> {
	Optional<Team> findByProviderAndExternalId(String provider, String externalId);

	@Query("""
			SELECT t FROM Team t
			WHERE t.provider = :provider
			  AND (
			    :query IS NULL OR :query = ''
			    OR LOWER(t.name) LIKE LOWER(CONCAT('%', :query, '%'))
			    OR LOWER(t.shortName) LIKE LOWER(CONCAT('%', :query, '%'))
			    OR (t.tla IS NOT NULL AND LOWER(t.tla) LIKE LOWER(CONCAT('%', :query, '%')))
			  )
			ORDER BY t.name ASC
			""")
	List<Team> searchByProvider(@Param("provider") String provider, @Param("query") String query, Pageable pageable);
}
