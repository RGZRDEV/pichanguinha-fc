package com.rigozdev.pichanguinha_fc.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "match_statistics")
public class MatchStatistic {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "match_id", nullable = false)
	private Match match;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "team_id", nullable = false)
	private Team team;

	@Column(name = "possession_pct")
	private Integer possessionPct;

	@Column(name = "shots_total")
	private Integer shotsTotal;

	@Column(name = "shots_on_target")
	private Integer shotsOnTarget;

	@Column
	private Integer corners;

	@Column
	private Integer fouls;

	@Column(name = "yellow_cards")
	private Integer yellowCards;

	@Column(name = "red_cards")
	private Integer redCards;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected MatchStatistic() {}

	public MatchStatistic(
			Match match,
			Team team,
			Integer possessionPct,
			Integer shotsTotal,
			Integer shotsOnTarget,
			Integer corners,
			Integer fouls,
			Integer yellowCards,
			Integer redCards,
			Instant updatedAt
	) {
		this.match = match;
		this.team = team;
		this.possessionPct = possessionPct;
		this.shotsTotal = shotsTotal;
		this.shotsOnTarget = shotsOnTarget;
		this.corners = corners;
		this.fouls = fouls;
		this.yellowCards = yellowCards;
		this.redCards = redCards;
		this.updatedAt = updatedAt;
	}

	public Long getId() { return id; }
	public Match getMatch() { return match; }
	public Team getTeam() { return team; }
	public Integer getPossessionPct() { return possessionPct; }
	public Integer getShotsTotal() { return shotsTotal; }
	public Integer getShotsOnTarget() { return shotsOnTarget; }
	public Integer getCorners() { return corners; }
	public Integer getFouls() { return fouls; }
	public Integer getYellowCards() { return yellowCards; }
	public Integer getRedCards() { return redCards; }
	public Instant getUpdatedAt() { return updatedAt; }

	public void updateStats(
			Integer possessionPct,
			Integer shotsTotal,
			Integer shotsOnTarget,
			Integer corners,
			Integer fouls,
			Integer yellowCards,
			Integer redCards,
			Instant updatedAt
	) {
		this.possessionPct = possessionPct;
		this.shotsTotal = shotsTotal;
		this.shotsOnTarget = shotsOnTarget;
		this.corners = corners;
		this.fouls = fouls;
		this.yellowCards = yellowCards;
		this.redCards = redCards;
		this.updatedAt = updatedAt;
	}
}
