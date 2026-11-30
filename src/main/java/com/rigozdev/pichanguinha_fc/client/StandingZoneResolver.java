package com.rigozdev.pichanguinha_fc.client;

import com.rigozdev.pichanguinha_fc.entity.StandingZone;
import java.util.Locale;

/**
 * Normaliza rachas (W/D/L), nombres de grupos/conferencias y zonas de clasificación/descenso
 * combinando primero metadatos oficiales del proveedor (ESPN entry.note) y luego reglas
 * de respaldo por competición cuando el proveedor no las entrega.
 */
public final class StandingZoneResolver {

	private StandingZoneResolver() {}

	public record ResolvedZone(StandingZone zoneCode, String zoneLabel) {
		public static final ResolvedZone NONE = new ResolvedZone(null, null);
	}

	public static ResolvedZone resolve(
			String competitionCode,
			int position,
			int groupSize,
			String providerNoteDescription
	) {
		if (providerNoteDescription != null && !providerNoteDescription.isBlank()) {
			return resolveFromProviderNote(providerNoteDescription.trim());
		}
		return resolveFromFallbackRules(competitionCode, position, groupSize);
	}

	public static String normalizeForm(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String compact = raw.trim().toUpperCase(Locale.ROOT)
				.replace(",", "")
				.replace(" ", "");
		if (compact.isEmpty()) {
			return null;
		}
		for (int i = 0; i < compact.length(); i++) {
			char c = compact.charAt(i);
			if (c != 'W' && c != 'D' && c != 'L') {
				return null;
			}
		}
		if (compact.length() > 5) {
			compact = compact.substring(compact.length() - 5);
		}
		StringBuilder sb = new StringBuilder(compact.length() * 2 - 1);
		for (int i = 0; i < compact.length(); i++) {
			if (i > 0) {
				sb.append(',');
			}
			sb.append(compact.charAt(i));
		}
		return sb.toString();
	}

	public static String formatGroupName(String competitionCode, String rawName, String rawAbbreviation) {
		String base = (rawName != null && !rawName.isBlank())
				? rawName.trim()
				: (rawAbbreviation != null && !rawAbbreviation.isBlank() ? rawAbbreviation.trim() : null);
		if (base == null) {
			return null;
		}

		String lower = base.toLowerCase(Locale.ROOT);
		String normalizedCode = competitionCode != null ? competitionCode.trim().toUpperCase(Locale.ROOT) : "";

		if (lower.equals("eastern conference") || lower.equals("east")) {
			return "Conferencia Este";
		}
		if (lower.equals("western conference") || lower.equals("west")) {
			return "Conferencia Oeste";
		}
		if (lower.startsWith("group ")) {
			String suffix = base.substring(6).trim();
			if ("ARG".equals(normalizedCode)) {
				return truncate("Zona " + suffix, 64);
			}
			return truncate("Grupo " + suffix, 64);
		}
		return truncate(base, 64);
	}

	private static ResolvedZone resolveFromProviderNote(String description) {
		String lower = description.toLowerCase(Locale.ROOT);

		if (lower.contains("relegation playoff") || lower.contains("relegation play-off")
				|| lower.contains("promotion/relegation") || lower.contains("promoción")) {
			return new ResolvedZone(StandingZone.RELEGATION_PLAYOFF, "Promoción / Playoff descenso");
		}
		if (lower.contains("relegat") || lower.contains("descenso")) {
			return new ResolvedZone(StandingZone.RELEGATION, "Descenso");
		}
		if (lower.contains("eliminated")) {
			return new ResolvedZone(StandingZone.RELEGATION, "Eliminado");
		}
		if (lower.contains("champions league")) {
			if (lower.contains("qualif") || lower.contains("playoff") || lower.contains("play-off")) {
				return new ResolvedZone(StandingZone.SECONDARY_QUALIFICATION, "Champions League (Fase previa)");
			}
			return new ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Champions League");
		}
		if (lower.contains("europa league")) {
			return new ResolvedZone(StandingZone.SECONDARY_QUALIFICATION, "Europa League");
		}
		if (lower.contains("conference league")) {
			return new ResolvedZone(StandingZone.TERTIARY_QUALIFICATION, "Conference League");
		}
		if (lower.contains("libertadores")) {
			if (lower.contains("qualif") || lower.contains("playoff") || lower.contains("previa")) {
				return new ResolvedZone(StandingZone.SECONDARY_QUALIFICATION, "Copa Libertadores (Fase previa)");
			}
			return new ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Copa Libertadores");
		}
		if (lower.contains("sudamericana")) {
			if (lower.contains("playoff") || lower.contains("ko")) {
				return new ResolvedZone(StandingZone.TERTIARY_QUALIFICATION, "Playoffs Sudamericana");
			}
			return new ResolvedZone(StandingZone.TERTIARY_QUALIFICATION, "Copa Sudamericana");
		}
		if (lower.contains("wild card")) {
			return new ResolvedZone(StandingZone.TERTIARY_QUALIFICATION, "Wild Card MLS Cup");
		}
		if (lower.contains("mls cup playoffs")) {
			return new ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Playoffs MLS Cup");
		}
		if (lower.contains("round of 16")) {
			return new ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Octavos de final");
		}
		if (lower.contains("unseeded")) {
			return new ResolvedZone(StandingZone.TERTIARY_QUALIFICATION, "Playoffs (No cabeza de serie)");
		}
		if (lower.contains("seeded")) {
			return new ResolvedZone(StandingZone.SECONDARY_QUALIFICATION, "Playoffs (Cabeza de serie)");
		}
		if (lower.contains("playoff") || lower.contains("play-off")) {
			return new ResolvedZone(StandingZone.SECONDARY_QUALIFICATION, "Playoffs");
		}
		return new ResolvedZone(StandingZone.SECONDARY_QUALIFICATION, truncate(description, 120));
	}

