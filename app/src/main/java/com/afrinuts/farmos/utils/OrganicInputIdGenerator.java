package com.afrinuts.farmos.utils;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class OrganicInputIdGenerator {
    private OrganicInputIdGenerator() {}
    public static String buildOrganicInputId(String programmeCode, int sequence) {
        String year = new SimpleDateFormat("yyyy", Locale.getDefault()).format(new Date());
        return "INPUT-" + programmeCode + "-" + year + "-" + String.format(Locale.US, "%03d", sequence);
    }
    public static String sequencePrefix(String programmeCode) {
        String year = new SimpleDateFormat("yyyy", Locale.getDefault()).format(new Date());
        return "INPUT-" + programmeCode + "-" + year + "-";
    }
}
