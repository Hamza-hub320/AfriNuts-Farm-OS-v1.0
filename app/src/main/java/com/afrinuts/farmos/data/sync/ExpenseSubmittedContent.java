package com.afrinuts.farmos.data.sync;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Map;

/** Compares submitted business content while leaving receipt-only metadata to its narrow update path. */
final class ExpenseSubmittedContent {
    private static final Gson GSON = new Gson();
    private static final String[] STRINGS={"categoryKey","accountCode","supplierId","payeeName","currency","incurredDate","dueDate","description","state","allocationKind","allocationLotRef","allocationBlockId","allocationProgramme","recorderUid","recorderCapacity","paymentMethod","paymentReference","paymentValueDate","capitalTreatment","rejectionReason","returnNote","autoApprovalRuleVersion","correctionOfId","reversalReason","reversedByUid"};
    private static final String[] NUMBERS={"amountTtc","amountHt","vatAmount","originalAmount","exchangeRate","submittedAt","reversedAt"};
    private static final String[] BOOLEANS={"payOnApproval","autoApproved","simulation"};
    private static final String[] ARRAYS={"approvals","allocationSplits"};

    private ExpenseSubmittedContent() {}

    static boolean matches(JsonObject local, Map<String,Object> remote) {
        return firstMismatch(local,remote).isEmpty();
    }

    /** Returns a field name only; never logs the personal or financial values. */
    static String firstMismatch(JsonObject local, Map<String,Object> remote) {
        for(String key:STRINGS){String expected=string(local.get(key));Object value=remote.get(key);String actual=value==null?"":String.valueOf(value);if(!expected.equals(actual))return key;}
        for(String key:NUMBERS){if(!local.has(key))continue;Object value=remote.get(key);long expected=local.get(key).getAsLong();if(value==null&&expected==0L)continue;if(!(value instanceof Number)||((Number)value).longValue()!=expected)return key;}
        for(String key:BOOLEANS){if(!local.has(key))continue;Object value=remote.get(key);if(!(value instanceof Boolean)||((Boolean)value).booleanValue()!=local.get(key).getAsBoolean())return key;}
        for(String key:ARRAYS){JsonElement expected=local.has(key)?array(local.get(key)):new JsonArray();JsonElement actual=array(remote.get(key));if(!expected.equals(actual))return key;}
        return "";
    }

    /** Receipt identity excludes local storage bookkeeping and path-version additions. */
    static boolean receiptRefsMatch(JsonArray local, JsonArray remote) {
        return cleanRefs(local).equals(cleanRefs(remote));
    }

    private static JsonArray cleanRefs(JsonArray refs) {
        JsonArray result=new JsonArray();if(refs==null)return result;
        for(JsonElement element:refs){
            if(!element.isJsonObject()){result.add(element.deepCopy());continue;}
            JsonObject ref=element.getAsJsonObject().deepCopy();
            ref.remove("localPath");ref.remove("path");ref.remove("storageId");ref.remove("uploadedAt");
            result.add(ref);
        }
        return result;
    }

    private static JsonElement array(Object value) {
        if(value==null)return new JsonArray();
        JsonElement parsed=value instanceof JsonElement?(JsonElement)value:GSON.toJsonTree(value);
        return parsed.isJsonArray()?parsed:new JsonArray();
    }
    private static String string(JsonElement element){return element==null||element.isJsonNull()?"":element.getAsString();}
}
