package com.rigozdev.pichanguinha_fc.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.rigozdev.pichanguinha_fc.config.AppProperties;
import com.rigozdev.pichanguinha_fc.dto.AdminMatchMediaRequest;
import com.rigozdev.pichanguinha_fc.dto.MatchHighlightsResponse;
import com.rigozdev.pichanguinha_fc.entity.Match;
import com.rigozdev.pichanguinha_fc.entity.MatchMediaCache;
import com.rigozdev.pichanguinha_fc.entity.MatchStatus;
import com.rigozdev.pichanguinha_fc.exception.ResourceNotFoundException;
import com.rigozdev.pichanguinha_fc.repository.MatchMediaCacheRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
public class YouTubeHighlightsService {

	private static final Logger log = LoggerFactory.getLogger(YouTubeHighlightsService.class);
	private static final Pattern RAW_VIDEO_ID = Pattern.compile("^[A-Za-z0-9_-]{11}$");
	private static final Pattern URL_VIDEO_ID = Pattern.compile(
			"(?:youtu\\.be/|[?&]v=|/embed/|/shorts/|/live/)([A-Za-z0-9_-]{11})"
	);
	private static final Duration NEGATIVE_CACHE_RETRY = Duration.ofHours(6);

	private static final List<String> OFFICIAL_CHANNEL_KEYWORDS = List.of(
			"tnt sports", "espn", "dsports", "premier league", "laliga",
			"libertadores", "conmebol", "serie a", "bundesliga", "mls",
			"chilevision", "mega", "liga profesional", "afa"
	);

	private static final List<String> POSITIVE_TITLE_KEYWORDS = List.of(
			"resumen", "highlights", "goles", "compacto", "goals"
	);

	private static final List<String> NOISE_TITLE_KEYWORDS = List.of(
			"fc 25", "fc 24", "fifa", "efootball", "pes", "en vivo",
			"live stream", "reaccion", "reacción", "reaction", "gameplay"
	);

	private final MatchRepository matchRepository;
	private final MatchMediaCacheRepository mediaCacheRepository;
	private final RestClient restClient;
	private final String apiKey;
	private final boolean enabled;
	private final Clock clock;

