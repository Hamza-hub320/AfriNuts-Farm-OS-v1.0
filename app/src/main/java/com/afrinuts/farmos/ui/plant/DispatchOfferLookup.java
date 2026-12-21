package com.afrinuts.farmos.ui.plant;

import java.util.Locale;
import java.util.Map;

/** Exact lot references, including the documented AFN and LOT display forms. */
final class DispatchOfferLookup {
    private DispatchOfferLookup() {}

    static String state(boolean complete, String error, boolean approved) {
        if (!complete) return "Checking sale record…";
        if (error != null) return "Sale lookup unavailable — " + error;
        return approved ? null : "Sale record not found — do not dispatch";
    }

    static String key(String value) {
        if (value == null) return "";
        String s = value.trim().toUpperCase(Locale.ROOT);
        String[] parts = s.split("-");
        if (parts.length == 5 && "AFN".equals(parts[0])
                && ("ORG".equals(parts[2]) || "CONV".equals(parts[2]))
                && parts[4].matches("[0-9A-F]{6}"))
            return parts[2] + "-" + parts[4];
        return s.replaceFirst("^LOT-", "");
    }

    static <T> T resolve(Map<String, T> offers, String number, String programme) {
        String k = key(number);
        if (k.isEmpty()) return null;
        T exact = offers.get(k);
        String qualified = k;
        String bare = null;
        if (k.matches("[0-9A-F]{6}") && ("ORG".equals(programme) || "CONV".equals(programme)))
            qualified = programme + "-" + k;
        if (qualified.matches("(ORG|CONV)-[0-9A-F]{6}")
                && qualified.startsWith(programme + "-"))
            bare = qualified.substring(qualified.indexOf('-') + 1);
        T qualifiedOffer = offers.get(qualified);
        T bareOffer = bare == null ? null : offers.get(bare);
        T result = exact;
        for (T candidate : java.util.Arrays.asList(qualifiedOffer, bareOffer)) {
            if (candidate == null) continue;
            if (result != null && result != candidate) return null;
            result = candidate;
        }
        return result;
    }
}
