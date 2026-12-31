package com.afrinuts.farmos.data.sync;

import android.content.Context;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.storage.FirebaseStorage;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.concurrent.TimeUnit;

/** Verifies receipt objects against Storage; attachmentRefs alone do not mean uploaded. */
public final class ExpenseAttachmentVerifier {
    private ExpenseAttachmentVerifier() {}
    public static boolean allUploaded(Context context, long farm, ExpenseRecordEntity expense) {
        try {
            JsonArray refs = com.google.gson.JsonParser.parseString(expense.attachmentRefsJson == null ? "[]" : expense.attachmentRefsJson).getAsJsonArray();
            if (refs.size() == 0) return false;
            boolean changed = false;
            for (JsonElement element : refs) {
                if (!element.isJsonObject()) return false;
                JsonObject ref = element.getAsJsonObject();
                if (ref.has("supersededAt") && !ref.get("supersededAt").isJsonNull()) continue;
                if (ref.has("uploadedAt") && !ref.get("uploadedAt").isJsonNull()) continue;
                String path = ref.has("path") ? ref.get("path").getAsString() : "";
                if (path.isEmpty()) {
                    String name = ref.has("name") ? ref.get("name").getAsString() : "receipt";
                    String safe = name.replaceAll("[^A-Za-z0-9._-]", "_");
                    path = "farms/" + farm + "/expense_attachments/" + expense.id + "/" + (safe.isEmpty() ? "receipt" : safe);
                    ref.addProperty("path", path); changed = true;
                }
                Tasks.await(FirebaseStorage.getInstance().getReference().child(path).getMetadata(), 12, TimeUnit.SECONDS);
                ref.addProperty("uploadedAt", System.currentTimeMillis());
                changed = true;
            }
            if (changed) {
                expense.attachmentRefsJson = refs.toString();
                new Thread(() -> com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(context).expenseRecordDao().save(expense), "expense-receipt-marker").start();
            }
            return true;
        } catch (Exception missingOrDenied) { return false; }
    }
}
