package com.rigozdev.pichanguinha_fc.dto;

public record TeamResponse(
		Long id,
		String name,
		String shortName,
		String tla,
		String crestUrl
) {}
