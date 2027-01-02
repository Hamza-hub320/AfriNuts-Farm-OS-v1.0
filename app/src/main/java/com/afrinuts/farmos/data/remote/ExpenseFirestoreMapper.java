package com.afrinuts.farmos.data.remote;

import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Maps the current finance expense collections into their Room cache entities. */
public final class ExpenseFirestoreMapper {
    private static final Gson GSON = new Gson();
    private ExpenseFirestoreMapper() {}

    public static ExpenseRecordEntity record(DocumentSnapshot doc, long farmFallback) {
        Map<String,Object> d = doc.getData();
        if (d == null) return null;
        ExpenseRecordEntity e = new ExpenseRecordEntity();
        e.id = string(d,"id",doc.getId()); e.farmId = number(d,"farmId",farmFallback);
        e.reference = string(d,"reference",""); e.categoryKey = string(d,"categoryKey",""); e.accountCode = string(d,"accountCode","");
        e.supplierId = string(d,"supplierId",""); e.payeeName = string(d,"payeeName",""); e.amountHt = number(d,"amountHt",0); e.vatAmount = number(d,"vatAmount",0); e.amountTtc = number(d,"amountTtc",0);
        e.capitalTreatment = string(d,"capitalTreatment","EXPENSE"); e.currency = string(d,"currency","XOF"); e.originalAmount = number(d,"originalAmount",0); e.exchangeRateMicros = number(d,"exchangeRate",0);
        e.incurredDate = string(d,"incurredDate",""); e.dueDate = string(d,"dueDate",""); e.description = string(d,"description",""); e.attachmentRefsJson = jsonArrayWithoutLocalPaths(d.get("attachmentRefs"));
        e.noReceiptDeclared = bool(d,"noReceiptDeclared",false); e.payOnApproval = bool(d,"payOnApproval",false); e.paymentMethod = string(d,"paymentMethod","BANK"); e.paymentReference = string(d,"paymentReference",""); e.paymentValueDate = string(d,"paymentValueDate","");
        e.allocationKind = string(d,"allocationKind","NONE"); e.allocationLotRef = string(d,"allocationLotRef",""); e.allocationBlockId = string(d,"allocationBlockId",""); e.allocationProgramme = string(d,"allocationProgramme",""); e.allocationSplitsJson = jsonArray(d.get("allocationSplits"));
        e.state = string(d,"state","DRAFT"); e.recorderUid = string(d,"recorderUid",""); e.recorderCapacity = string(d,"recorderCapacity",""); e.submittedAt = number(d,"submittedAt",0); e.approvalsJson = jsonArray(d.get("approvals"));
        e.autoApproved = bool(d,"autoApproved",false); e.autoApprovalRuleVersion=string(d,"autoApprovalRuleVersion",""); e.autoReviewReviewedAt = number(d,"autoReviewReviewedAt",0); e.autoReviewReviewedBy = string(d,"autoReviewReviewedBy","");
        e.rejectionReason = string(d,"rejectionReason",""); e.returnNote = string(d,"returnNote",""); e.journalEntryId = string(d,"journalEntryId",""); e.reversalOfId = string(d,"reversalOfId",""); e.reversedById = string(d,"reversedById",""); e.correctionOfId=string(d,"correctionOfId","");e.historyJson=jsonArray(d.get("history"));e.reversalReason=string(d,"reversalReason","");e.reversedByUid=string(d,"reversedByUid","");e.reversedAt=number(d,"reversedAt",0);
        e.simulation = bool(d,"simulation",false); e.recurringTemplateId = string(d,"recurringTemplateId",""); e.capitalAssetId = string(d,"capitalAssetId",""); e.createdAt = number(d,"createdAt",0); e.updatedAt = number(d,"updatedAt",0);
        boolean hasReceiptRefs=!"[]".equals(e.attachmentRefsJson)&&!e.attachmentRefsJson.trim().isEmpty();
        e.synced = !hasReceiptRefs || com.afrinuts.farmos.data.sync.ExpenseReceiptStatus.allUploaded(e.attachmentRefsJson);
        return e;
    }

    public static ExpensePaymentEntity payment(DocumentSnapshot doc, long farmFallback) {
        Map<String,Object> d = doc.getData(); if (d == null) return null;
        ExpensePaymentEntity e = new ExpensePaymentEntity();
        e.id=string(d,"id",doc.getId()); e.farmId=number(d,"farmId",farmFallback); e.expenseId=string(d,"expenseId",""); e.expenseRecorderUid=string(d,"expenseRecorderUid",""); e.supplierId=string(d,"supplierId",""); e.payeeName=string(d,"payeeName","");
        e.kind=string(d,"kind","EXPENSE_PAYMENT"); e.amount=number(d,"amount",0); e.method=string(d,"method","BANK"); e.accountCode=string(d,"accountCode","521"); e.reference=string(d,"reference",""); e.valueDate=string(d,"valueDate","");
        e.attachmentRefsJson=jsonArrayWithoutLocalPaths(d.get("attachmentRefs")); e.recordedByUid=string(d,"recordedByUid",""); e.recordedByCapacity=string(d,"recordedByCapacity",""); e.journalEntryId=string(d,"journalEntryId",""); e.reversalOfId=string(d,"reversalOfId",""); e.simulation=bool(d,"simulation",false); e.createdAt=number(d,"createdAt",0); e.updatedAt=number(d,"updatedAt",0); e.synced=true;
        return e;
    }

    public static ExpenseCategoryEntity category(DocumentSnapshot doc, long farmFallback) {
        Map<String,Object> d=doc.getData(); if(d==null)return null;
        ExpenseCategoryEntity e=new ExpenseCategoryEntity();e.key=string(d,"key",doc.getId());e.farmId=number(d,"farmId",farmFallback);e.name=string(d,"name","");e.accountCode=string(d,"accountCode","");
        e.evidenceRequired=bool(d,"evidenceRequired",false);e.lotAllocatable=bool(d,"lotAllocatable",false);e.autoApprovalEnabled=bool(d,"autoApprovalEnabled",true);e.active=bool(d,"active",true);e.sortOrder=(int)number(d,"sortOrder",0);e.recorderScopesJson=jsonArray(d.get("recorderScopes"));e.travelRatesJson=d.get("travelRates") instanceof Map?GSON.toJson(d.get("travelRates")):"{}";e.hasPostedExpenses=bool(d,"hasPostedExpenses",false);return e;
    }

    private static String string(Map<String,Object> d,String key,String fallback){Object value=d.get(key);return value instanceof String?(String)value:fallback;}
    private static long number(Map<String,Object> d,String key,long fallback){Object value=d.get(key);return value instanceof Number?((Number)value).longValue():fallback;}
    private static boolean bool(Map<String,Object> d,String key,boolean fallback){Object value=d.get(key);return value instanceof Boolean?(Boolean)value:fallback;}
    private static String jsonArray(Object value){return value instanceof List?GSON.toJson(value):new JsonArray().toString();}
    private static String jsonArrayWithoutLocalPaths(Object value){
        JsonArray out=new JsonArray();if(!(value instanceof List))return out.toString();
        for(Object row:(List<?>)value){if(row instanceof Map){JsonObject clean=new JsonObject();for(Map.Entry<?,?> entry:((Map<?,?>)row).entrySet())if(entry.getKey() instanceof String&&!("localPath".equals(entry.getKey())))clean.add((String)entry.getKey(),GSON.toJsonTree(entry.getValue()));out.add(clean);}else out.add(GSON.toJsonTree(row));}
        return out.toString();
    }
}
