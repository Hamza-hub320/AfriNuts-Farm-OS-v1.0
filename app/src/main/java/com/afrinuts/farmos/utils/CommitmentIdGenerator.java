package com.afrinuts.farmos.utils;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CommitmentIdGenerator {
    private static final Pattern ID_PATTERN = Pattern.compile("CNT-(\\d{4})-(\\d+)");

    private CommitmentIdGenerator() { }

    public static String generateNextCommitmentId(List<String> existingContractIds) {
        String year = new SimpleDateFormat("yyyy", Locale.US).format(new Date());
        long highest = 0;
        if (existingContractIds != null) {
            for (String id : existingContractIds) {
                if (id == null) continue;
                Matcher matcher = ID_PATTERN.matcher(id);
                if (!matcher.matches() || !year.equals(matcher.group(1))) continue;
                try {
                    highest = Math.max(highest, Long.parseLong(matcher.group(2)));
                } catch (NumberFormatException ignored) {
                    // Ignore legacy or out-of-range sequence values.
                }
            }
        }
        return "CNT-" + year + "-" + String.format(Locale.US, "%03d", highest + 1);
    }
}
