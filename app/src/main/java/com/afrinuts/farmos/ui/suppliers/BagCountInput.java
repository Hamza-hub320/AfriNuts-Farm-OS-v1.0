package com.afrinuts.farmos.ui.suppliers;

final class BagCountInput {
    private BagCountInput() {}

    static int parse(String value, boolean allowMissing) {
        String text = value == null ? "" : value.trim();
        if (allowMissing && (text.isEmpty() || text.equals("0"))) return 0;
        if (!text.matches("[0-9]+")) throw new IllegalArgumentException("Enter a positive whole bag count");
        try {
            int count = Integer.parseInt(text);
            if (count > 0) return count;
        } catch (NumberFormatException ignored) {}
        throw new IllegalArgumentException("Enter a positive whole bag count");
    }
}
