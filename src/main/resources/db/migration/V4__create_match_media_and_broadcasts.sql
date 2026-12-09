CREATE TABLE match_media_cache (
    match_id BIGINT PRIMARY KEY REFERENCES matches(id) ON DELETE CASCADE,
    youtube_video_id VARCHAR(32),
    youtube_title VARCHAR(200),
    youtube_channel VARCHAR(120),
    thumbnail_url VARCHAR(500),
    embeddable BOOLEAN NOT NULL DEFAULT TRUE,
    source VARCHAR(24) NOT NULL,
    resolved_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE match_broadcast_overrides (
    match_id BIGINT PRIMARY KEY REFERENCES matches(id) ON DELETE CASCADE,
    region VARCHAR(16) NOT NULL DEFAULT 'CL',
    channels_json TEXT NOT NULL,
    note VARCHAR(240),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);
