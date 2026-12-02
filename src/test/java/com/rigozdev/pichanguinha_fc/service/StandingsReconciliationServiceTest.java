package com.rigozdev.pichanguinha_fc.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.rigozdev.pichanguinha_fc.dto.StandingResponse;
import com.rigozdev.pichanguinha_fc.dto.TeamResponse;
import com.rigozdev.pichanguinha_fc.entity.StandingZone;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class StandingsReconciliationServiceTest {

	private static final Instant T0 = Instant.parse("2026-12-02T21:15:00Z");

	private static StandingResponse row(
			int position,
			String groupName,
			int groupOrder,
			long teamId,
			String shortName,
			int pj,
			int w,
			int d,
			int l,
			int pts,
			int gf,
			int ga,
			String form,
			StandingZone zone,
			String zoneLabel
	) {
		return new StandingResponse(
				position,
				groupName,
				groupOrder,
				new TeamResponse(teamId, shortName + " FC", shortName, shortName.substring(0, Math.min(3, shortName.length())).toUpperCase(), null),
				pj, w, d, l, pts, gf, ga, gf - ga,
				form, zone, zoneLabel,
				Instant.parse("2026-12-02T00:00:00Z")
		);
	}

	@Test
	void reconcilesLaggingProviderStandingsAndReranksWithSlotZones() {
		StandingsReconciliationService service = new StandingsReconciliationService(Clock.fixed(T0, ZoneOffset.UTC));

		// Raw API-Football table still shows PJ=12 after Man City 2-0 Leeds & Liverpool 2-1 Sunderland finished
		List<StandingResponse> rawTable = List.of(
				row(1, null, 0, 10L, "Arsenal", 12, 9, 2, 1, 29, 24, 9, "W,W,W,D,D", StandingZone.PRIMARY_QUALIFICATION, "Champions League"),
				row(2, null, 0, 20L, "Man City", 12, 7, 2, 3, 23, 22, 14, "L,L,L,D,D", StandingZone.PRIMARY_QUALIFICATION, "Champions League"),
				row(3, null, 0, 30L, "Brighton", 12, 7, 1, 4, 22, 20, 15, "L,W,W,L,L", StandingZone.PRIMARY_QUALIFICATION, "Champions League"),
				row(4, null, 0, 40L, "Liverpool", 12, 6, 4, 2, 22, 19, 13, "W,L,W,W,D", StandingZone.PRIMARY_QUALIFICATION, "Champions League"),
				row(5, null, 0, 50L, "Leeds", 12, 4, 3, 5, 15, 13, 17, "W,D,L,W,L", StandingZone.SECONDARY_QUALIFICATION, "Europa League"),
				row(6, null, 0, 60L, "Sunderland", 12, 3, 3, 6, 12, 10, 18, "L,D,L,W,L", null, null)
		);

		service.recordFinishedMatch(1L, "PL", 101L, 20L, 50L, 2, 0, 12, 12, T0);
		service.recordFinishedMatch(1L, "PL", 102L, 40L, 60L, 2, 1, 12, 12, T0);

		List<StandingResponse> reconciled = service.reconcile(1L, "PL", rawTable);

		assertThat(reconciled).hasSize(6);

		// Man City climbs to 26 pts (remains 2nd behind Arsenal 29)
		StandingResponse manCity = reconciled.get(1);
		assertThat(manCity.team().shortName()).isEqualTo("Man City");
		assertThat(manCity.position()).isEqualTo(2);
		assertThat(manCity.playedGames()).isEqualTo(13);
		assertThat(manCity.won()).isEqualTo(8);
		assertThat(manCity.points()).isEqualTo(26);
		assertThat(manCity.goalsFor()).isEqualTo(24);
		assertThat(manCity.goalsAgainst()).isEqualTo(14);
		assertThat(manCity.goalDifference()).isEqualTo(10);
		assertThat(manCity.form()).isEqualTo("L,L,D,D,W");
		assertThat(manCity.zoneCode()).isEqualTo(StandingZone.PRIMARY_QUALIFICATION);

		// Liverpool climbs from 4th (22 pts) to 3rd (25 pts) ahead of Brighton (22 pts)
		StandingResponse liverpool = reconciled.get(2);
		assertThat(liverpool.team().shortName()).isEqualTo("Liverpool");
		assertThat(liverpool.position()).isEqualTo(3);
		assertThat(liverpool.playedGames()).isEqualTo(13);
		assertThat(liverpool.points()).isEqualTo(25);
		assertThat(liverpool.form()).isEqualTo("L,W,W,D,W");
		assertThat(liverpool.zoneCode()).isEqualTo(StandingZone.PRIMARY_QUALIFICATION);

		// Brighton drops to 4th and retains slot 4 zone
		StandingResponse brighton = reconciled.get(3);
		assertThat(brighton.team().shortName()).isEqualTo("Brighton");
		assertThat(brighton.position()).isEqualTo(4);
		assertThat(brighton.playedGames()).isEqualTo(12);
		assertThat(brighton.zoneCode()).isEqualTo(StandingZone.PRIMARY_QUALIFICATION);

		// Leeds updated with loss (+1 PJ, +2 GA, form ends in L)
		StandingResponse leeds = reconciled.get(4);
		assertThat(leeds.team().shortName()).isEqualTo("Leeds");
		assertThat(leeds.playedGames()).isEqualTo(13);
		assertThat(leeds.lost()).isEqualTo(6);
		assertThat(leeds.goalsAgainst()).isEqualTo(19);
		assertThat(leeds.form()).isEqualTo("D,L,W,L,L");
	}

	@Test
	void stopsReconcilingAutomaticallyWithoutDoubleCountingWhenProviderCatchesUp() {
		StandingsReconciliationService service = new StandingsReconciliationService(Clock.fixed(T0, ZoneOffset.UTC));

		service.recordFinishedMatch(1L, "PL", 101L, 20L, 50L, 2, 0, 12, 12, T0);
		assertThat(service.hasPendingForSeason(1L)).isTrue();

		// Provider finally updates standings to PJ=13
		List<StandingResponse> updatedOfficial = List.of(
				row(1, null, 0, 20L, "Man City", 13, 8, 2, 3, 26, 24, 14, "L,L,D,D,W", StandingZone.PRIMARY_QUALIFICATION, "Champions League"),
				row(2, null, 0, 50L, "Leeds", 13, 4, 3, 6, 15, 13, 19, "D,L,W,L,L", null, null)
		);

		List<StandingResponse> result = service.reconcile(1L, "PL", updatedOfficial);

		assertThat(result).isSameAs(updatedOfficial);
		assertThat(result.getFirst().playedGames()).isEqualTo(13);
		assertThat(result.getFirst().points()).isEqualTo(26);
		assertThat(service.hasPendingForSeason(1L)).isFalse();
	}

	@Test
	void isolatesMultiGroupStandingsAndSupportsDrawAndScoreCorrection() {
		StandingsReconciliationService service = new StandingsReconciliationService(Clock.fixed(T0, ZoneOffset.UTC));

		List<StandingResponse> rawTable = List.of(
				row(1, "Conferencia Este", 0, 1L, "Miami", 10, 6, 2, 2, 20, 18, 10, "W,W,D,L,W", StandingZone.PRIMARY_QUALIFICATION, "Playoffs"),
				row(2, "Conferencia Este", 0, 2L, "NYCFC", 10, 6, 1, 3, 19, 15, 11, "W,L,W,W,D", StandingZone.PRIMARY_QUALIFICATION, "Playoffs"),
				row(1, "Conferencia Oeste", 1, 3L, "LAFC", 10, 5, 3, 2, 18, 17, 12, "D,W,W,D,L", StandingZone.PRIMARY_QUALIFICATION, "Playoffs"),
				row(2, "Conferencia Oeste", 1, 4L, "Galaxy", 10, 5, 2, 3, 17, 14, 13, "W,L,D,W,W", StandingZone.PRIMARY_QUALIFICATION, "Playoffs")
		);

		// Initially recorded as 1-1 draw between Galaxy (home) and LAFC (away)
		service.recordFinishedMatch(2L, "MLS", 201L, 4L, 3L, 1, 1, 10, 10, T0);
		List<StandingResponse> afterDraw = service.reconcile(2L, "MLS", rawTable);
		assertThat(afterDraw.get(0).groupName()).isEqualTo("Conferencia Este");
		assertThat(afterDraw.get(0).team().shortName()).isEqualTo("Miami");
		assertThat(afterDraw.get(2).groupName()).isEqualTo("Conferencia Oeste");
		assertThat(afterDraw.get(2).team().shortName()).isEqualTo("LAFC");
		assertThat(afterDraw.get(2).points()).isEqualTo(19);
		assertThat(afterDraw.get(3).team().shortName()).isEqualTo("Galaxy");
		assertThat(afterDraw.get(3).points()).isEqualTo(18);

		// VAR / official correction to 2-1 for Galaxy: baseline stays 10, Galaxy overtakes LAFC in West only
		assertThat(service.updatePendingScoreIfPresent(2L, 201L, 2, 1, T0.plusSeconds(30))).isTrue();
		List<StandingResponse> afterCorrection = service.reconcile(2L, "MLS", rawTable);
		assertThat(afterCorrection.get(0).team().shortName()).isEqualTo("Miami");
		assertThat(afterCorrection.get(2).team().shortName()).isEqualTo("Galaxy");
		assertThat(afterCorrection.get(2).position()).isEqualTo(1);
		assertThat(afterCorrection.get(2).points()).isEqualTo(20);
		assertThat(afterCorrection.get(3).team().shortName()).isEqualTo("LAFC");
		assertThat(afterCorrection.get(3).position()).isEqualTo(2);
		assertThat(afterCorrection.get(3).points()).isEqualTo(18);
	}

	@Test
	void expiresStalePendingEntriesAfterTtlAndThrottlesRefreshCodes() {
		AtomicReference<Instant> clockRef = new AtomicReference<>(T0);
		Clock mutableClock = new Clock() {
			@Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
			@Override public Clock withZone(java.time.ZoneId zone) { return this; }
			@Override public Instant instant() { return clockRef.get(); }
		};
		StandingsReconciliationService service = new StandingsReconciliationService(mutableClock);

		service.recordFinishedMatch(3L, "PL", 301L, 20L, 50L, 2, 0, 12, 12, T0);
		assertThat(service.competitionCodesDueForRefresh(T0, Duration.ofMinutes(5))).containsExactly("PL");

		service.markCompetitionRefreshed("PL", T0);
		assertThat(service.competitionCodesDueForRefresh(T0.plus(Duration.ofMinutes(2)), Duration.ofMinutes(5))).isEmpty();
		assertThat(service.competitionCodesDueForRefresh(T0.plus(Duration.ofMinutes(5)), Duration.ofMinutes(5))).containsExactly("PL");

		// Advance past 6h TTL
		clockRef.set(T0.plus(Duration.ofHours(7)));
		List<StandingResponse> rawTable = List.of(
				row(1, null, 0, 20L, "Man City", 12, 7, 2, 3, 23, 22, 14, "L,L,L,D,D", StandingZone.PRIMARY_QUALIFICATION, "Champions League")
		);
		List<StandingResponse> afterTtl = service.reconcile(3L, "PL", rawTable);
		assertThat(afterTtl).isSameAs(rawTable);
		assertThat(service.hasPendingForSeason(3L)).isFalse();
	}
}
