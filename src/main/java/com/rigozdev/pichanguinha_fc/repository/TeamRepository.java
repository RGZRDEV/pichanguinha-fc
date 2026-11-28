package com.rigozdev.pichanguinha_fc.repository;

import com.rigozdev.pichanguinha_fc.entity.Team;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeamRepository extends JpaRepository<Team, Long> {
	Optional<Team> findByProviderAndExternalId(String provider, String externalId);
}
