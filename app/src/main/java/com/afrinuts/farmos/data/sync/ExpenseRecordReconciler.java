package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.LinkedHashMap;
import java.util.Map;

/** Merges an authoritative later server lifecycle state without losing local receipt evidence. */
public final class ExpenseRecordReconciler {
    private ExpenseRecordReconciler() {}

    public static boolean serverAdvanced(ExpenseRecordEntity local, ExpenseRecordEntity remote) {
        if (local == null || remote == null || local.state.equals(remote.state)) return false;
        if ("SUBMITTED".equals(local.state) && "RETURNED".equals(remote.state)
                && local.submittedAt > remote.updatedAt && hasNewerResubmit(local.historyJson, remote.updatedAt)) return false;
        String from = local.state, to = remote.state;
        if ("DRAFT".equals(from)) return "SUBMITTED".equals(to) || "RETURNED".equals(to) || "REJECTED".equals(to) || "APPROVED".equals(to) || "PAID".equals(to) || "REVERSED".equals(to) || "DISCARDED".equals(to);
        if ("SUBMITTED".equals(from)) return "APPROVED".equals(to) || "PAID".equals(to) || "RETURNED".equals(to) || "REJECTED".equals(to) || "REVERSED".equals(to);
        if ("RETURNED".equals(from)) return "SUBMITTED".equals(to) || "REJECTED".equals(to) || "APPROVED".equals(to) || "PAID".equals(to) || "REVERSED".equals(to);
        if ("APPROVED".equals(from)) return "PAID".equals(to) || "REVERSED".equals(to);
        return "PAID".equals(from) && "REVERSED".equals(to);
    }

    private static boolean hasNewerResubmit(String historyJson,long timestamp){
        for(JsonElement item:array(historyJson)){if(!item.isJsonObject())continue;JsonObject row=item.getAsJsonObject();String type=ExpenseAttachmentPaths.string(row,"type");if(!"RESUBMITTED".equals(type))continue;try{if(row.has("at")&&row.get("at").getAsLong()>timestamp)return true;}catch(RuntimeException ignored){}}
        return false;
    }

    public static ExpenseRecordEntity adopt(ExpenseRecordEntity local, ExpenseRecordEntity remote) {
        ExpenseRecordEntity adopted = remote;
        adopted.historyJson = unionHistory(remote.historyJson, local.historyJson);
        adopted.attachmentRefsJson = mergeLocalPaths(remote.attachmentRefsJson, local.attachmentRefsJson, remote.farmId, remote.id);
        adopted.synced = remote.synced;
        return adopted;
    }

    private static String mergeLocalPaths(String serverJson, String localJson, long farmId, String expenseId) {
        JsonArray server = array(serverJson), local = array(localJson);
        for (JsonElement serverItem : server) {
            if (!serverItem.isJsonObject()) continue;
            JsonObject serverRef = serverItem.getAsJsonObject();
            String serverPath = ExpenseAttachmentPaths.forRef(farmId, expenseId, serverRef);
            for (JsonElement localItem : local) {
                if (!localItem.isJsonObject()) continue;
                JsonObject localRef = localItem.getAsJsonObject();
                String localPath = ExpenseAttachmentPaths.forRef(farmId, expenseId, localRef);
                String localFile = ExpenseAttachmentPaths.string(localRef, "localPath");
                if (!localFile.isEmpty() && !serverPath.isEmpty() && serverPath.equals(localPath)) {
                    serverRef.addProperty("localPath", localFile);
                    break;
                }
            }
        }
        return server.toString();
    }

    private static String unionHistory(String serverJson, String localJson) {
        JsonArray out = new JsonArray();
        Map<String, JsonObject> byId = new LinkedHashMap<>();
        for (JsonElement e : array(serverJson)) addHistory(out, byId, e);
        for (JsonElement e : array(localJson)) addHistory(out, byId, e);
        return out.toString();
    }

    private static void addHistory(JsonArray out, Map<String, JsonObject> byId, JsonElement element) {
        if (!element.isJsonObject()) return;
        JsonObject event = element.getAsJsonObject();
        String id = ExpenseAttachmentPaths.string(event, "id");
        if (id.isEmpty()) id = event.toString();
        if (!byId.containsKey(id)) { byId.put(id, event); out.add(event.deepCopy()); }
    }

    private static JsonArray array(String json) {
        try { JsonElement parsed = JsonParser.parseString(json == null ? "[]" : json); return parsed.isJsonArray() ? parsed.getAsJsonArray() : new JsonArray(); }
        catch (RuntimeException ignored) { return new JsonArray(); }
    }
}
