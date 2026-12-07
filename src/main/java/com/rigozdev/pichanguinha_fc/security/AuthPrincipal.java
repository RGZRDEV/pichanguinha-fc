package com.rigozdev.pichanguinha_fc.security;

import java.util.UUID;

public record AuthPrincipal(
		UUID userId,
		String email,
		String username,
		String role
) {}
