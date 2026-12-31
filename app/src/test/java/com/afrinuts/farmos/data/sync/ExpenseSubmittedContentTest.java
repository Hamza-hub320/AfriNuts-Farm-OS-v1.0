package com.afrinuts.farmos.data.sync;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class ExpenseSubmittedContentTest {
    @Test public void missingServerHistoryAndReceiptPathAdditionsDoNotBlockSubmittedRetry() {
        JsonObject local = expense(300000);
        local.add("history", new JsonArray());
        JsonArray localRefs = new JsonArray();
        JsonObject localRef = new JsonObject();
        localRef.addProperty("name", "receipt.pdf");
        localRef.addProperty("path", "farms/1/expense_attachments/e/storage-receipt.pdf");
        localRef.addProperty("storageId", "storage");
        localRefs.add(localRef);
        local.add("attachmentRefs", localRefs);

        assertTrue(ExpenseSubmittedContent.matches(local, expenseMap(300000)));
    }

    @Test public void locallyChangedSubmittedAmountRemainsLocked() {
        assertFalse(ExpenseSubmittedContent.matches(expense(350000), expenseMap(300000)));
    }

    @Test public void missingZeroReversalTimestampMatchesUnreversedSubmittedRecord() {
        JsonObject local = expense(300000);
        local.addProperty("reversedAt", 0L);
        Map<String,Object> remote = expenseMap(300000);
        remote.put("reversedAt", null);
        assertTrue(ExpenseSubmittedContent.matches(local, remote));
    }

    @Test public void receiptComparisonIgnoresPathAndStorageBookkeepingButKeepsReceiptIdentity() {
        JsonArray oldRefs = refs("receipt.pdf", "old-path", "old-id", null);
        JsonArray newRefs = refs("receipt.pdf", "new-path", "new-id", 123L);
        assertTrue(ExpenseSubmittedContent.receiptRefsMatch(oldRefs, newRefs));
        assertFalse(ExpenseSubmittedContent.receiptRefsMatch(oldRefs, refs("other.pdf", "new-path", "new-id", 123L)));
    }

    private static JsonObject expense(long amount) {
        JsonObject row = new JsonObject();
        row.addProperty("categoryKey", "TRANSPORT_TO_BUYER"); row.addProperty("accountCode", "612");
        row.addProperty("payeeName", "Buyer transport"); row.addProperty("currency", "XOF");
        row.addProperty("incurredDate", "2026-12-30"); row.addProperty("dueDate", "2027-01-19");
        row.addProperty("description", "Transport"); row.addProperty("state", "SUBMITTED");
        row.addProperty("allocationKind", "NONE"); row.addProperty("recorderUid", "recorder");
        row.addProperty("recorderCapacity", "COMMERCIAL_DIRECTOR"); row.addProperty("amountTtc", amount);
        row.addProperty("amountHt", amount); row.addProperty("vatAmount", 0); row.addProperty("submittedAt", 1);
        row.addProperty("noReceiptDeclared", false); row.add("approvals", new JsonArray());
        row.add("allocationSplits", new JsonArray()); return row;
    }

    private static Map<String,Object> expenseMap(long amount) {
        JsonObject row = expense(amount);
        Map<String,Object> remote = new HashMap<>();
        for (Map.Entry<String,com.google.gson.JsonElement> entry : row.entrySet()) {
            if (entry.getValue().isJsonPrimitive()) {
                if (entry.getValue().getAsJsonPrimitive().isNumber()) remote.put(entry.getKey(), entry.getValue().getAsLong());
                else if (entry.getValue().getAsJsonPrimitive().isBoolean()) remote.put(entry.getKey(), entry.getValue().getAsBoolean());
                else remote.put(entry.getKey(), entry.getValue().getAsString());
            } else if (entry.getValue().isJsonArray()) remote.put(entry.getKey(), new java.util.ArrayList<>());
        }
        remote.remove("history");
        remote.remove("attachmentRefs");
        return remote;
    }

    private static JsonArray refs(String name,String path,String storageId,Long uploadedAt) {
        JsonArray refs=new JsonArray();JsonObject ref=new JsonObject();ref.addProperty("name",name);ref.addProperty("path",path);ref.addProperty("storageId",storageId);if(uploadedAt!=null)ref.addProperty("uploadedAt",uploadedAt);refs.add(ref);return refs;
    }
}
