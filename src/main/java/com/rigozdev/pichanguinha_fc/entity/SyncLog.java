package com.rigozdev.pichanguinha_fc.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "sync_logs")
public class SyncLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 40)
	private String provider;

	@Column(name = "competition_code", length = 16)
	private String competitionCode;

	@Column(name = "sync_type", nullable = false, length = 32)
	private String syncType;

	@Column(nullable = false, length = 24)
	private String status;

	@Column(name = "changes_count", nullable = false)
	private int changesCount;

	@Column(name = "error_message", length = 512)
	private String errorMessage;

	@Column(name = "started_at", nullable = false)
	private Instant startedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

	protected SyncLog() {}

	public SyncLog(String provider, String competitionCode, String syncType, Instant startedAt) {
		this.provider = provider;
		this.competitionCode = competitionCode;
		this.syncType = syncType;
		this.status = "RUNNING";
		this.changesCount = 0;
		this.startedAt = startedAt;
	}

	public Long getId() { return id; }
	public String getProvider() { return provider; }
	public String getCompetitionCode() { return competitionCode; }
	public String getSyncType() { return syncType; }
	public String getStatus() { return status; }
	public int getChangesCount() { return changesCount; }
	public String getErrorMessage() { return errorMessage; }
	public Instant getStartedAt() { return startedAt; }
	public Instant getFinishedAt() { return finishedAt; }

	public void markSuccess(int changesCount, Instant finishedAt) {
		this.status = "SUCCESS";
		this.changesCount = changesCount;
		this.finishedAt = finishedAt;
	}

	public void markFailure(String errorMessage, Instant finishedAt) {
		this.status = "FAILED";
		this.errorMessage = errorMessage != null && errorMessage.length() > 500
				? errorMessage.substring(0, 500)
				: errorMessage;
		this.finishedAt = finishedAt;
	}
}
