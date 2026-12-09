package com.rigozdev.pichanguinha_fc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rigozdev.pichanguinha_fc.dto.AdminMatchMediaRequest;
import com.rigozdev.pichanguinha_fc.dto.MatchBroadcastResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchHighlightsResponse;
import com.rigozdev.pichanguinha_fc.entity.Competition;
import com.rigozdev.pichanguinha_fc.entity.Match;
import com.rigozdev.pichanguinha_fc.entity.MatchBroadcastOverride;
import com.rigozdev.pichanguinha_fc.entity.MatchMediaCache;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.entity.Season;
import com.rigozdev.pichanguinha_fc.entity.Team;
import com.rigozdev.pichanguinha_fc.repository.MatchBroadcastOverrideRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchMediaCacheRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

class BroadcastAndYouTubeServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-09T02:00:00Z");

	private MatchRepository matchRepository;
	private MatchMediaCacheRepository mediaCacheRepository;
	private MatchBroadcastOverrideRepository overrideRepository;
	private BroadcastCatalogService broadcastCatalogService;
	private YouTubeHighlightsService highlightsService;

	@BeforeEach
	void setUp() {
		matchRepository = mock(MatchRepository.class);
		mediaCacheRepository = mock(MatchMediaCacheRepository.class);
		overrideRepository = mock(MatchBroadcastOverrideRepository.class);
		Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
		broadcastCatalogService = new BroadcastCatalogService(overrideRepository, matchRepository, clock);
		highlightsService = new YouTubeHighlightsService(
				matchRepository,
				mediaCacheRepository,
				RestClient.builder().baseUrl("https://www.googleapis.com/youtube/v3").build(),
				"",
				true,
				clock
		);
	}

	private Match buildMatch(Long id, String compCode, MatchStatus status) {
		Competition comp = new Competition("api-football", "265", compCode, "Torneo " + compCode, "Chile", null, NOW);
		Season season = new Season(comp, "api-football", compCode + "-2026", LocalDate.of(2026, 2, 1), LocalDate.of(2026, 12, 20), 29, true, NOW);
		Team home = new Team("api-football", "2315", "Colo Colo", "Colo Colo", "COL", null, NOW);
		Team away = new Team("api-football", "2320", "U. de Chile", "U. de Chile", "UCH", null, NOW);
		Match match = new Match(
				"api-football", "ext-" + id, comp, season, home, away,
				15, status, status == MatchStatus.FINISHED ? 90 : null,
				status == MatchStatus.FINISHED ? 2 : null,
				status == MatchStatus.FINISHED ? 1 : null,
				0, 0,
				NOW.minusSeconds(7200), NOW
		);
		ReflectionTestUtils.setField(match, "id", id);
		return match;
	}

	@Test
	void resolvesChilePriorityAndLatamFallbackAndManualOverride() {
		Match chiMatch = buildMatch(101L, "CHI", MatchStatus.SCHEDULED);
		when(overrideRepository.findById(101L)).thenReturn(Optional.empty());
		MatchBroadcastResponse chi = broadcastCatalogService.resolveForMatch(chiMatch);
		assertThat(chi.region()).isEqualTo("CL");
		assertThat(chi.regionLabel()).isEqualTo("Chile");
		assertThat(chi.isOverride()).isFalse();
		assertThat(chi.channels()).extracting("name").contains("TNT Sports Premium", "Max / Estadio TNT");

		Match mlsMatch = buildMatch(102L, "MLS", MatchStatus.SCHEDULED);
		when(overrideRepository.findById(102L)).thenReturn(Optional.empty());
		MatchBroadcastResponse mls = broadcastCatalogService.resolveForMatch(mlsMatch);
		assertThat(mls.region()).isEqualTo("LATAM");
		assertThat(mls.channels()).extracting("name").contains("Apple TV (MLS Season Pass)");

		when(overrideRepository.findById(101L)).thenReturn(Optional.of(new MatchBroadcastOverride(
				101L,
				"CL",
				"[{\"name\":\"Chilevisión\",\"type\":\"FREE_TV\",\"detail\":\"TV abierta especial\"}]",
				"Superclásico en señal abierta",
				NOW
		)));
		MatchBroadcastResponse overridden = broadcastCatalogService.resolveForMatch(chiMatch);
		assertThat(overridden.isOverride()).isTrue();
		assertThat(overridden.channels()).hasSize(1);
		assertThat(overridden.channels().getFirst().name()).isEqualTo("Chilevisión");
	}

	@Test
	void highlightsGuardNonFinishedMatchesAndReturnCachedOrSearchFallbackOnFinished() {
		Match upcoming = buildMatch(201L, "CHI", MatchStatus.SCHEDULED);
		when(matchRepository.findWithDetailsById(201L)).thenReturn(Optional.of(upcoming));

		MatchHighlightsResponse notFinished = highlightsService.getHighlights(201L);
		assertThat(notFinished.available()).isFalse();
		assertThat(notFinished.status()).isEqualTo("NOT_FINISHED");
		verify(mediaCacheRepository, never()).findById(any());

		Match finished = buildMatch(202L, "CHI", MatchStatus.FINISHED);
		when(matchRepository.findWithDetailsById(202L)).thenReturn(Optional.of(finished));
		when(mediaCacheRepository.findById(202L)).thenReturn(Optional.empty());

		MatchHighlightsResponse fallback = highlightsService.getHighlights(202L);
		assertThat(fallback.available()).isTrue();
		assertThat(fallback.status()).isEqualTo("FALLBACK_SEARCH");
		assertThat(fallback.source()).isEqualTo("SEARCH_FALLBACK");
		assertThat(fallback.searchFallbackUrl()).contains("youtube.com/results?search_query=");
		assertThat(fallback.searchFallbackUrl()).contains("Colo");

		when(mediaCacheRepository.findById(202L)).thenReturn(Optional.of(new MatchMediaCache(
				202L,
				"dQw4w9WgXcQ",
				"Colo-Colo 2-1 U. de Chile | Resumen",
				"TNT Sports Chile",
				"https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
				true,
				"ADMIN_CURATED",
				NOW
		)));
		MatchHighlightsResponse cached = highlightsService.getHighlights(202L);
		assertThat(cached.status()).isEqualTo("RESOLVED");
		assertThat(cached.youtubeVideoId()).isEqualTo("dQw4w9WgXcQ");
		assertThat(cached.embedUrl()).isEqualTo("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?rel=0");
	}

	@Test
	void extractsYouTubeVideoIdFromCommonUrlShapesAndCuratesHighlight() {
		assertThat(YouTubeHighlightsService.extractVideoId("dQw4w9WgXcQ")).isEqualTo("dQw4w9WgXcQ");
		assertThat(YouTubeHighlightsService.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=12s")).isEqualTo("dQw4w9WgXcQ");
		assertThat(YouTubeHighlightsService.extractVideoId("https://youtu.be/dQw4w9WgXcQ")).isEqualTo("dQw4w9WgXcQ");
		assertThat(YouTubeHighlightsService.extractVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ")).isEqualTo("dQw4w9WgXcQ");
		assertThatThrownBy(() -> YouTubeHighlightsService.extractVideoId("not-a-valid-url"))
				.isInstanceOf(IllegalArgumentException.class);

		Match finished = buildMatch(203L, "PL", MatchStatus.FINISHED);
		when(matchRepository.findWithDetailsById(203L)).thenReturn(Optional.of(finished));
		when(mediaCacheRepository.findById(203L)).thenReturn(Optional.empty());
		when(mediaCacheRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

		MatchHighlightsResponse curated = highlightsService.curateHighlight(
				203L,
				new AdminMatchMediaRequest("https://youtu.be/abc123DEF45", null, "Premier League", true)
		);
		assertThat(curated.youtubeVideoId()).isEqualTo("abc123DEF45");
		assertThat(curated.source()).isEqualTo("ADMIN_CURATED");
	}

	@Test
	void findsCachedActiveHighlightWithoutCallingYouTubeAndSkipsNegativeOrNonFinished() {
		Match upcoming = buildMatch(301L, "PL", MatchStatus.SCHEDULED);
		assertThat(highlightsService.findCachedActiveHighlight(upcoming)).isEmpty();

		Match finishedMiss = buildMatch(302L, "PL", MatchStatus.FINISHED);
		when(mediaCacheRepository.findById(302L)).thenReturn(Optional.of(new MatchMediaCache(
				302L, null, null, null, null, false, "SEARCH_FALLBACK", NOW
		)));
		assertThat(highlightsService.findCachedActiveHighlight(finishedMiss)).isEmpty();

		Match finishedHit = buildMatch(303L, "PL", MatchStatus.FINISHED);
		when(mediaCacheRepository.findById(303L)).thenReturn(Optional.of(new MatchMediaCache(
				303L,
				"xyz987ABC12",
				"Arsenal 2-1 Chelsea | Highlights",
				"ESPN",
				"https://i.ytimg.com/vi/xyz987ABC12/hqdefault.jpg",
				true,
				"YOUTUBE_API",
				NOW
		)));
		Optional<MatchHighlightsResponse> found = highlightsService.findCachedActiveHighlight(finishedHit);
		assertThat(found).isPresent();
		assertThat(found.get().youtubeVideoId()).isEqualTo("xyz987ABC12");
		assertThat(found.get().embedUrl()).contains("xyz987ABC12");
	}
}
