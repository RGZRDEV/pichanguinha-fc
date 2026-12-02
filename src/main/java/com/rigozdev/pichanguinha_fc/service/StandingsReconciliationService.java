package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.client.StandingZoneResolver;
import com.rigozdev.pichanguinha_fc.dto.StandingResponse;
import com.rigozdev.pichanguinha_fc.entity.StandingZone;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Reconcilia de forma temporal la tabla de posiciones cuando un partido pasa a {@code FINISHED}
 * en proveedores cuyo endpoint {@code /standings} actualiza con retardo (ej. API-Football v3).
 *
 * <p>Al registrar la transición se guarda la línea base de {@code playedGames} previa de cada
 * equipo. Mientras el proveedor siga devolviendo {@code playedGames <= baseline}, el resultado
 * finalizado se proyecta en puntos, goles, diferencia, racha y posición; en cuanto el proveedor
 * incrementa {@code playedGames}, la entrada se descarta automáticamente evitando doble conteo.
 */
@Service
public class StandingsReconciliationService {

	private static final Logger log = LoggerFactory.getLogger(StandingsReconciliationService.class);
	static final Duration PENDING_TTL = Duration.ofHours(6);

	private final Clock clock;
	private final Map<Long, ConcurrentHashMap<Long, PendingFinishedMatch>> pendingBySeason = new ConcurrentHashMap<>();
	private final Map<String, Instant> lastRefreshByCompetition = new ConcurrentHashMap<>();

	@Autowired
	public StandingsReconciliationService() {
		this(Clock.systemUTC());
	}

	StandingsReconciliationService(Clock clock) {
		this.clock = clock;
	}

	public void recordFinishedMatch(
			Long seasonId,
			String competitionCode,
			Long matchId,
			Long homeTeamId,
			Long awayTeamId,
			int homeScore,
			int awayScore,
			Integer homeBaselinePlayedGames,
			Integer awayBaselinePlayedGames,
			Instant finishedAt
	) {
		if (seasonId == null || matchId == null || homeTeamId == null || awayTeamId == null) {
			return;
		}
		if (homeBaselinePlayedGames == null && awayBaselinePlayedGames == null) {
			return;
		}
		String normalizedCode = competitionCode != null ? competitionCode.trim().toUpperCase() : "";
		Instant effectiveFinishedAt = finishedAt != null ? finishedAt : clock.instant();

		ConcurrentHashMap<Long, PendingFinishedMatch> seasonMap =
				pendingBySeason.computeIfAbsent(seasonId, ignored -> new ConcurrentHashMap<>());
		seasonMap.compute(matchId, (id, existing) -> {
			if (existing != null) {
				return new PendingFinishedMatch(
						existing.seasonId(),
						existing.competitionCode(),
						existing.matchId(),
						existing.homeTeamId(),
						existing.awayTeamId(),
						homeScore,
						awayScore,
						existing.homeBaselinePlayedGames(),
						existing.awayBaselinePlayedGames(),
						effectiveFinishedAt
				);
			}
			log.info("Queued finished-match standings reconciliation for {} match={} (score {}-{}, baseline PJ home={} away={})",
					normalizedCode, matchId, homeScore, awayScore, homeBaselinePlayedGames, awayBaselinePlayedGames);
			return new PendingFinishedMatch(
					seasonId,
					normalizedCode,
					matchId,
					homeTeamId,
					awayTeamId,
					homeScore,
					awayScore,
					homeBaselinePlayedGames,
					awayBaselinePlayedGames,
					effectiveFinishedAt
			);
		});
	}

	public boolean updatePendingScoreIfPresent(Long seasonId, Long matchId, int homeScore, int awayScore, Instant updatedAt) {
		if (seasonId == null || matchId == null) {
			return false;
		}
		ConcurrentHashMap<Long, PendingFinishedMatch> seasonMap = pendingBySeason.get(seasonId);
		if (seasonMap == null) {
			return false;
		}
		PendingFinishedMatch updated = seasonMap.computeIfPresent(matchId, (id, existing) -> {
			if (existing.homeScore() == homeScore && existing.awayScore() == awayScore) {
				return existing;
			}
			return new PendingFinishedMatch(
					existing.seasonId(),
					existing.competitionCode(),
					existing.matchId(),
					existing.homeTeamId(),
					existing.awayTeamId(),
					homeScore,
					awayScore,
					existing.homeBaselinePlayedGames(),
					existing.awayBaselinePlayedGames(),
					updatedAt != null ? updatedAt : clock.instant()
			);
		});
		return updated != null;
	}