	private static ResolvedZone resolveFromFallbackRules(String competitionCode, int position, int groupSize) {
		if (competitionCode == null || position <= 0) {
			return ResolvedZone.NONE;
		}
		String code = competitionCode.trim().toUpperCase(Locale.ROOT);
		return switch (code) {
			case "CHI" -> {
				if (position <= 2) {
					yield new ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Copa Libertadores");
				}
				if (position == 3) {
					yield new ResolvedZone(StandingZone.SECONDARY_QUALIFICATION, "Copa Libertadores (Fase previa)");
				}
				if (position <= 7) {
					yield new ResolvedZone(StandingZone.TERTIARY_QUALIFICATION, "Copa Sudamericana");
				}
				if (groupSize >= 12 && position > groupSize - 2) {
					yield new ResolvedZone(StandingZone.RELEGATION, "Descenso");
				}
				yield ResolvedZone.NONE;
			}
			case "ARG" -> position <= 8
					? new ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Playoffs (Octavos de final)")
					: ResolvedZone.NONE;
			case "MLS" -> {
				if (position <= 7) {
					yield new ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Playoffs MLS Cup");
				}
				if (position <= 9) {
					yield new ResolvedZone(StandingZone.TERTIARY_QUALIFICATION, "Wild Card MLS Cup");
				}
				yield ResolvedZone.NONE;
			}
			case "CLI" -> {
				if (position <= 2) {
					yield new ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Octavos de final");
				}
				if (position == 3) {
					yield new ResolvedZone(StandingZone.TERTIARY_QUALIFICATION, "Playoffs Sudamericana");
				}
				yield ResolvedZone.NONE;
			}
			case "CL" -> {
				if (position <= 8) {
					yield new ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Octavos de final");
				}
				if (position <= 16) {
					yield new ResolvedZone(StandingZone.SECONDARY_QUALIFICATION, "Playoffs (Cabeza de serie)");
				}
				if (position <= 24) {
					yield new ResolvedZone(StandingZone.TERTIARY_QUALIFICATION, "Playoffs (No cabeza de serie)");
				}
				if (groupSize >= 25) {
					yield new ResolvedZone(StandingZone.RELEGATION, "Eliminado");
				}
				yield ResolvedZone.NONE;
			}
			case "PL", "PD", "SA" -> {
				if (position <= 4) {
					yield new ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Champions League");
				}
				if (position == 5) {
					yield new ResolvedZone(StandingZone.SECONDARY_QUALIFICATION, "Europa League");
				}
				if (position == 6) {
					yield new ResolvedZone(StandingZone.TERTIARY_QUALIFICATION, "Conference League");
				}
				if (groupSize >= 14 && position > groupSize - 3) {
					yield new ResolvedZone(StandingZone.RELEGATION, "Descenso");
				}
				yield ResolvedZone.NONE;
			}
			case "BL1" -> {
				if (position <= 4) {
					yield new ResolvedZone(StandingZone.PRIMARY_QUALIFICATION, "Champions League");
				}
				if (position == 5) {
					yield new ResolvedZone(StandingZone.SECONDARY_QUALIFICATION, "Europa League");
				}
				if (position == 6) {
					yield new ResolvedZone(StandingZone.TERTIARY_QUALIFICATION, "Conference League");
				}
				if (groupSize >= 16 && position == groupSize - 2) {
					yield new ResolvedZone(StandingZone.RELEGATION_PLAYOFF, "Promoción / Playoff descenso");
				}
				if (groupSize >= 16 && position > groupSize - 2) {
					yield new ResolvedZone(StandingZone.RELEGATION, "Descenso");
				}
				yield ResolvedZone.NONE;
			}
			default -> ResolvedZone.NONE;
		};
	}

	private static String truncate(String value, int maxLen) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
	}
}
