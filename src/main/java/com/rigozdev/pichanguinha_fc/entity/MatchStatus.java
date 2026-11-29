package com.rigozdev.pichanguinha_fc.entity;

public enum MatchStatus {
	SCHEDULED,
	TIMED,
	IN_PLAY,
	PAUSED,
	FINISHED,
	POSTPONED,
	SUSPENDED,
	CANCELLED;

	public boolean isLive() {
		return this == IN_PLAY || this == PAUSED;
	}

	public static MatchStatus fromExternal(String raw) {
		if (raw == null || raw.isBlank()) {
			return SCHEDULED;
		}
		return switch (raw.trim().toUpperCase()) {
			case "LIVE", "IN_PLAY" -> IN_PLAY;
			case "PAUSED", "HT" -> PAUSED;
			case "FINISHED", "FT" -> FINISHED;
			case "TIMED" -> TIMED;
			case "POSTPONED" -> POSTPONED;
			case "SUSPENDED" -> SUSPENDED;
			case "CANCELLED", "CANCELED" -> CANCELLED;
			default -> SCHEDULED;
		};
	}
}
