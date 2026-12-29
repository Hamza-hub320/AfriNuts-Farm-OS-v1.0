package com.afrinuts.farmos.utils;

import android.content.Context;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.FinanceRecordEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.google.gson.*;
import java.util.UUID;

/** App-only append path. The event and its sync queue entry commit together. */
public final class FinanceStore {
    private final AppDatabase db;
    private final SessionManager session;
    private final long farm;
    private final Context context;
    public FinanceStore(Context context,long farm) {
        this.context=context.getApplicationContext(); this.farm=farm;
        db=AppDatabase.getInstance(context); session=new SessionManager(context);
    }
    public static String collection(String kind) {
        switch(kind) {
            case "ACCOUNT": return "accounts";
            case "JOURNAL": return "journal_entries";
            case "RECEIPT": case "RECEIPT_REVERSAL": return "payment_receipts";
            case "WAIVER": return "gate_waivers";
            case "DELIVERY": case "DELIVERY_REVERSAL": return "sale_deliveries";
            case "INTAKE_PRICE_AUDIT": return "finance_settings_audit";
            default: return "finance_audit_events";
        }
    }
    public void append(String kind, JsonObject sale, JsonObject fields, String auditKind) {
        String capacity=AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());
        boolean receipt=kind.startsWith("RECEIPT"), delivery=kind.startsWith("DELIVERY");
        if (receipt && !AccessMap.canRecordReceipt(session.getUserRole(),session.getBusinessRoles()))
            throw new SecurityException("CFO or CEO required");
        if ("WAIVER".equals(kind) && !"CEO".equals(capacity)) throw new SecurityException("CEO required");
        if (delivery && !(AccessMap.canRecordReceipt(session.getUserRole(),session.getBusinessRoles())
                || ("COMMERCIAL_DIRECTOR".equals(capacity) && session.getUserUid().equals(FinanceState.str(sale,"createdBy")))))
            throw new SecurityException("Delivery access denied");
        if (!"DISPATCH_BLOCKED".equals(kind) && !AccessMap.canOpenFinance(session.getUserRole(),session.getBusinessRoles()))
            throw new SecurityException("Finance access denied");
        String saleId=FinanceState.str(sale,"offerId");
        if (saleId.isEmpty()) throw new IllegalArgumentException("Sale required");
        if("RECEIPT".equals(kind) && (FinanceDisplay.number(fields,"amountFcfa")<=0 ||
                FinanceState.str(fields,"bankReference").trim().isEmpty() || FinanceState.str(fields,"valueDate").isEmpty()))
            throw new IllegalArgumentException("Amount, bank reference and value date required");
        if(("WAIVER".equals(kind) || kind.endsWith("_REVERSAL")) && FinanceState.str(fields,"reason").trim().isEmpty())
            throw new IllegalArgumentException("A reason is required");
        if(delivery && FinanceDisplay.number(sale,"dispatchedAt")<=0)
            throw new IllegalArgumentException("Dispatch must be confirmed first");
        if("DELIVERY".equals(kind) && (FinanceState.str(fields,"evidenceNote").trim().isEmpty() ||
                FinanceState.str(fields,"evidenceType").isEmpty() || FinanceState.str(fields,"deliveryDate").isEmpty()))
            throw new IllegalArgumentException("Delivery evidence required");
        JsonObject event=fields.deepCopy();
        event.addProperty("id",UUID.randomUUID().toString());
        event.addProperty("kind",kind); event.addProperty("saleId",saleId);
        event.addProperty("buyerId",FinanceState.str(sale,"buyerId"));
        event.addProperty("actorUid",session.getUserUid()); event.addProperty("actorName",session.getUserName());
        event.addProperty("capacity",capacity.isEmpty()?session.getUserRole().name():capacity);
        event.addProperty("createdAt",System.currentTimeMillis());
        event.addProperty("isSimulation",sale.has("isSimulation") && sale.get("isSimulation").getAsBoolean());
        JsonObject audit=event.deepCopy();
        audit.addProperty("id",UUID.randomUUID().toString()); audit.addProperty("kind",auditKind);
        audit.addProperty("sourceId",FinanceState.str(event,"id"));
        JsonObject alert=audit.deepCopy();
        boolean reversedAfterDispatch="RECEIPT_REVERSAL".equals(kind) && FinanceDisplay.number(sale,"dispatchedAt")>0
            && FinanceDisplay.number(sale,"received")-FinanceDisplay.number(fields,"reversedAmountFcfa") < FinanceDisplay.number(sale,"expectedUpfront");
        alert.addProperty("id",UUID.randomUUID().toString()); alert.addProperty("kind","RECEIPT_REVERSED_AFTER_DISPATCH");
        db.runInTransaction(()->{ persist(event,false); persist(audit,true); if(reversedAfterDispatch) persist(alert,true); });
        SyncManager.getInstance(context).triggerAutoSync();
    }
    public void audit(String kind,JsonObject sale,JsonObject fields) {
        JsonObject e=fields.deepCopy();
        e.addProperty("id",UUID.randomUUID().toString()); e.addProperty("kind",kind);
        e.addProperty("saleId",FinanceState.str(sale,"offerId"));
        if (!"DISPATCH_BLOCKED".equals(kind)) e.addProperty("buyerId",FinanceState.str(sale,"buyerId"));
        e.addProperty("actorUid",session.getUserUid()); e.addProperty("actorName",session.getUserName());
        e.addProperty("capacity",session.getUserRole().name()); e.addProperty("createdAt",System.currentTimeMillis());
        e.addProperty("isSimulation",sale.has("isSimulation") && sale.get("isSimulation").getAsBoolean());
        db.runInTransaction(()->persist(e,true));
        SyncManager.getInstance(context).triggerAutoSync();
    }
    private void persist(JsonObject payload,boolean audit) {
        FinanceRecordEntity row=new FinanceRecordEntity();
        row.id=FinanceState.str(payload,"id"); row.farmId=farm;
        row.saleId=FinanceState.str(payload,"saleId");
        row.kind=audit?"AUDIT":FinanceState.str(payload,"kind"); row.payloadJson=payload.toString();
        db.financeRecordDao().append(row);
        db.syncDao().insert(new SyncEntity("finance_record",row.id,String.valueOf(farm),SyncEntity.SyncAction.CREATE));
    }
    public void cache(JsonObject response) {
        FinanceRecordEntity row=new FinanceRecordEntity(); row.id="cache:"+farm+":"+session.getUserUid()+":"+AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());
        row.farmId=farm; row.kind="CACHE"; row.payloadJson=response.toString(); row.synced=true;
        db.financeRecordDao().cache(row);
    }
    public JsonObject cached() {
        FinanceRecordEntity row=db.financeRecordDao().get("cache:"+farm+":"+session.getUserUid()+":"+AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles()));
        return row==null?new JsonObject():JsonParser.parseString(row.payloadJson).getAsJsonObject();
    }
    public JsonObject withLocal(JsonObject response) {
        JsonArray sales=response.has("sales")?response.getAsJsonArray("sales"):new JsonArray();
        JsonArray audit=response.has("audit")?response.getAsJsonArray("audit"):new JsonArray();
        boolean chief=AccessMap.canRecordReceipt(session.getUserRole(),session.getBusinessRoles());
        java.util.Map<String,JsonObject> bySale=new java.util.HashMap<>();
        java.util.Set<String> auditIds=new java.util.HashSet<>();
        for(JsonElement a:audit) auditIds.add(FinanceState.str(a.getAsJsonObject(),"id"));
        for(JsonElement item:sales) bySale.put(FinanceState.str(item.getAsJsonObject(),"offerId"),item.getAsJsonObject());
        for(FinanceRecordEntity row:db.financeRecordDao().events(farm)) {
            JsonObject sale=bySale.get(row.saleId);
            if(sale==null) continue;
            JsonObject e=JsonParser.parseString(row.payloadJson).getAsJsonObject();
            if ("AUDIT".equals(row.kind)) {
                if(chief && auditIds.add(row.id)) audit.add(e);
                continue;
            }
            // A commercial viewer receives only the status fields for their own sale.
            if(!chief && !java.util.Objects.equals(session.getUserUid(),FinanceState.str(sale,"createdBy"))) continue;
            JsonArray events=FinanceDisplay.array(sale,"events");
            boolean present=false;
            for(JsonElement existing:events) if(row.id.equals(FinanceState.str(existing.getAsJsonObject(),"id"))) present=true;
            if(!present) {
                if(!chief) {
                    JsonObject safe=new JsonObject();
                    for(String k:new String[]{"id","kind","amountFcfa","reversesId","deliveryDate"})
                        if(e.has(k)) safe.add(k,e.get(k));
                    e=safe;
                }
                events.add(e);
            }
            sale.add("events",events);
        }
        response.add("audit",audit);
        for(JsonElement item:sales) FinanceDisplay.derive(item.getAsJsonObject());
        return response;
    }
}
