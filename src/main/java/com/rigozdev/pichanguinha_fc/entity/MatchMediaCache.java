package com.rigozdev.pichanguinha_fc.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "match_media_cache")
public class MatchMediaCache {

	@Id
	@Column(name = "match_id")
	private Long matchId;

	@Column(name = "youtube_video_id", length = 32)
	private String youtubeVideoId;

	@Column(name = "youtube_title", length = 200)
	private String youtubeTitle;

	@Column(name = "youtube_channel", length = 120)
	private String youtubeChannel;

	@Column(name = "thumbnail_url", length = 500)
	private String thumbnailUrl;

	@Column(nullable = false)
	private boolean embeddable = true;

	@Column(nullable = false, length = 24)
	private String source;

	@Column(name = "resolved_at", nullable = false)
	private Instant resolvedAt;

	protected MatchMediaCache() {}

	public MatchMediaCache(
			Long matchId,
			String youtubeVideoId,
			String youtubeTitle,
			String youtubeChannel,
			String thumbnailUrl,
			boolean embeddable,
			String source,
			Instant resolvedAt
	) {
		this.matchId = matchId;
		this.youtubeVideoId = youtubeVideoId;
		this.youtubeTitle = youtubeTitle;
		this.youtubeChannel = youtubeChannel;
		this.thumbnailUrl = thumbnailUrl;
		this.embeddable = embeddable;
		this.source = source;
		this.resolvedAt = resolvedAt;
	}

	public Long getMatchId() { return matchId; }
	public String getYoutubeVideoId() { return youtubeVideoId; }
	public String getYoutubeTitle() { return youtubeTitle; }
	public String getYoutubeChannel() { return youtubeChannel; }
	public String getThumbnailUrl() { return thumbnailUrl; }
	public boolean isEmbeddable() { return embeddable; }
	public String getSource() { return source; }
	public Instant getResolvedAt() { return resolvedAt; }

	public void update(
			String youtubeVideoId,
			String youtubeTitle,
			String youtubeChannel,
			String thumbnailUrl,
			boolean embeddable,
			String source,
			Instant resolvedAt
	) {
		this.youtubeVideoId = youtubeVideoId;
		this.youtubeTitle = youtubeTitle;
		this.youtubeChannel = youtubeChannel;
		this.thumbnailUrl = thumbnailUrl;
		this.embeddable = embeddable;
		this.source = source;
		this.resolvedAt = resolvedAt;
	}
}