	public List<StandingResponse> reconcile(Long seasonId, String competitionCode, List<StandingResponse> rawRows) {
		if (seasonId == null || rawRows == null || rawRows.isEmpty()) {
			return rawRows != null ? rawRows : List.of();
		}
		ConcurrentHashMap<Long, PendingFinishedMatch> seasonMap = pendingBySeason.get(seasonId);
		if (seasonMap == null || seasonMap.isEmpty()) {
			return rawRows;
		}

		Instant now = clock.instant();
		Map<Long, StandingResponse> rawByTeamId = new HashMap<>(rawRows.size() * 2);
		for (StandingResponse row : rawRows) {
			if (row.team() != null && row.team().id() != null) {
				rawByTeamId.put(row.team().id(), row);
			}
		}

		Map<Long, MutableRow> workingByTeamId = null;
		boolean anyDeltaApplied = false;

		for (PendingFinishedMatch pending : List.copyOf(seasonMap.values())) {
			if (Duration.between(pending.finishedAt(), now).compareTo(PENDING_TTL) > 0) {
				seasonMap.remove(pending.matchId(), pending);
				continue;
			}

			StandingResponse rawHome = rawByTeamId.get(pending.homeTeamId());
			StandingResponse rawAway = rawByTeamId.get(pending.awayTeamId());

			boolean homeStillLagging = pending.homeBaselinePlayedGames() != null
					&& rawHome != null
					&& rawHome.playedGames() <= pending.homeBaselinePlayedGames();
			boolean awayStillLagging = pending.awayBaselinePlayedGames() != null
					&& rawAway != null
					&& rawAway.playedGames() <= pending.awayBaselinePlayedGames();

			if (!homeStillLagging && !awayStillLagging) {
				if (seasonMap.remove(pending.matchId(), pending)) {
					log.info("Cleared finished-match standings reconciliation for {} match={}: provider standings caught up",
							pending.competitionCode(), pending.matchId());
				}
				continue;
			}

			if (workingByTeamId == null) {
				workingByTeamId = new LinkedHashMap<>(rawRows.size() * 2);
				for (StandingResponse row : rawRows) {
					workingByTeamId.put(row.team().id(), MutableRow.from(row));
				}
			}

			if (homeStillLagging) {
				MutableRow homeRow = workingByTeamId.get(pending.homeTeamId());
				if (homeRow != null) {
					homeRow.applyMatchResult(pending.homeScore(), pending.awayScore(), pending.finishedAt());
					anyDeltaApplied = true;
				}
			}
			if (awayStillLagging) {
				MutableRow awayRow = workingByTeamId.get(pending.awayTeamId());
				if (awayRow != null) {
					awayRow.applyMatchResult(pending.awayScore(), pending.homeScore(), pending.finishedAt());
					anyDeltaApplied = true;
				}
			}
		}

		if (seasonMap.isEmpty()) {
			pendingBySeason.remove(seasonId, seasonMap);
		}
		if (!anyDeltaApplied || workingByTeamId == null) {
			return rawRows;
		}

		return rerankGroups(competitionCode, rawRows, workingByTeamId);
	}

	public Set<String> competitionCodesDueForRefresh(Instant now, Duration minInterval) {
		Instant effectiveNow = now != null ? now : clock.instant();
		Set<String> pendingCodes = new LinkedHashSet<>();

		for (var entry : pendingBySeason.entrySet()) {
			ConcurrentHashMap<Long, PendingFinishedMatch> seasonMap = entry.getValue();
			for (PendingFinishedMatch pending : List.copyOf(seasonMap.values())) {
				if (Duration.between(pending.finishedAt(), effectiveNow).compareTo(PENDING_TTL) > 0) {
					seasonMap.remove(pending.matchId(), pending);
					continue;
				}
				if (!pending.competitionCode().isBlank()) {
					pendingCodes.add(pending.competitionCode());
				}
			}
			if (seasonMap.isEmpty()) {
				pendingBySeason.remove(entry.getKey(), seasonMap);
			}
		}

		Set<String> due = new LinkedHashSet<>();
		for (String code : pendingCodes) {
			Instant lastAttempt = lastRefreshByCompetition.get(code);
			if (lastAttempt == null || Duration.between(lastAttempt, effectiveNow).compareTo(minInterval) >= 0) {
				due.add(code);
			}
		}
		return due;
	}

	public void markCompetitionRefreshed(String competitionCode, Instant now) {
		if (competitionCode == null || competitionCode.isBlank()) {
			return;
		}
		lastRefreshByCompetition.put(competitionCode.trim().toUpperCase(), now != null ? now : clock.instant());
	}

	public boolean hasPendingForSeason(Long seasonId) {
		if (seasonId == null) {
			return false;
		}
		ConcurrentHashMap<Long, PendingFinishedMatch> seasonMap = pendingBySeason.get(seasonId);
		return seasonMap != null && !seasonMap.isEmpty();
	}

	void clearAll() {
		pendingBySeason.clear();
		lastRefreshByCompetition.clear();
	}

