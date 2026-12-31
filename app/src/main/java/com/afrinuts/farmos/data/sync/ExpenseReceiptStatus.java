package com.afrinuts.farmos.data.sync;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Receipt completion is explicit per attachment; a reference alone is never proof of upload. */
public final class ExpenseReceiptStatus {
    private ExpenseReceiptStatus() {}
    public static boolean allUploaded(String refsJson) {
        try {
            JsonArray refs = com.google.gson.JsonParser.parseString(refsJson == null ? "[]" : refsJson).getAsJsonArray();
            int activeRefs = 0;
            for (JsonElement element : refs) {
                if (!element.isJsonObject()) return false;
                JsonObject ref = element.getAsJsonObject();
                if (ref.has("supersededAt") && !ref.get("supersededAt").isJsonNull()) continue;
                activeRefs++;
                if (!ref.has("uploadedAt") || ref.get("uploadedAt").isJsonNull()) return false;
            }
            return activeRefs > 0;
        } catch (Exception invalid) { return false; }
    }
}
