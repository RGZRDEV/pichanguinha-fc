package com.rigozdev.pichanguinha_fc.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.rigozdev.pichanguinha_fc.entity.StandingZone;
import org.junit.jupiter.api.Test;

class StandingZoneResolverTest {

	@Test
	void normalizesValidFormStringsAndRejectsRecordsOrGroupNames() {
		assertThat(StandingZoneResolver.normalizeForm("DLWWW")).isEqualTo("D,L,W,W,W");
		assertThat(StandingZoneResolver.normalizeForm("w, d, l, w, w")).isEqualTo("W,D,L,W,W");
		assertThat(StandingZoneResolver.normalizeForm("WWLDWWL")).isEqualTo("L,D,W,W,L");

		assertThat(StandingZoneResolver.normalizeForm("East")).isNull();
		assertThat(StandingZoneResolver.normalizeForm("Group A")).isNull();
		assertThat(StandingZoneResolver.normalizeForm("9-2-1")).isNull();
		assertThat(StandingZoneResolver.normalizeForm("2026")).isNull();
		assertThat(StandingZoneResolver.normalizeForm("   ")).isNull();
		assertThat(StandingZoneResolver.normalizeForm(null)).isNull();
	}

	@Test
	void formatsMultiGroupNamesInSpanish() {
		assertThat(StandingZoneResolver.formatGroupName("MLS", "Eastern Conference", "East"))
				.isEqualTo("Conferencia Este");
		assertThat(StandingZoneResolver.formatGroupName("MLS", "Western Conference", "West"))
				.isEqualTo("Conferencia Oeste");
		assertThat(StandingZoneResolver.formatGroupName("ARG", "Group A", "Group A"))
				.isEqualTo("Zona A");
		assertThat(StandingZoneResolver.formatGroupName("CLI", "Group B", "Group B"))
				.isEqualTo("Grupo B");
	}

	@Test
	void prioritizesOfficialProviderNotesOverFallbackRules() {
		var ucl = StandingZoneResolver.resolve("PL", 1, 20, "Champions League");
		assertThat(ucl.zoneCode()).isEqualTo(StandingZone.PRIMARY_QUALIFICATION);
		assertThat(ucl.zoneLabel()).isEqualTo("Champions League");

		var mlsWildCard = StandingZoneResolver.resolve("MLS", 8, 15, "Qualifies for MLS Cup Playoffs - Wild Card Matches");
		assertThat(mlsWildCard.zoneCode()).isEqualTo(StandingZone.TERTIARY_QUALIFICATION);
		assertThat(mlsWildCard.zoneLabel()).isEqualTo("Wild Card MLS Cup");

		var clSeeded = StandingZoneResolver.resolve("CL", 10, 36, "Knockout phase playoffs - seeded");
		assertThat(clSeeded.zoneCode()).isEqualTo(StandingZone.SECONDARY_QUALIFICATION);
		assertThat(clSeeded.zoneLabel()).isEqualTo("Playoffs (Cabeza de serie)");

		var relegated = StandingZoneResolver.resolve("ITA", 19, 20, "Relegated");
		assertThat(relegated.zoneCode()).isEqualTo(StandingZone.RELEGATION);
		assertThat(relegated.zoneLabel()).isEqualTo("Descenso");
	}

	@Test
	void appliesFallbackRulesForChileAndArgentinaWhenProviderNoteMissing() {
		assertThat(StandingZoneResolver.resolve("CHI", 1, 16, null))
				.isEqualTo(new StandingZoneResolver.ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Copa Libertadores"));
		assertThat(StandingZoneResolver.resolve("CHI", 3, 16, null))
				.isEqualTo(new StandingZoneResolver.ResolvedZone(StandingZone.SECONDARY_QUALIFICATION, "Copa Libertadores (Fase previa)"));
		assertThat(StandingZoneResolver.resolve("CHI", 6, 16, null))
				.isEqualTo(new StandingZoneResolver.ResolvedZone(StandingZone.TERTIARY_QUALIFICATION, "Copa Sudamericana"));
		assertThat(StandingZoneResolver.resolve("CHI", 10, 16, null))
				.isEqualTo(StandingZoneResolver.ResolvedZone.NONE);
		assertThat(StandingZoneResolver.resolve("CHI", 15, 16, null))
				.isEqualTo(new StandingZoneResolver.ResolvedZone(StandingZone.RELEGATION, "Descenso"));

		assertThat(StandingZoneResolver.resolve("ARG", 8, 15, null))
				.isEqualTo(new StandingZoneResolver.ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Playoffs (Octavos de final)"));
		assertThat(StandingZoneResolver.resolve("ARG", 9, 15, null))
				.isEqualTo(StandingZoneResolver.ResolvedZone.NONE);
	}
}
