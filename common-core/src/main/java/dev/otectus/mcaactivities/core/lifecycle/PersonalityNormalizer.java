package dev.otectus.mcaactivities.core.lifecycle;

import java.util.Locale;

/**
 * Normalizes MCA Reborn personality identifiers across MCA 7.6.x (bare enums),
 * 7.7.x (16 registry-backed {@code mca:<id>} IDs), and 7.8.x (14 registry-backed IDs),
 * mapping legacy aliases cleanly to canonical bare lowercase IDs.
 */
public final class PersonalityNormalizer {
    private PersonalityNormalizer() {}

    /**
     * Strips any namespace prefix (e.g. {@code "mca:introverted"} -> {@code "introverted"}),
     * lowercases with {@link Locale#ROOT}, and maps legacy MCA 7.6 aliases:
     * {@code grumpy -> crabby}, {@code shy -> introverted}, {@code lazy -> relaxed}, {@code witty -> upbeat}.
     */
    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        int colon = s.lastIndexOf(':');
        if (colon >= 0) {
            s = s.substring(colon + 1);
        }
        if (s.startsWith("personality.")) {
            s = s.substring("personality.".length());
        }
        return switch (s) {
            case "grumpy" -> "crabby";
            case "shy" -> "introverted";
            case "lazy" -> "relaxed";
            case "witty" -> "upbeat";
            default -> s;
        };
    }

    /** Human-readable capitalized fallback when no MCA translation key is available. */
    public static String displayFallback(String raw) {
        String norm = normalize(raw);
        if (norm.isEmpty()) {
            return "";
        }
        String[] parts = norm.split("[_\\s]+");
        StringBuilder sb = new StringBuilder(norm.length());
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) sb.append(part.substring(1));
        }
        return sb.toString();
    }
}
