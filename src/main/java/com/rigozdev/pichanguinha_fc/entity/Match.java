package com.rigozdev.pichanguinha_fc.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

@Entity
@Table(name = "matches")
public class Match {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 40)
	private String provider;

	@Column(name = "external_id", nullable = false, length = 64)
	private String externalId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "competition_id", nullable = false)
	private Competition competition;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "season_id", nullable = false)
	private Season season;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "home_team_id", nullable = false)
	private Team homeTeam;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "away_team_id", nullable = false)
	private Team awayTeam;

	@Column
	private Integer matchday;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 24)
	private MatchStatus status;

	@Column(name = "match_minute")
	private Integer minute;

	@Column(name = "home_score")
	private Integer homeScore;

	@Column(name = "away_score")
	private Integer awayScore;

	@Column(name = "half_time_home_score")
	private Integer halfTimeHomeScore;

	@Column(name = "half_time_away_score")
	private Integer halfTimeAwayScore;

	@Column(name = "utc_date", nullable = false)
	private Instant utcDate;

	@Column(name = "last_synced_at", nullable = false)
	private Instant lastSyncedAt;

	protected Match() {}

	public Match(
			String provider,
			String externalId,
			Competition competition,
			Season season,
			Team homeTeam,
			Team awayTeam,
			Integer matchday,
			MatchStatus status,
			Integer minute,
			Integer homeScore,
			Integer awayScore,
			Integer halfTimeHomeScore,
			Integer halfTimeAwayScore,
			Instant utcDate,
			Instant lastSyncedAt
	) {
		this.provider = provider;
		this.externalId = externalId;
		this.competition = competition;
		this.season = season;
		this.homeTeam = homeTeam;
		this.awayTeam = awayTeam;
		this.matchday = matchday;
		this.status = status;
		this.minute = minute;
		this.homeScore = homeScore;
		this.awayScore = awayScore;
		this.halfTimeHomeScore = halfTimeHomeScore;
		this.halfTimeAwayScore = halfTimeAwayScore;
		this.utcDate = utcDate != null ? utcDate.truncatedTo(ChronoUnit.SECONDS) : null;
		this.lastSyncedAt = lastSyncedAt;
	}

	public Long getId() { return id; }
	public String getProvider() { return provider; }
	public String getExternalId() { return externalId; }
	public Competition getCompetition() { return competition; }
	public Season getSeason() { return season; }
	public Team getHomeTeam() { return homeTeam; }
	public Team getAwayTeam() { return awayTeam; }
	public Integer getMatchday() { return matchday; }
	public MatchStatus getStatus() { return status; }
	public Integer getMinute() { return minute; }
	public Integer getHomeScore() { return homeScore; }
	public Integer getAwayScore() { return awayScore; }
	public Integer getHalfTimeHomeScore() { return halfTimeHomeScore; }
	public Integer getHalfTimeAwayScore() { return halfTimeAwayScore; }
	public Instant getUtcDate() { return utcDate; }
	public Instant getLastSyncedAt() { return lastSyncedAt; }

	/**
	 * Applies incoming match state and returns true if any meaningful field changed.
	 */
	public boolean applyUpdate(
			Integer matchday,
			MatchStatus status,
			Integer minute,
			Integer homeScore,
			Integer awayScore,
			Integer halfTimeHomeScore,
			Integer halfTimeAwayScore,
			Instant utcDate,
			Instant syncedAt
	) {
		Instant normalizedUtcDate = utcDate != null ? utcDate.truncatedTo(ChronoUnit.SECONDS) : null;
		boolean changed = !Objects.equals(this.matchday, matchday)
				|| this.status != status
				|| !Objects.equals(this.minute, minute)
				|| !Objects.equals(this.homeScore, homeScore)
				|| !Objects.equals(this.awayScore, awayScore)
				|| !Objects.equals(this.halfTimeHomeScore, halfTimeHomeScore)
				|| !Objects.equals(this.halfTimeAwayScore, halfTimeAwayScore)
				|| !Objects.equals(this.utcDate, normalizedUtcDate);

		this.matchday = matchday;
		this.status = status;
		this.minute = minute;
		this.homeScore = homeScore;
		this.awayScore = awayScore;
		this.halfTimeHomeScore = halfTimeHomeScore;
		this.halfTimeAwayScore = halfTimeAwayScore;
		this.utcDate = normalizedUtcDate;
		this.lastSyncedAt = syncedAt;
		return changed;
	}
}
