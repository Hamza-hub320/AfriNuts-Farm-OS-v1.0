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
            int activeRefs = 0;
            for (JsonElement element : refs) {
                if (!element.isJsonObject()) return false;
                JsonObject ref = element.getAsJsonObject();
                if (ref.has("supersededAt") && !ref.get("supersededAt").isJsonNull()) continue;
                activeRefs++;
                if (ref.has("uploadedAt") && !ref.get("uploadedAt").isJsonNull()) continue;
                String path = ExpenseAttachmentPaths.forRef(farm, expense.id, ref);
                Tasks.await(FirebaseStorage.getInstance().getReference().child(path).getMetadata(), 12, TimeUnit.SECONDS);
            }
            return activeRefs > 0;
        } catch (Exception missingOrDenied) { return false; }
    }
}
