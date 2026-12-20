package com.afrinuts.farmos.utils;

import java.util.Locale;

/** Display-only lot identifiers. Stored identifiers are never changed. */
public final class LotDisplay {
    private LotDisplay() {}

    public static String shortId(String id) { return shortId(id, null); }

    public static String shortId(String id, String programme) {
        if (id == null || id.trim().isEmpty()) return "—";
        String value = id.trim();
        if (value.matches("(?i)LOT-(ORG|CONV)-[0-9A-F]{6}"))
            return value.toUpperCase(Locale.ROOT);
        String[] parts = value.split("-");
        if (parts.length == 5 && parts[0].equalsIgnoreCase("AFN")
                && parts[4].matches("(?i)[0-9a-f]{6}")
                && parts[2].matches("(?i)ORG|CONV"))
            return "LOT-" + parts[2].toUpperCase(Locale.ROOT) + "-" + parts[4].toUpperCase(Locale.ROOT);
        String prog = programme == null ? "" : programme.trim().toUpperCase(Locale.ROOT);
        String hash = value.replaceFirst("(?i)^LOT-", "");
        if (hash.matches("(?i)[0-9a-f]{6}") && (prog.equals("ORG") || prog.equals("CONV")))
            return "LOT-" + prog + "-" + hash.toUpperCase(Locale.ROOT);
        return value;
    }

    public static String programmeText(String programme) {
        return "ORG".equalsIgnoreCase(programme) ? "ORG (in conversion)" : programme;
    }

    public static boolean matches(String id, String programme, String query) {
        if (query == null || query.trim().isEmpty()) return true;
        String q = query.trim().toLowerCase(Locale.ROOT);
        return (id != null && id.toLowerCase(Locale.ROOT).contains(q))
                || shortId(id, programme).toLowerCase(Locale.ROOT).contains(q);
    }
}