	private List<StandingResponse> rerankGroups(
			String competitionCode,
			List<StandingResponse> rawRows,
			Map<Long, MutableRow> workingByTeamId
	) {
		Map<GroupKey, List<StandingResponse>> rawByGroup = new LinkedHashMap<>();
		for (StandingResponse raw : rawRows) {
			GroupKey key = new GroupKey(raw.groupOrder(), raw.groupName());
			rawByGroup.computeIfAbsent(key, ignored -> new ArrayList<>()).add(raw);
		}

		List<StandingResponse> result = new ArrayList<>(rawRows.size());
		for (var groupEntry : rawByGroup.entrySet()) {
			List<StandingResponse> groupRaw = groupEntry.getValue();
			Map<Integer, SlotZone> slotZones = new HashMap<>(groupRaw.size() * 2);
			List<MutableRow> groupMutable = new ArrayList<>(groupRaw.size());

			for (StandingResponse raw : groupRaw) {
				slotZones.put(raw.position(), new SlotZone(raw.zoneCode(), raw.zoneLabel()));
				MutableRow row = workingByTeamId.get(raw.team().id());
				if (row != null) {
					groupMutable.add(row);
				}
			}

			groupMutable.sort(Comparator.comparingInt(MutableRow::points).reversed()
					.thenComparing(Comparator.comparingInt(MutableRow::goalDifference).reversed())
					.thenComparing(Comparator.comparingInt(MutableRow::goalsFor).reversed())
					.thenComparing(Comparator.comparingInt(MutableRow::won).reversed())
					.thenComparingInt(MutableRow::originalPosition));

			int groupSize = groupMutable.size();
			for (int idx = 0; idx < groupSize; idx++) {
				int newPosition = idx + 1;
				MutableRow row = groupMutable.get(idx);
				SlotZone slotZone = slotZones.get(newPosition);
				StandingZone zoneCode;
				String zoneLabel;
				if (slotZone != null) {
					zoneCode = slotZone.zoneCode();
					zoneLabel = slotZone.zoneLabel();
				} else {
					var fallback = StandingZoneResolver.resolve(competitionCode, newPosition, groupSize, null);
					zoneCode = fallback.zoneCode();
					zoneLabel = fallback.zoneLabel();
				}
				result.add(row.toResponse(newPosition, zoneCode, zoneLabel));
			}
		}
		return result;
	}

	static String appendFormOutcome(String currentForm, char outcome) {
		String compact = currentForm == null
				? ""
				: currentForm.trim().toUpperCase().replace(",", "").replace(" ", "");
		String combined = compact + outcome;
		if (combined.length() > 5) {
			combined = combined.substring(combined.length() - 5);
		}
		return StandingZoneResolver.normalizeForm(combined);
	}

	private record GroupKey(int groupOrder, String groupName) {}

	private record SlotZone(StandingZone zoneCode, String zoneLabel) {}

	private record PendingFinishedMatch(
			Long seasonId,
			String competitionCode,
			Long matchId,
			Long homeTeamId,
			Long awayTeamId,
			int homeScore,
			int awayScore,
			Integer homeBaselinePlayedGames,
			Integer awayBaselinePlayedGames,
			Instant finishedAt
	) {}

	private static final class MutableRow {
		private final StandingResponse base;
		private final int originalPosition;
		private int playedGames;
		private int won;
		private int draw;
		private int lost;
		private int points;
		private int goalsFor;
		private int goalsAgainst;
		private int goalDifference;
		private String form;
		private Instant updatedAt;

		private MutableRow(StandingResponse base) {
			this.base = base;
			this.originalPosition = base.position();
			this.playedGames = base.playedGames();
			this.won = base.won();
			this.draw = base.draw();
			this.lost = base.lost();
			this.points = base.points();
			this.goalsFor = base.goalsFor();
			this.goalsAgainst = base.goalsAgainst();
			this.goalDifference = base.goalDifference();
			this.form = base.form();
			this.updatedAt = base.updatedAt();
		}

		private static MutableRow from(StandingResponse row) {
			return new MutableRow(row);
		}

		private void applyMatchResult(int scored, int conceded, Instant matchFinishedAt) {
			this.playedGames += 1;
			this.goalsFor += scored;
			this.goalsAgainst += conceded;
			this.goalDifference = this.goalsFor - this.goalsAgainst;

			char outcome;
			if (scored > conceded) {
				this.won += 1;
				this.points += 3;
				outcome = 'W';
			} else if (scored < conceded) {
				this.lost += 1;
				outcome = 'L';
			} else {
				this.draw += 1;
				this.points += 1;
				outcome = 'D';
			}
			this.form = appendFormOutcome(this.form, outcome);
			if (matchFinishedAt != null && (this.updatedAt == null || matchFinishedAt.isAfter(this.updatedAt))) {
				this.updatedAt = matchFinishedAt;
			}
		}

		private int points() { return points; }
		private int goalDifference() { return goalDifference; }
		private int goalsFor() { return goalsFor; }
		private int won() { return won; }
		private int originalPosition() { return originalPosition; }

		private StandingResponse toResponse(int position, StandingZone zoneCode, String zoneLabel) {
			return new StandingResponse(
					position,
					base.groupName(),
					base.groupOrder(),
					base.team(),
					playedGames,
					won,
					draw,
					lost,
					points,
					goalsFor,
					goalsAgainst,
					goalDifference,
					form,
					zoneCode,
					zoneLabel,
					Objects.requireNonNullElse(updatedAt, base.updatedAt())
			);
		}
	}
}
