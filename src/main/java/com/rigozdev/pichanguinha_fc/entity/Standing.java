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
import java.util.Objects;

@Entity
@Table(name = "standings")
public class Standing {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "season_id", nullable = false)
	private Season season;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "team_id", nullable = false)
	private Team team;

	@Column(nullable = false)
	private int position;

	@Column(name = "played_games", nullable = false)
	private int playedGames;

	@Column(nullable = false)
	private int won;

	@Column(nullable = false)
	private int draw;

	@Column(nullable = false)
	private int lost;

	@Column(nullable = false)
	private int points;

	@Column(name = "goals_for", nullable = false)
	private int goalsFor;

	@Column(name = "goals_against", nullable = false)
	private int goalsAgainst;

	@Column(name = "goal_difference", nullable = false)
	private int goalDifference;

	@Column(length = 32)
	private String form;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Standing() {}

	public Standing(
			Season season,
			Team team,
			int position,
			int playedGames,
			int won,
			int draw,
			int lost,
			int points,
			int goalsFor,
			int goalsAgainst,
			int goalDifference,
			String form,
			Instant updatedAt
	) {
		this.season = season;
		this.team = team;
		this.position = position;
		this.playedGames = playedGames;
		this.won = won;
		this.draw = draw;
		this.lost = lost;
		this.points = points;
		this.goalsFor = goalsFor;
		this.goalsAgainst = goalsAgainst;
		this.goalDifference = goalDifference;
		this.form = form;
		this.updatedAt = updatedAt;
	}

	public Long getId() { return id; }
	public Season getSeason() { return season; }
	public Team getTeam() { return team; }
	public int getPosition() { return position; }
	public int getPlayedGames() { return playedGames; }
	public int getWon() { return won; }
	public int getDraw() { return draw; }
	public int getLost() { return lost; }
	public int getPoints() { return points; }
	public int getGoalsFor() { return goalsFor; }
	public int getGoalsAgainst() { return goalsAgainst; }
	public int getGoalDifference() { return goalDifference; }
	public String getForm() { return form; }
	public Instant getUpdatedAt() { return updatedAt; }

	public boolean applyUpdate(
			int position,
			int playedGames,
			int won,
			int draw,
			int lost,
			int points,
			int goalsFor,
			int goalsAgainst,
			int goalDifference,
			String form,
			Instant updatedAt
	) {
		boolean changed = this.position != position
				|| this.playedGames != playedGames
				|| this.won != won
				|| this.draw != draw
				|| this.lost != lost
				|| this.points != points
				|| this.goalsFor != goalsFor
				|| this.goalsAgainst != goalsAgainst
				|| this.goalDifference != goalDifference
				|| !Objects.equals(this.form, form);

		this.position = position;
		this.playedGames = playedGames;
		this.won = won;
		this.draw = draw;
		this.lost = lost;
		this.points = points;
		this.goalsFor = goalsFor;
		this.goalsAgainst = goalsAgainst;
		this.goalDifference = goalDifference;
		this.form = form;
		this.updatedAt = updatedAt;
		return changed;
	}
}