	@Autowired
	public YouTubeHighlightsService(
			MatchRepository matchRepository,
			MatchMediaCacheRepository mediaCacheRepository,
			AppProperties appProperties
	) {
		this.matchRepository = matchRepository;
		this.mediaCacheRepository = mediaCacheRepository;
		var yt = appProperties.media() != null ? appProperties.media().youtube() : null;
		this.apiKey = yt != null && yt.apiKey() != null ? yt.apiKey().trim() : "";
		this.enabled = yt == null || yt.enabled();
		String baseUrl = yt != null && yt.baseUrl() != null && !yt.baseUrl().isBlank()
				? yt.baseUrl().trim()
				: "https://www.googleapis.com/youtube/v3";

		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(3));
		factory.setReadTimeout(Duration.ofSeconds(4));
		this.restClient = RestClient.builder()
				.requestFactory(factory)
				.baseUrl(baseUrl)
				.defaultHeader("Accept", "application/json")
				.build();
		this.clock = Clock.systemUTC();
	}

	YouTubeHighlightsService(
			MatchRepository matchRepository,
			MatchMediaCacheRepository mediaCacheRepository,
			RestClient restClient,
			String apiKey,
			boolean enabled,
			Clock clock
	) {
		this.matchRepository = matchRepository;
		this.mediaCacheRepository = mediaCacheRepository;
		this.restClient = restClient;
		this.apiKey = apiKey != null ? apiKey.trim() : "";
		this.enabled = enabled;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Optional<MatchHighlightsResponse> findCachedActiveHighlight(Match match) {
		if (match == null || match.getStatus() != MatchStatus.FINISHED || match.getId() == null) {
			return Optional.empty();
		}
		Optional<MatchMediaCache> cachedOpt = mediaCacheRepository.findById(match.getId());
		if (cachedOpt.isEmpty()) {
			return Optional.empty();
		}
		MatchMediaCache cached = cachedOpt.get();
		if (cached.getYoutubeVideoId() == null || cached.getYoutubeVideoId().isBlank()) {
			return Optional.empty();
		}
		return Optional.of(toResponse(match.getId(), cached, buildSearchFallbackUrl(match)));
	}

	@Transactional
	public MatchHighlightsResponse getHighlights(Long matchId) {
		Match match = matchRepository.findWithDetailsById(matchId)
				.orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));

		String fallbackUrl = buildSearchFallbackUrl(match);
		if (match.getStatus() != MatchStatus.FINISHED) {
			return new MatchHighlightsResponse(
					matchId,
					false,
					"NOT_FINISHED",
					null,
					null,
					null,
					null,
					null,
					null,
					false,
					"NONE",
					fallbackUrl,
					null
			);
		}

		Instant now = clock.instant();
		Optional<MatchMediaCache> cachedOpt = mediaCacheRepository.findById(matchId);
		if (cachedOpt.isPresent()) {
			MatchMediaCache cached = cachedOpt.get();
			boolean hasVideo = cached.getYoutubeVideoId() != null && !cached.getYoutubeVideoId().isBlank();
			boolean isFreshNegativeCache = !hasVideo
					&& Duration.between(cached.getResolvedAt(), now).compareTo(NEGATIVE_CACHE_RETRY) < 0;
			if ("ADMIN_CURATED".equals(cached.getSource()) || hasVideo || isFreshNegativeCache) {
				return toResponse(matchId, cached, fallbackUrl);
			}
		}

		if (enabled && !apiKey.isBlank()) {
			Optional<YouTubeCandidate> found = searchYouTube(match);
			if (found.isPresent()) {
				YouTubeCandidate best = found.get();
				MatchMediaCache saved = saveCache(
						matchId,
						best.videoId(),
						truncate(best.title(), 200),
						truncate(best.channelTitle(), 120),
						truncate(best.thumbnailUrl(), 500),
						true,
						"YOUTUBE_API",
						now
				);
				return toResponse(matchId, saved, fallbackUrl);
			}
			MatchMediaCache miss = saveCache(matchId, null, null, null, null, false, "SEARCH_FALLBACK", now);
			return toResponse(matchId, miss, fallbackUrl);
		}

		return new MatchHighlightsResponse(
				matchId,
				true,
				"FALLBACK_SEARCH",
				null,
				null,
				null,
				null,
				null,
				null,
				false,
				"SEARCH_FALLBACK",
				fallbackUrl,
				now
		);
	}

	@Transactional
	public MatchHighlightsResponse curateHighlight(Long matchId, AdminMatchMediaRequest request) {
		Match match = matchRepository.findWithDetailsById(matchId)
				.orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));

		String videoId = extractVideoId(request.youtubeUrlOrId());
		Instant now = clock.instant();
		String title = request.title() != null && !request.title().isBlank()
				? request.title().trim()
				: match.getHomeTeam().getName() + " vs " + match.getAwayTeam().getName() + " — Resumen";
		String channel = request.channelName() != null && !request.channelName().isBlank()
				? request.channelName().trim()
				: "Curado manualmente";
		String thumb = "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
		boolean embeddable = request.embeddable() == null || request.embeddable();

		MatchMediaCache saved = saveCache(
				matchId,
				videoId,
				truncate(title, 200),
				truncate(channel, 120),
				thumb,
				embeddable,
				"ADMIN_CURATED",
				now
		);
		return toResponse(matchId, saved, buildSearchFallbackUrl(match));
	}

	@Transactional
	public void clearHighlight(Long matchId) {
		if (mediaCacheRepository.existsById(matchId)) {
			mediaCacheRepository.deleteById(matchId);
		}
	}

	static String extractVideoId(String rawInput) {
		if (rawInput == null || rawInput.isBlank()) {
			throw new IllegalArgumentException("Se requiere una URL o ID válido de YouTube.");
		}
		String trimmed = rawInput.trim();
		if (RAW_VIDEO_ID.matcher(trimmed).matches()) {
			return trimmed;
		}
		Matcher matcher = URL_VIDEO_ID.matcher(trimmed);
		if (matcher.find()) {
			return matcher.group(1);
		}
		throw new IllegalArgumentException("No se pudo extraer un ID válido de YouTube (11 caracteres).");
	}

	static String buildSearchFallbackUrl(Match match) {
		String home = match.getHomeTeam() != null ? match.getHomeTeam().getName() : "";
		String away = match.getAwayTeam() != null ? match.getAwayTeam().getName() : "";
		String comp = match.getCompetition() != null ? match.getCompetition().getName() : "";
		String year = match.getUtcDate() != null
				? String.valueOf(match.getUtcDate().atZone(ZoneOffset.UTC).getYear())
				: "";
		String query = (home + " vs " + away + " resumen goles " + comp + " " + year)
				.trim()
				.replaceAll("\\s+", " ");
		return "https://www.youtube.com/results?search_query="
				+ URLEncoder.encode(query, StandardCharsets.UTF_8);
	}

	private Optional<YouTubeCandidate> searchYouTube(Match match) {
		try {
			String home = match.getHomeTeam() != null ? match.getHomeTeam().getName() : "";
			String away = match.getAwayTeam() != null ? match.getAwayTeam().getName() : "";
			String comp = match.getCompetition() != null ? match.getCompetition().getName() : "";
			String query = (home + " " + away + " resumen goles " + comp).trim();

			Instant matchTime = match.getUtcDate() != null ? match.getUtcDate() : clock.instant().minus(Duration.ofDays(3));
			String publishedAfter = matchTime.minus(Duration.ofHours(2)).toString();
			String publishedBefore = matchTime.plus(Duration.ofDays(5)).toString();

			YouTubeSearchPayload payload = restClient.get()
					.uri(uriBuilder -> uriBuilder
							.path("/search")
							.queryParam("part", "snippet")
							.queryParam("type", "video")
							.queryParam("maxResults", 6)
							.queryParam("q", query)
							.queryParam("publishedAfter", publishedAfter)
							.queryParam("publishedBefore", publishedBefore)
							.queryParam("key", apiKey)
							.build())
					.retrieve()
					.body(YouTubeSearchPayload.class);

			if (payload == null || payload.items() == null || payload.items().isEmpty()) {
				return Optional.empty();
			}

			return payload.items().stream()
					.filter(item -> item.id() != null && item.id().videoId() != null && item.snippet() != null)
					.map(item -> {
						String title = nonNull(item.snippet().title());
						String channel = nonNull(item.snippet().channelTitle());
						String thumb = extractThumbnail(item.snippet().thumbnails(), item.id().videoId());
						int score = scoreCandidate(title, channel, home, away);
						return new YouTubeCandidate(item.id().videoId(), title, channel, thumb, score);
					})
					.filter(c -> c.score() > 0)
					.max(Comparator.comparingInt(YouTubeCandidate::score));
		} catch (RestClientException ex) {
			log.warn("YouTube highlights lookup failed for match {}: {}", match.getId(), ex.getMessage());
			return Optional.empty();
		}
	}

	static int scoreCandidate(String title, String channel, String home, String away) {
		String t = title.toLowerCase(Locale.ROOT);
		String c = channel.toLowerCase(Locale.ROOT);
		int score = 0;

		if (containsTeamKeyword(t, home)) score += 30;
		if (containsTeamKeyword(t, away)) score += 30;
		for (String kw : OFFICIAL_CHANNEL_KEYWORDS) {
			if (c.contains(kw)) {
				score += 40;
				break;
			}
		}
		for (String kw : POSITIVE_TITLE_KEYWORDS) {
			if (t.contains(kw)) {
				score += 15;
				break;
			}
		}
		for (String noise : NOISE_TITLE_KEYWORDS) {
			if (t.contains(noise)) {
				score -= 45;
			}
		}
		return score;
	}

	private static boolean containsTeamKeyword(String haystack, String teamName) {
		if (teamName == null || teamName.isBlank()) return false;
		String clean = teamName.toLowerCase(Locale.ROOT).trim();
		if (haystack.contains(clean)) return true;
		for (String token : clean.split("\\s+")) {
			if (token.length() >= 4 && haystack.contains(token)) {
				return true;
			}
		}
		return false;
	}

	private MatchMediaCache saveCache(
			Long matchId,
			String videoId,
			String title,
			String channel,
			String thumb,
			boolean embeddable,
			String source,
			Instant now
	) {
		MatchMediaCache entity = mediaCacheRepository.findById(matchId)
				.orElseGet(() -> new MatchMediaCache(matchId, videoId, title, channel, thumb, embeddable, source, now));
		entity.update(videoId, title, channel, thumb, embeddable, source, now);
		return mediaCacheRepository.save(entity);
	}

	private static MatchHighlightsResponse toResponse(Long matchId, MatchMediaCache entity, String fallbackUrl) {
		String videoId = entity.getYoutubeVideoId();
		boolean hasVideo = videoId != null && !videoId.isBlank();
		return new MatchHighlightsResponse(
				matchId,
				true,
				hasVideo ? "RESOLVED" : "FALLBACK_SEARCH",
				hasVideo ? videoId : null,
				hasVideo ? "https://www.youtube-nocookie.com/embed/" + videoId + "?rel=0" : null,
				hasVideo ? "https://www.youtube.com/watch?v=" + videoId : null,
				entity.getYoutubeTitle(),
				entity.getYoutubeChannel(),
				entity.getThumbnailUrl(),
				hasVideo && entity.isEmbeddable(),
				entity.getSource(),
				fallbackUrl,
				entity.getResolvedAt()
		);
	}

	private static String extractThumbnail(YouTubeThumbnails thumbnails, String videoId) {
		if (thumbnails != null) {
			if (thumbnails.high() != null && thumbnails.high().url() != null) return thumbnails.high().url();
			if (thumbnails.medium() != null && thumbnails.medium().url() != null) return thumbnails.medium().url();
		}
		return "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
	}

	private static String nonNull(String s) {
		return s != null ? s.trim() : "";
	}

	private static String truncate(String s, int max) {
		if (s == null) return null;
		return s.length() <= max ? s : s.substring(0, max);
	}

	private record YouTubeCandidate(String videoId, String title, String channelTitle, String thumbnailUrl, int score) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record YouTubeSearchPayload(List<YouTubeSearchItem> items) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record YouTubeSearchItem(YouTubeVideoId id, YouTubeSnippet snippet) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record YouTubeVideoId(String videoId) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record YouTubeSnippet(String title, String channelTitle, YouTubeThumbnails thumbnails) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record YouTubeThumbnails(YouTubeThumb high, YouTubeThumb medium) {}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record YouTubeThumb(String url) {}
}
