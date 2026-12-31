package com.afrinuts.farmos.data.sync;

import com.google.gson.JsonObject;

/** The one stable path rule shared by receipt upload and receipt verification. */
public final class ExpenseAttachmentPaths {
    private ExpenseAttachmentPaths() {}

    public static String forRef(long farmId, String expenseId, JsonObject ref) {
        String existing = string(ref, "path");
        if (!existing.isEmpty()) return existing;
        String name = string(ref, "name");
        if (name.isEmpty()) name = "receipt";
        String safeName = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safeName.isEmpty()) safeName = "receipt";
        String storageId = string(ref, "storageId");
        String fileName = storageId.isEmpty() ? safeName : storageId + "-" + safeName;
        return "farms/" + farmId + "/expense_attachments/" + expenseId + "/" + fileName;
    }

    public static String string(JsonObject ref, String key) {
        try {
            return ref != null && ref.has(key) && !ref.get(key).isJsonNull()
                    ? ref.get(key).getAsString().trim() : "";
        } catch (RuntimeException ignored) { return ""; }
    }
}
