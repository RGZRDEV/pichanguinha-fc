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
import java.time.LocalDate;

@Entity
@Table(name = "seasons")
public class Season {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "competition_id", nullable = false)
	private Competition competition;

	@Column(nullable = false, length = 40)
	private String provider;

	@Column(name = "external_id", nullable = false, length = 64)
	private String externalId;

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	@Column(name = "end_date", nullable = false)
	private LocalDate endDate;

	@Column(name = "current_matchday")
	private Integer currentMatchday;

	@Column(name = "is_current", nullable = false)
	private boolean current;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Season() {}

	public Season(
			Competition competition,
			String provider,
			String externalId,
			LocalDate startDate,
			LocalDate endDate,
			Integer currentMatchday,
			boolean current,
			Instant updatedAt
	) {
		this.competition = competition;
		this.provider = provider;
		this.externalId = externalId;
		this.startDate = startDate;
		this.endDate = endDate;
		this.currentMatchday = currentMatchday;
		this.current = current;
		this.updatedAt = updatedAt;
	}

	public Long getId() { return id; }
	public Competition getCompetition() { return competition; }
	public String getProvider() { return provider; }
	public String getExternalId() { return externalId; }
	public LocalDate getStartDate() { return startDate; }
	public LocalDate getEndDate() { return endDate; }
	public Integer getCurrentMatchday() { return currentMatchday; }
	public boolean isCurrent() { return current; }
	public Instant getUpdatedAt() { return updatedAt; }

	public void updateDetails(LocalDate startDate, LocalDate endDate, Integer currentMatchday, boolean current, Instant updatedAt) {
		this.startDate = startDate;
		this.endDate = endDate;
		this.currentMatchday = currentMatchday;
		this.current = current;
		this.updatedAt = updatedAt;
	}
}
