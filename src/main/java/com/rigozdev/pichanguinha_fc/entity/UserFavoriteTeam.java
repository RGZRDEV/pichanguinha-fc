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
import java.util.UUID;

@Entity
@Table(name = "user_favorite_teams")
public class UserFavoriteTeam {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private UUID userId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "team_id", nullable = false)
	private Team team;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected UserFavoriteTeam() {}

	public UserFavoriteTeam(UUID userId, Team team, Instant createdAt) {
		this.userId = userId;
		this.team = team;
		this.createdAt = createdAt;
	}

	public Long getId() { return id; }
	public UUID getUserId() { return userId; }
	public Team getTeam() { return team; }
	public Instant getCreatedAt() { return createdAt; }
}
