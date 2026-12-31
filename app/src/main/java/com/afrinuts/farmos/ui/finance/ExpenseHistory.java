package com.afrinuts.farmos.ui.finance;

import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Map;

/** Append-only expense lifecycle events stored with the expense for sync and detail history. */
final class ExpenseHistory {
    private ExpenseHistory() {}

    static void append(ExpenseRecordEntity expense,String uid,String capacity,String type,String text,String reason,Map<String,String> changes,long at) {
        JsonArray history=parse(expense.historyJson);JsonObject event=new JsonObject();
        event.addProperty("id",java.util.UUID.randomUUID().toString());event.addProperty("type",type);
        event.addProperty("uid",uid==null?"":uid);event.addProperty("capacity",capacity==null?"":capacity);
        event.addProperty("at",at);event.addProperty("text",text==null?"":text);event.addProperty("reason",reason==null?"":reason);
        JsonObject fields=new JsonObject();if(changes!=null)for(Map.Entry<String,String> change:changes.entrySet())fields.addProperty(change.getKey(),change.getValue());event.add("changes",fields);
        history.add(event);expense.historyJson=history.toString();
    }
    static JsonArray parse(String json){try{JsonElement parsed=JsonParser.parseString(json==null?"[]":json);return parsed.isJsonArray()?parsed.getAsJsonArray():new JsonArray();}catch(Exception ignored){return new JsonArray();}}
}
