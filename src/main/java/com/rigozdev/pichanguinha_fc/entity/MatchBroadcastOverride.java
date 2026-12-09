package com.rigozdev.pichanguinha_fc.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "match_broadcast_overrides")
public class MatchBroadcastOverride {

	@Id
	@Column(name = "match_id")
	private Long matchId;

	@Column(nullable = false, length = 16)
	private String region = "CL";

	@Column(name = "channels_json", nullable = false, columnDefinition = "TEXT")
	private String channelsJson;

	@Column(length = 240)
	private String note;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected MatchBroadcastOverride() {}

	public MatchBroadcastOverride(
			Long matchId,
			String region,
			String channelsJson,
			String note,
			Instant updatedAt
	) {
		this.matchId = matchId;
		this.region = region;
		this.channelsJson = channelsJson;
		this.note = note;
		this.updatedAt = updatedAt;
	}

	public Long getMatchId() { return matchId; }
	public String getRegion() { return region; }
	public String getChannelsJson() { return channelsJson; }
	public String getNote() { return note; }
	public Instant getUpdatedAt() { return updatedAt; }

	public void update(String region, String channelsJson, String note, Instant updatedAt) {
		this.region = region;
		this.channelsJson = channelsJson;
		this.note = note;
		this.updatedAt = updatedAt;
	}
}
