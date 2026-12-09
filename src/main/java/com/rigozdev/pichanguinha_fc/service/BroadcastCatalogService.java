package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.dto.AdminMatchBroadcastRequest;
import com.rigozdev.pichanguinha_fc.dto.MatchBroadcastResponse;
import com.rigozdev.pichanguinha_fc.dto.MatchBroadcastResponse.BroadcastChannel;
import com.rigozdev.pichanguinha_fc.entity.Match;
import com.rigozdev.pichanguinha_fc.entity.MatchBroadcastOverride;
import com.rigozdev.pichanguinha_fc.exception.ResourceNotFoundException;
import com.rigozdev.pichanguinha_fc.repository.MatchBroadcastOverrideRepository;
import com.rigozdev.pichanguinha_fc.repository.MatchRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BroadcastCatalogService {

	private static final String REGION_CL = "CL";
	private static final String REGION_LATAM = "LATAM";

	private final MatchBroadcastOverrideRepository overrideRepository;
	private final MatchRepository matchRepository;
	private final Clock clock;

	@Autowired
	public BroadcastCatalogService(
			MatchBroadcastOverrideRepository overrideRepository,
			MatchRepository matchRepository
	) {
		this(overrideRepository, matchRepository, Clock.systemUTC());
	}

	// Lightweight fallback constructor for isolated unit tests without persistence repositories.
	public BroadcastCatalogService() {
		this(null, null, Clock.systemUTC());
	}

	BroadcastCatalogService(
			MatchBroadcastOverrideRepository overrideRepository,
			MatchRepository matchRepository,
			Clock clock
	) {
		this.overrideRepository = overrideRepository;
		this.matchRepository = matchRepository;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public MatchBroadcastResponse resolveForMatch(Match match) {
		if (match == null) {
			return defaultLatamFallback();
		}

		if (overrideRepository != null && match.getId() != null) {
			Optional<MatchBroadcastOverride> override = overrideRepository.findById(match.getId());
			if (override.isPresent()) {
				MatchBroadcastOverride entry = override.get();
				String region = normalizeRegion(entry.getRegion());
				return new MatchBroadcastResponse(
						region,
						regionLabel(region),
						parseChannelsJson(entry.getChannelsJson()),
						entry.getNote(),
						true
				);
			}
		}

		String compCode = match.getCompetition() != null && match.getCompetition().getCode() != null
				? match.getCompetition().getCode().trim().toUpperCase(Locale.ROOT)
				: "";

		return resolveByCompetition(compCode);
	}

	@Transactional
	public MatchBroadcastResponse saveOverride(Long matchId, AdminMatchBroadcastRequest request) {
		if (matchRepository == null || overrideRepository == null) {
			throw new IllegalStateException("Broadcast override persistence is not available.");
		}
		if (!matchRepository.existsById(matchId)) {
			throw new ResourceNotFoundException("Match not found: " + matchId);
		}

		String region = normalizeRegion(request.region());
		List<BroadcastChannel> cleanChannels = request.channels().stream()
				.map(ch -> new BroadcastChannel(
						ch.name() != null ? ch.name().trim() : "",
						normalizeChannelType(ch.type()),
						ch.detail() != null && !ch.detail().isBlank() ? ch.detail().trim() : null
				))
				.filter(ch -> !ch.name().isEmpty())
				.toList();

		String json = serializeChannelsJson(cleanChannels);
		String note = request.note() != null && !request.note().isBlank() ? request.note().trim() : null;
		Instant now = clock.instant();

		MatchBroadcastOverride entity = overrideRepository.findById(matchId)
				.orElseGet(() -> new MatchBroadcastOverride(matchId, region, json, note, now));
		entity.update(region, json, note, now);
		overrideRepository.save(entity);

		return new MatchBroadcastResponse(region, regionLabel(region), cleanChannels, note, true);
	}

	@Transactional
	public void deleteOverride(Long matchId) {
		if (overrideRepository != null && overrideRepository.existsById(matchId)) {
			overrideRepository.deleteById(matchId);
		}
	}

	private static MatchBroadcastResponse resolveByCompetition(String compCode) {
		return switch (compCode) {
			case "CHI" -> new MatchBroadcastResponse(
					REGION_CL,
					regionLabel(REGION_CL),
					List.of(
							new BroadcastChannel("TNT Sports Premium", "TV", "TV cable y satélite en Chile"),
							new BroadcastChannel("Max / Estadio TNT", "STREAMING", "Streaming oficial en Chile"),
							new BroadcastChannel("Mega", "FREE_TV", "1 partido selecto por fecha en TV abierta")
					),
					"Derechos principales en Chile por TNT Sports y Max; Mega emite un partido selecto por jornada.",
					false
			);
			case "CLI" -> new MatchBroadcastResponse(
					REGION_CL,
					regionLabel(REGION_CL),
					List.of(
							new BroadcastChannel("ESPN / ESPN Premium", "TV", "TV paga en Chile"),
							new BroadcastChannel("Disney+", "STREAMING", "Streaming oficial en Chile y Sudamérica"),
							new BroadcastChannel("Chilevisión / Pluto TV", "FREE_TV", "Partidos selectos en señal abierta")
					),
					"Todos los partidos en Disney+; encuentros seleccionados por TV abierta (CHV / Pluto TV).",
					false
			);
			case "CL" -> new MatchBroadcastResponse(
					REGION_CL,
					regionLabel(REGION_CL),
					List.of(
							new BroadcastChannel("ESPN / ESPN Premium", "TV", "TV paga en Chile"),
							new BroadcastChannel("Disney+", "STREAMING", "Streaming oficial en Chile y Sudamérica")
					),
					"Transmisión completa de UEFA Champions League para Chile y Sudamérica vía ESPN / Disney+.",
					false
			);
			case "PL", "SA", "BL1" -> new MatchBroadcastResponse(
					REGION_CL,
					regionLabel(REGION_CL),
					List.of(
							new BroadcastChannel("ESPN", "TV", "TV paga en Chile y Sudamérica"),
							new BroadcastChannel("Disney+", "STREAMING", "Streaming oficial en Chile y Sudamérica")
					),
					"Según programación de la jornada, los encuentros se reparten entre las señales de ESPN y Disney+.",
					false
			);
			case "PD" -> new MatchBroadcastResponse(
					REGION_CL,
					regionLabel(REGION_CL),
					List.of(
							new BroadcastChannel("ESPN / DSports", "TV", "Derechos compartidos por fecha en Chile"),
							new BroadcastChannel("Disney+ / DGO", "STREAMING", "Streaming según asignación del partido")
					),
					"LaLiga alterna partidos por jornada entre ESPN (Disney+) y DSports (DGO) en Chile y Sudamérica.",
					false
			);
			case "ARG" -> new MatchBroadcastResponse(
					REGION_CL,
					regionLabel(REGION_CL),
					List.of(
							new BroadcastChannel("ESPN", "TV", "Partidos selectos en TV paga Chile"),
							new BroadcastChannel("Disney+", "STREAMING", "Streaming en Chile y Sudamérica"),
							new BroadcastChannel("Fanatiz / AFA Play", "STREAMING", "Cobertura completa para Latinoamérica")
					),
					"Encuentros destacados en ESPN / Disney+ y programación completa vía Fanatiz / AFA Play.",
					false
			);
			case "MLS" -> new MatchBroadcastResponse(
					REGION_LATAM,
					regionLabel(REGION_LATAM),
					List.of(
							new BroadcastChannel("Apple TV (MLS Season Pass)", "STREAMING", "Disponible en Chile y toda Latinoamérica")
					),
					"Transmisión global directa en Apple TV para Chile y Latinoamérica.",
					false
			);
			default -> defaultLatamFallback();
		};
	}

	private static MatchBroadcastResponse defaultLatamFallback() {
		return new MatchBroadcastResponse(
				REGION_LATAM,
				regionLabel(REGION_LATAM),
				List.of(),
				"Sin parrilla oficial confirmada para esta competición en Chile o Latinoamérica.",
				false
		);
	}

	private static String normalizeRegion(String region) {
		if (region != null && REGION_LATAM.equalsIgnoreCase(region.trim())) {
			return REGION_LATAM;
		}
		return REGION_CL;
	}

	private static String regionLabel(String region) {
		return REGION_LATAM.equals(region) ? "Latinoamérica" : "Chile";
	}

	private static String normalizeChannelType(String type) {
		if (type == null) return "TV";
		String upper = type.trim().toUpperCase(Locale.ROOT);
		return switch (upper) {
			case "STREAMING", "FREE_TV", "TV" -> upper;
			default -> "TV";
		};
	}

	static List<BroadcastChannel> parseChannelsJson(String json) {
		if (json == null || json.isBlank()) {
			return List.of();
		}
		try {
			List<Object> parsed = JsonParserFactory.getJsonParser().parseList(json);
			List<BroadcastChannel> out = new ArrayList<>();
			for (Object item : parsed) {
				if (item instanceof Map<?, ?> map) {
					Object nameObj = map.get("name");
					Object typeObj = map.get("type");
					Object detailObj = map.get("detail");
					String name = nameObj != null ? String.valueOf(nameObj).trim() : "";
					if (!name.isEmpty()) {
						out.add(new BroadcastChannel(
								name,
								normalizeChannelType(typeObj != null ? String.valueOf(typeObj) : "TV"),
								detailObj != null && !String.valueOf(detailObj).isBlank() ? String.valueOf(detailObj).trim() : null
						));
					}
				}
			}
			return out;
		} catch (RuntimeException ex) {
			return List.of();
		}
	}

	static String serializeChannelsJson(List<BroadcastChannel> channels) {
		StringBuilder sb = new StringBuilder("[");
		for (int i = 0; i < channels.size(); i++) {
			if (i > 0) sb.append(',');
			BroadcastChannel ch = channels.get(i);
			sb.append("{\"name\":").append(jsonString(ch.name()))
					.append(",\"type\":").append(jsonString(ch.type()))
					.append(",\"detail\":").append(ch.detail() != null ? jsonString(ch.detail()) : "null")
					.append('}');
		}
		sb.append(']');
		return sb.toString();
	}

	private static String jsonString(String value) {
		if (value == null) return "\"\"";
		String escaped = value
				.replace("\\", "\\\\")
				.replace("\"", "\\\"")
				.replace("\n", "\\n")
				.replace("\r", "\\r")
				.replace("\t", "\\t");
		return "\"" + escaped + "\"";
	}
}
