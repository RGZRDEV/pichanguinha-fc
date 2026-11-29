package com.rigozdev.pichanguinha_fc.dto;

import java.time.Instant;

public record CompetitionResponse(
		Long id,
		String code,
		String name,
		String areaName,
		String emblemUrl,
		Integer currentMatchday,
		Instant updatedAt
) {}
