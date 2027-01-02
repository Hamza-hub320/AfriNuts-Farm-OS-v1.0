package com.afrinuts.farmos.ui.finance;

import android.content.Context;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.AccountingCore;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.FirebaseFirestore;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Server-checked approval, central reference allocation and idempotent ledger posting. */
final class ExpenseLifecycle {
    interface Result { void done(String message); }
    private ExpenseLifecycle(){}
    static void attachReceipt(Context context,ExpenseRecordEntity row,java.io.File file,String name,Result callback){
        SessionManager session=new SessionManager(context);if(!session.getUserUid().equals(row.recorderUid)){callback.done("Only the recorder can attach or replace this receipt.");return;}
        new Thread(()->{try{if(!java.util.Arrays.asList("DRAFT","SUBMITTED","RETURNED").contains(row.state))throw new IllegalStateException("A receipt can be attached only while the expense is draft, waiting, or returned.");
            com.google.gson.JsonArray refs=ExpenseHistory.parse(row.attachmentRefsJson);long at=System.currentTimeMillis();for(com.google.gson.JsonElement item:refs)if(item.isJsonObject()&&!item.getAsJsonObject().has("supersededAt"))item.getAsJsonObject().addProperty("supersededAt",at);com.google.gson.JsonObject ref=new com.google.gson.JsonObject();ref.addProperty("localPath",file.getAbsolutePath());ref.addProperty("name",name);ref.addProperty("storageId",java.util.UUID.randomUUID().toString());refs.add(ref);row.attachmentRefsJson=refs.toString();row.noReceiptDeclared=false;ExpenseHistory.append(row,session.getUserUid(),com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles()),"RECEIPT_ATTACHED",refs.size()>1?"Receipt replaced":"Receipt attached", "",java.util.Collections.singletonMap("receipt",name),at);row.updatedAt=at;AppDatabase db=AppDatabase.getInstance(context);db.expenseRecordDao().save(row);queue(context,row.farmId,row);retryReceipt(context,row,categoryDisplayName(db,row),callback);
        }catch(Exception error){callback.done(error.getMessage()==null?"Could not attach the receipt.":error.getMessage());}},"expense-receipt-attach").start();
    }
    static void retryReceipt(Context context,ExpenseRecordEntity row,String displayName,Result callback){
        SessionManager session=new SessionManager(context);if(!session.getUserUid().equals(row.recorderUid)){callback.done("Only the recorder can retry this receipt upload.");return;}
        com.afrinuts.farmos.data.sync.SyncManager.getInstance(context).retryExpenseRecord(row.id);
        new Thread(()->{AppDatabase db=AppDatabase.getInstance(context);String name=displayName==null||displayName.trim().isEmpty()?"This expense":displayName.trim();for(int attempt=0;attempt<36;attempt++){try{Thread.sleep(1000);}catch(InterruptedException ignored){Thread.currentThread().interrupt();callback.done(name+": receipt retry stopped before verification.");return;}
                for(com.afrinuts.farmos.data.local.entity.SyncEntity queued:db.syncDao().getByStringEntity("expense_record",row.id)){
                    if(queued.getStatus()==com.afrinuts.farmos.data.local.entity.SyncEntity.SyncStatus.FAILED){String message=com.afrinuts.farmos.data.sync.ExpenseReceiptFailures.userMessage(queued.getErrorMessage(),name);callback.done(com.afrinuts.farmos.data.sync.ExpenseReceiptFailures.shouldShowFailureToast(context,row.id,queued.getErrorMessage())?message:"");return;}
                    if(queued.getStatus()==com.afrinuts.farmos.data.local.entity.SyncEntity.SyncStatus.PENDING&&queued.getErrorMessage()!=null&&!queued.getErrorMessage().isEmpty()){
                        String message=com.afrinuts.farmos.data.sync.ExpenseReceiptFailures.userMessage(queued.getErrorMessage(),name);callback.done(com.afrinuts.farmos.data.sync.ExpenseReceiptFailures.shouldShowFailureToast(context,row.id,queued.getErrorMessage())?message:"");return;
                    }
                }
                ExpenseRecordEntity current=db.expenseRecordDao().get(row.farmId,row.id);if(current!=null&&(com.afrinuts.farmos.data.sync.ExpenseReceiptStatus.allUploaded(current.attachmentRefsJson)||com.afrinuts.farmos.data.sync.ExpenseAttachmentVerifier.allUploaded(context,row.farmId,current))){long at=System.currentTimeMillis();ExpenseHistory.append(current,session.getUserUid(),com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles()),"RECEIPT_UPLOADED","Receipt upload verified", "",null,at);current.updatedAt=at;db.expenseRecordDao().save(current);queue(context,current.farmId,current);callback.done(name+": receipt uploaded and verified. A chief can approve it now.");return;}}
            if(!com.afrinuts.farmos.utils.NetworkUtils.isConnected(context))callback.done(name+": the receipt upload could not reach the server. Check the connection and retry.");
            else callback.done(name+": the receipt upload did not finish. Retry or attach the receipt again.");
        },"expense-receipt-verify").start();
    }

    private static String categoryDisplayName(AppDatabase db,ExpenseRecordEntity row){
        com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity category=db.expenseCategoryDao().get(row.farmId,row.categoryKey);
        return ExpensePolicy.label(row.categoryKey,category);
    }
    static void submit(Context context,long farm,ExpenseRecordEntity row,boolean automatic,Result callback){
        SessionManager session=new SessionManager(context);AppDatabase db=AppDatabase.getInstance(context);
        new Thread(()->{
            try {
                String error=ExpensePolicy.submitError(row.amountTtc,!"[]".equals(row.attachmentRefsJson),row.noReceiptDeclared,row.categoryKey,Boolean.toString(!row.supplierId.isEmpty()),row.description,ExpensePolicy.settings(context,farm));
                ExpenseCategoryEntity submittedCategory=db.expenseCategoryDao().get(farm,row.categoryKey);
                boolean recurringEvidence=!row.recurringTemplateId.isEmpty()&&row.autoApprovalRuleVersion.contains("|e=1");
                if(error.isEmpty()&&((submittedCategory!=null&&submittedCategory.evidenceRequired)||recurringEvidence)&&(row.attachmentRefsJson==null||row.attachmentRefsJson.trim().isEmpty()||"[]".equals(row.attachmentRefsJson)))error="Attach the required evidence for this category or recurring template.";
                if(!error.isEmpty())throw new IllegalArgumentException(error);
                boolean resubmitted="RETURNED".equals(row.state);long previousSubmit=row.submittedAt;row.state="SUBMITTED";row.submittedAt=System.currentTimeMillis();row.updatedAt=row.submittedAt;
                if(resubmitted)row.approvalsJson="[]";
                boolean hasReceipt=row.attachmentRefsJson!=null&&!row.attachmentRefsJson.trim().isEmpty()&&!("[]".equals(row.attachmentRefsJson));
                String category=row.categoryKey==null?"":row.categoryKey.toUpperCase(java.util.Locale.ROOT);
                ExpensePolicy.Settings policy=ExpensePolicy.settings(context,farm);
                String recurringSnapshot="";if(!row.recurringTemplateId.isEmpty()){String old=row.autoApprovalRuleVersion==null?"":row.autoApprovalRuleVersion;for(String part:old.split("\\|"))if(part.startsWith("|e=")||part.startsWith("e=")||part.startsWith("rg=")||part.startsWith("rn="))recurringSnapshot+="|"+part;}
                row.autoApprovalRuleVersion=policy.snapshot()+((submittedCategory==null||submittedCategory.autoApprovalEnabled)&&!"OTHER".equalsIgnoreCase(row.categoryKey)?"|ca=1":"|ca=0")+recurringSnapshot;
                ExpenseHistory.append(row,session.getUserUid(),com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles()),resubmitted?"RESUBMITTED":"SUBMITTED",resubmitted?"Expense resubmitted":"Expense submitted","",resubmitted?java.util.Collections.singletonMap("previous submission",String.valueOf(previousSubmit)):null,row.submittedAt);
                AppDatabase.getInstance(context).expenseRecordDao().save(row);queue(context,farm,row);
                callback.done("Submitted for approval.");
            }catch(Exception e){callback.done(e.getMessage()==null?"Could not submit expense.":e.getMessage());}
        }).start();
    }

    static void reverse(Context context,long farm,ExpenseRecordEntity row,String reason,Result callback){
        SessionManager session=new SessionManager(context);String uid=session.getUserUid();String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());
        if(!"CEO".equals(capacity)&&!"CFO".equals(capacity)){callback.done("Only a chief can reverse an expense.");return;}
        if(uid.equals(row.recorderUid)){callback.done("You recorded this expense — the other chief must reverse it.");return;}
        if(reason==null||reason.trim().isEmpty()){callback.done("Enter a reason before reversing this expense.");return;}
        new Thread(()->{try{
            Map<String,Object> request=new java.util.HashMap<>();request.put("farmId",String.valueOf(farm));request.put("expenseId",row.id);request.put("reason",reason.trim());
            Tasks.await(com.google.firebase.functions.FirebaseFunctions.getInstance().getHttpsCallable("reverseExpense").call(request),60,TimeUnit.SECONDS);
            com.google.firebase.firestore.DocumentReference ref=FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm)).collection("expense_records").document(row.id);
            com.google.firebase.firestore.DocumentSnapshot reversedSnap=Tasks.await(ref.get(com.google.firebase.firestore.Source.SERVER),30,TimeUnit.SECONDS);
            AppDatabase db=AppDatabase.getInstance(context);ExpenseRecordEntity current=db.expenseRecordDao().get(farm,row.id);if(current==null)current=row;current.state="REVERSED";current.reversalReason=reason.trim();current.reversedByUid=uid;current.reversedAt=reversedSnap.getLong("reversedAt")==null?System.currentTimeMillis():reversedSnap.getLong("reversedAt");current.updatedAt=current.reversedAt;if(reversedSnap.get("history")!=null)current.historyJson=new com.google.gson.Gson().toJson(reversedSnap.get("history"));
            db.expenseRecordDao().save(current);new AccountingCore(context,farm).loadRemote();queue(context,farm,current);callback.done("Expense reversed. Its original and mirror journal entries remain visible; record the corrected expense separately.");
        }catch(Exception error){callback.done(friendlyFailure(error));}} ,"expense-reversal").start();
    }
    static void approve(Context context,long farm,ExpenseRecordEntity row,Result callback){
        SessionManager session=new SessionManager(context);
        if(session.getUserUid().equals(row.recorderUid)){callback.done("You recorded this expense — the other chief approves it.");return;}
        new Thread(()->{try{approveOnServer(context,farm,row,session);callback.done("Approval recorded.");}catch(Exception e){callback.done(e.getMessage()==null?"Could not approve expense.":e.getMessage());}}).start();
    }

    static void markAutoReviewed(Context context,long farm,ExpenseRecordEntity row,Result callback){
        SessionManager session=new SessionManager(context);String uid=session.getUserUid();
        if(uid.equals(row.recorderUid)){callback.done("Your own expense cannot be reviewed by you.");return;}
        String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());if(!"CEO".equals(capacity)&&!"CFO".equals(capacity)){callback.done("Only a chief can review auto-approved expenses.");return;}
        new Thread(()->{try{
            long at=System.currentTimeMillis();com.google.firebase.firestore.DocumentReference ref=FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm)).collection("expense_records").document(row.id);
            Tasks.await(FirebaseFirestore.getInstance().runTransaction(tx->{com.google.firebase.firestore.DocumentSnapshot snapshot=tx.get(ref);if(!snapshot.exists())throw new IllegalStateException("This expense has not synced yet. Retry after sync finishes.");if(!snapshot.getBoolean("autoApproved")||snapshot.getLong("autoReviewReviewedAt")!=null&&snapshot.getLong("autoReviewReviewedAt")>0)throw new IllegalStateException("This expense no longer needs auto-approval review.");if(uid.equals(snapshot.getString("recorderUid")))throw new SecurityException("You recorded this expense — the other chief reviews it.");Map<String,Object> update=new java.util.HashMap<>();update.put("autoReviewReviewedAt",at);update.put("autoReviewReviewedBy",uid);update.put("updatedAt",at);tx.update(ref,update);return true;}),30,TimeUnit.SECONDS);
            ExpenseRecordEntity local=AppDatabase.getInstance(context).expenseRecordDao().get(farm,row.id);if(local==null)local=row;local.autoReviewReviewedAt=at;local.autoReviewReviewedBy=uid;local.updatedAt=at;AppDatabase.getInstance(context).expenseRecordDao().save(local);queue(context,farm,local);callback.done("Auto-approved expenses marked reviewed.");
        }catch(Exception error){callback.done(friendlyFailure(error));}},"expense-auto-review").start();
    }

    static void returnOrReject(Context context,long farm,ExpenseRecordEntity row,String note,boolean reject,Result callback){
        SessionManager session=new SessionManager(context);
        String reason=note==null?"":note.trim();
        if(reason.isEmpty()){callback.done(reject?"Enter a reason before rejecting this expense.":"Enter a note before returning this expense.");return;}
        String currentCapacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());
        if(!"CEO".equals(currentCapacity)&&!"CFO".equals(currentCapacity)){callback.done("Only a chief can return or reject an expense.");return;}
        if(session.getUserUid().equals(row.recorderUid)){callback.done("You recorded this expense — the other chief must decide.");return;}
        new Thread(()->{
            try{
                long at=System.currentTimeMillis();String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());
                com.google.firebase.firestore.DocumentReference ref=FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm)).collection("expense_records").document(row.id);
                Map<String,Object> result=Tasks.await(FirebaseFirestore.getInstance().runTransaction(tx->{
                    com.google.firebase.firestore.DocumentSnapshot snap=tx.get(ref);
                    if(!snap.exists())throw new IllegalStateException("This expense has not synced yet. Retry after sync finishes.");
                    if(!"SUBMITTED".equals(snap.getString("state")))throw new IllegalStateException("This expense is no longer waiting for a chief.");
                    if(session.getUserUid().equals(snap.getString("recorderUid")))throw new SecurityException("You recorded this expense — the other chief must decide.");
                    List<Map<String,Object>> actions=(List<Map<String,Object>>)snap.get("approvals");actions=actions==null?new ArrayList<>():new ArrayList<>(actions);
                    Map<String,Object> event=new java.util.HashMap<>();event.put("uid",session.getUserUid());event.put("capacity",capacity);event.put("at",at);event.put("action",reject?"REJECTED":"RETURNED");event.put("note",reason);actions.add(event);
                    List<Map<String,Object>> history=(List<Map<String,Object>>)snap.get("history");history=history==null?new ArrayList<>():new ArrayList<>(history);Map<String,Object> audit=new java.util.HashMap<>();audit.put("id",java.util.UUID.randomUUID().toString());audit.put("type",reject?"REJECTED":"RETURNED");audit.put("uid",session.getUserUid());audit.put("capacity",capacity);audit.put("at",at);audit.put("text",reject?"Expense rejected":"Expense returned");audit.put("reason",reason);audit.put("changes",java.util.Collections.emptyMap());history.add(audit);
                    Map<String,Object> update=new java.util.HashMap<>();update.put("state",reject?"REJECTED":"RETURNED");update.put("approvals",actions);update.put("history",history);update.put("updatedAt",at);update.put(reject?"rejectionReason":"returnNote",reason);tx.update(ref,update);return update;
                }),30,TimeUnit.SECONDS);
                row.state=reject?"REJECTED":"RETURNED";row.approvalsJson=new com.google.gson.Gson().toJson(result.get("approvals"));row.updatedAt=at;
                if(reject)row.rejectionReason=reason;else row.returnNote=reason;
                row.historyJson=new com.google.gson.Gson().toJson(result.get("history"));
                AppDatabase db=AppDatabase.getInstance(context);db.expenseRecordDao().save(row);queue(context,farm,row);
                callback.done(reject?"Expense rejected. The reason is visible to its recorder.":"Expense returned. The note is visible to its recorder.");
            }catch(Exception error){callback.done(friendlyFailure(error));}
        },"expense-return-reject").start();
    }

    static void discard(Context context,long farm,ExpenseRecordEntity row,String reason,Result callback){
        SessionManager session=new SessionManager(context);String uid=session.getUserUid();
        String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());
        boolean chief="CEO".equals(capacity)||"CFO".equals(capacity);
        if(!uid.equals(row.recorderUid)&&!chief){callback.done("Only the recorder or a chief can discard this draft.");return;}
        if(reason==null||reason.trim().isEmpty()){callback.done("Enter a reason before discarding this draft.");return;}
        if(!row.synced||!"DRAFT".equals(row.state)||row.submittedAt!=0||!ExpenseHistory.parse(row.approvalsJson).isEmpty()||row.journalEntryId!=null&&!row.journalEntryId.trim().isEmpty()){
            callback.done("This draft could not be discarded — it may have been submitted. Nothing was changed.");return;
        }
        final String trimmedReason=reason.trim();
        if(!com.afrinuts.farmos.utils.NetworkUtils.isConnected(context)){
            long at=System.currentTimeMillis();
            ExpenseHistory.append(row,uid,capacity,"DISCARDED","Draft discarded",trimmedReason,java.util.Collections.emptyMap(),at);
            row.state="DISCARDED";row.updatedAt=at;
            AppDatabase db=AppDatabase.getInstance(context);db.expenseRecordDao().save(row);queue(context,farm,row);
            callback.done("Draft discard queued — waiting for server confirmation.");return;
        }
        new Thread(()->{try{
            FirebaseFirestore fs=FirebaseFirestore.getInstance();
            com.google.firebase.firestore.DocumentReference ref=fs.collection("farms").document(String.valueOf(farm)).collection("expense_records").document(row.id);
            long at=System.currentTimeMillis();
            Tasks.await(fs.runTransaction(tx->{
                com.google.firebase.firestore.DocumentSnapshot snapshot=tx.get(ref);
                if(!snapshot.exists()||!"DRAFT".equals(snapshot.getString("state"))
                        ||snapshot.getLong("submittedAt")==null||snapshot.getLong("submittedAt")!=0
                        ||snapshot.get("approvals")==null||!((List<?>)snapshot.get("approvals")).isEmpty()
                        ||snapshot.getString("journalEntryId")==null||!snapshot.getString("journalEntryId").trim().isEmpty())
                    throw new IllegalStateException("This draft could not be discarded — it may have been submitted. Nothing was changed.");
                if(!uid.equals(snapshot.getString("recorderUid"))&&!chief)
                    throw new SecurityException("Only the recorder or a chief can discard this draft.");
                List<Map<String,Object>> history=new ArrayList<>();Object oldHistory=snapshot.get("history");
                if(oldHistory instanceof List)for(Object item:(List<?>)oldHistory)if(item instanceof Map)history.add(new java.util.HashMap<>((Map<String,Object>)item));
                Map<String,Object> event=new java.util.HashMap<>();event.put("id",java.util.UUID.randomUUID().toString());event.put("type","DISCARDED");event.put("uid",uid);event.put("capacity",capacity);event.put("at",at);event.put("text","Draft discarded");event.put("reason",trimmedReason);event.put("changes",java.util.Collections.emptyMap());history.add(event);
                Map<String,Object> update=new java.util.HashMap<>();update.put("state","DISCARDED");update.put("updatedAt",at);update.put("history",history);tx.update(ref,update);return true;
            }),30,TimeUnit.SECONDS);
            com.google.firebase.firestore.DocumentSnapshot server=Tasks.await(ref.get(com.google.firebase.firestore.Source.SERVER),30,TimeUnit.SECONDS);
            if(!server.exists()||!"DISCARDED".equals(server.getString("state")))throw new IllegalStateException("The server did not confirm the discarded state.");
            AppDatabase db=AppDatabase.getInstance(context);ExpenseRecordEntity current=db.expenseRecordDao().get(farm,row.id);if(current==null)current=row;
            ExpenseRecordEntity remote=com.afrinuts.farmos.data.remote.ExpenseFirestoreMapper.record(server,farm);
            current.state=remote.state;current.updatedAt=remote.updatedAt;current.historyJson=remote.historyJson;current.synced=true;db.expenseRecordDao().save(current);
            row.state=remote.state;row.updatedAt=remote.updatedAt;row.historyJson=remote.historyJson;row.synced=true;
            for(SyncEntity queued:db.syncDao().getByStringEntity("expense_record",row.id))if(queued.getStatus()!=SyncEntity.SyncStatus.COMPLETED){queued.setStatus(SyncEntity.SyncStatus.COMPLETED);queued.setErrorMessage(null);db.syncDao().update(queued);}
            db.syncDao().deleteCompletedByStringId("expense_record",row.id);
            callback.done("Draft discarded. Its record and reason remain in History.");
        }catch(Exception error){String message=error.getMessage()==null?"":error.getMessage();if(message.contains("PERMISSION_DENIED")||message.contains("permission-denied"))message="This draft could not be discarded — it may have been submitted. Nothing was changed.";if(!message.startsWith("This draft could not be discarded")&&!message.startsWith("Only the recorder"))message="This draft could not be discarded — it may have been submitted. Nothing was changed.";callback.done(message);}},"expense-discard").start();
    }

    static void withdraw(Context context,long farm,ExpenseRecordEntity row,Result callback){
        SessionManager session=new SessionManager(context);String uid=session.getUserUid();
        if(!uid.equals(row.recorderUid)){callback.done("Only the recorder can withdraw this expense.");return;}
        if(!"SUBMITTED".equals(row.state)||row.autoApproved||row.journalEntryId!=null&&!row.journalEntryId.trim().isEmpty()||!ExpenseHistory.parse(row.approvalsJson).isEmpty()){
            callback.done("This expense can no longer be withdrawn — a chief has already acted on it.");return;
        }
        if(!com.afrinuts.farmos.utils.NetworkUtils.isConnected(context)){
            AppDatabase.getInstance(context).syncDao().insert(new SyncEntity("expense_withdraw",row.id,String.valueOf(farm),SyncEntity.SyncAction.UPDATE));
            SyncManager.getInstance(context).triggerAutoSync();
            callback.done("Expense withdrawal queued — it will return to Drafts after the server confirms it.");return;
        }
        new Thread(()->{try{
            String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());long at=System.currentTimeMillis();FirebaseFirestore fs=FirebaseFirestore.getInstance();
            com.google.firebase.firestore.DocumentReference ref=fs.collection("farms").document(String.valueOf(farm)).collection("expense_records").document(row.id);
            Map<String,Object> result=Tasks.await(fs.runTransaction(tx->{
                com.google.firebase.firestore.DocumentSnapshot snap=tx.get(ref);
                if(!snap.exists()||!"SUBMITTED".equals(snap.getString("state"))||!uid.equals(snap.getString("recorderUid"))||Boolean.TRUE.equals(snap.getBoolean("autoApproved"))||snap.getString("journalEntryId")!=null&&!snap.getString("journalEntryId").trim().isEmpty())throw new IllegalStateException("This expense can no longer be withdrawn — a chief has already acted on it.");
                List<Map<String,Object>> approvals=(List<Map<String,Object>>)snap.get("approvals");if(approvals!=null&&!approvals.isEmpty())throw new IllegalStateException("This expense can no longer be withdrawn — a chief has already acted on it.");
                List<Map<String,Object>> history=(List<Map<String,Object>>)snap.get("history");history=history==null?new ArrayList<>():new ArrayList<>(history);Map<String,Object> event=new java.util.HashMap<>();event.put("id",java.util.UUID.randomUUID().toString());event.put("type","WITHDRAWN");event.put("uid",uid);event.put("capacity",capacity);event.put("at",at);event.put("text","Withdrawn to draft");event.put("reason","");event.put("changes",java.util.Collections.emptyMap());history.add(event);
                Map<String,Object> update=new java.util.HashMap<>();update.put("state","DRAFT");update.put("updatedAt",at);update.put("history",history);tx.update(ref,update);Map<String,Object> out=new java.util.HashMap<>(update);out.put("history",history);return out;
            }),30,TimeUnit.SECONDS);
            AppDatabase db=AppDatabase.getInstance(context);ExpenseRecordEntity local=db.expenseRecordDao().get(farm,row.id);if(local==null)local=row;local.state="DRAFT";local.updatedAt=at;local.historyJson=new com.google.gson.Gson().toJson(result.get("history"));local.synced=true;db.expenseRecordDao().save(local);row.state="DRAFT";row.updatedAt=at;row.historyJson=local.historyJson;row.synced=true;queue(context,farm,local);callback.done("Expense withdrawn to Drafts. You can edit and submit it again.");
        }catch(Exception error){callback.done(friendlyFailure(error));}},"expense-withdraw").start();
    }

    private static String friendlyFailure(Throwable error){
        Throwable root=error;while(root.getCause()!=null&&root.getCause()!=root)root=root.getCause();
        String message=root.getMessage()==null?"":root.getMessage();
        if(message.contains("PERMISSION_DENIED"))return "The server did not allow that change. No expense state was changed.";
        message=message.replaceFirst("(?i)^(FAILED_PRECONDITION|INVALID_ARGUMENT|UNAUTHENTICATED|PERMISSION_DENIED)\\s*:\\s*","");
        if(message.isEmpty())return "The expense could not be updated. Try again after sync finishes.";
        return message;
    }
    private static boolean isChiefApproval(Map<String,Object> event){Object action=event.get("action");return action==null||"APPROVED".equals(action);}
    private static void approveOnServer(Context context,long farm,ExpenseRecordEntity local,SessionManager session)throws Exception{
        if(local.amountTtc>25000&&!local.noReceiptDeclared&&!com.afrinuts.farmos.data.sync.ExpenseAttachmentVerifier.allUploaded(context,farm,local))
            throw new IllegalStateException("Receipt not yet uploaded — approval waits for the receipt");
        String year=String.valueOf(LocalDate.now().getYear());FirebaseFirestore fs=FirebaseFirestore.getInstance();
        com.google.firebase.firestore.DocumentReference record=fs.collection("farms").document(String.valueOf(farm)).collection("expense_records").document(local.id);
        com.google.firebase.firestore.DocumentReference counter=fs.collection("farms").document(String.valueOf(farm)).collection("expense_sequences").document(year);
        boolean found=false;for(int attempt=0;attempt<10&&!found;attempt++){found=Tasks.await(record.get(com.google.firebase.firestore.Source.SERVER),10,TimeUnit.SECONDS).exists();if(!found)Thread.sleep(500);}
        if(!found)throw new IllegalStateException("Expense is still syncing. Try approval again when it appears on the server.");
        Map<String,Object> outcome=Tasks.await(fs.runTransaction(tx->{
            com.google.firebase.firestore.DocumentSnapshot snap=tx.get(record);
            if(!snap.exists())throw new IllegalStateException("Expense has not reached the server yet. Sync it before approval.");
            String state=snap.getString("state");if("APPROVED".equals(state))return java.util.Collections.singletonMap("already",true);
            if(!"SUBMITTED".equals(state))throw new IllegalStateException("This expense is no longer waiting for approval.");
            if(session.getUserUid().equals(snap.getString("recorderUid")))throw new SecurityException("You recorded this expense — the other chief approves it.");
            long total=snap.getLong("amountTtc")==null?0:snap.getLong("amountTtc");
            List<Map<String,Object>> approvals=(List<Map<String,Object>>)snap.get("approvals");if(approvals==null)approvals=new ArrayList<>();else approvals=new ArrayList<>(approvals);
            String capacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());
            for(Map<String,Object> approval:approvals)if(isChiefApproval(approval)&&capacity.equals(approval.get("capacity")))throw new IllegalStateException("This chief has already approved this expense.");Map<String,Object> a=new java.util.HashMap<>();a.put("uid",session.getUserUid());a.put("capacity",capacity);a.put("at",System.currentTimeMillis());a.put("action","APPROVED");a.put("note","");approvals.add(a);
            ExpensePolicy.Settings policy=ExpensePolicy.Settings.parse(snap.getString("autoApprovalRuleVersion"));boolean dual=total>policy.single;boolean complete=!dual||("CEO".equals(capacity)&&approvals.stream().anyMatch(x->isChiefApproval(x)&&"CFO".equals(x.get("capacity"))))||("CFO".equals(capacity)&&approvals.stream().anyMatch(x->isChiefApproval(x)&&"CEO".equals(x.get("capacity"))));
            Map<String,Object> update=new java.util.HashMap<>();update.put("approvals",approvals);update.put("updatedAt",System.currentTimeMillis());
            long approvalAt=System.currentTimeMillis();List<Map<String,Object>> history=(List<Map<String,Object>>)snap.get("history");history=history==null?new ArrayList<>():new ArrayList<>(history);Map<String,Object> audit=new java.util.HashMap<>();audit.put("id",java.util.UUID.randomUUID().toString());audit.put("type","APPROVAL_STEP");audit.put("uid",session.getUserUid());audit.put("capacity",capacity);audit.put("at",approvalAt);audit.put("text",complete?"Expense approved":"Approval step recorded");audit.put("reason",dual&&!complete?"Waiting for the other chief":"");audit.put("changes",java.util.Collections.emptyMap());history.add(audit);update.put("history",history);
            if(complete){com.google.firebase.firestore.DocumentSnapshot seq=tx.get(counter);long next=seq.exists()&&seq.getLong("next")!=null?seq.getLong("next"):1;String reference=String.format(java.util.Locale.ROOT,"EXP-%s-%04d",year,next);tx.set(counter,java.util.Collections.singletonMap("next",next+1),com.google.firebase.firestore.SetOptions.merge());update.put("state","APPROVED");update.put("reference",reference);}
            tx.update(record,update);Map<String,Object> result=new java.util.HashMap<>();result.put("approved",complete);result.put("approvals",approvals);return result;
        }),30,TimeUnit.SECONDS);
        com.google.firebase.firestore.DocumentSnapshot server=Tasks.await(record.get(),30,TimeUnit.SECONDS);
        ExpenseRecordEntity updated=AppDatabase.getInstance(context).expenseRecordDao().get(farm,local.id);
        if(updated==null)updated=local;
        List<Map<String,Object>> approvals=(List<Map<String,Object>>)server.get("approvals");if(approvals!=null)updated.approvalsJson=new com.google.gson.Gson().toJson(approvals);
        if(server.get("history")!=null)updated.historyJson=new com.google.gson.Gson().toJson(server.get("history"));
        updated.state=server.getString("state")==null?updated.state:server.getString("state");updated.reference=server.getString("reference")==null?"":server.getString("reference");
        if("APPROVED".equals(updated.state)){post(context,farm,updated);updated.journalEntryId=java.util.UUID.nameUUIDFromBytes((farm+":EXPENSE:"+updated.id).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();if(updated.payOnApproval)postImmediatePayment(context,farm,updated,session);}
        updated.updatedAt=System.currentTimeMillis();AppDatabase.getInstance(context).expenseRecordDao().save(updated);queue(context,farm,updated);
    }
    private static void post(Context context,long farm,ExpenseRecordEntity e){
        AppDatabase db=AppDatabase.getInstance(context);if(db.accountingDao().bySource(farm,"EXPENSE:"+e.id)!=null)return;
        ExpenseCategoryEntity category=db.expenseCategoryDao().get(farm,e.categoryKey);String name=ExpensePolicy.label(e.categoryKey,category);
        AccountingCore.Entry entry=new AccountingCore.Entry();entry.journal="ACH";entry.date=LocalDate.parse(e.incurredDate).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();entry.sourceId="EXPENSE:"+e.id;entry.sourceKind="EXPENSE_APPROVAL";entry.simulation=e.simulation;entry.narration=name+" · "+e.payeeName+" · incurred "+e.incurredDate;
        if(e.amountHt>0){boolean capital="ASSET".equals(e.capitalTreatment);entry.lines.add(line(capital?"218":e.accountCode,capital?"Equipment / fixed asset":name,(capital?"Capitalised asset · ":"Expense · ")+e.categoryKey,e.amountHt,0,e.allocationLotRef,e.supplierId));}
        if(e.vatAmount>0)entry.lines.add(line("445","Recoverable VAT","VAT · accountant validation",e.vatAmount,0,"",e.supplierId));
        entry.lines.add(line("401","We owe suppliers","Fournisseurs · "+e.payeeName,0,e.amountTtc,e.allocationLotRef,e.supplierId.isEmpty()?e.payeeName:e.supplierId));
        new AccountingCore(context,farm).postAutomatic(entry);e.journalEntryId=entry.id;
    }
    private static void postImmediatePayment(Context context,long farm,ExpenseRecordEntity expense,SessionManager session){
        AppDatabase db=AppDatabase.getInstance(context);String paymentId=java.util.UUID.nameUUIDFromBytes((farm+":EXPENSE_PAYMENT:"+expense.id).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        if(db.expensePaymentDao().get(farm,paymentId)!=null)return;
        ExpensePaymentEntity payment=new ExpensePaymentEntity();payment.id=paymentId;payment.farmId=farm;payment.expenseId=expense.id;payment.supplierId=expense.supplierId;payment.payeeName=expense.payeeName;payment.amount=expense.amountTtc;payment.method=expense.paymentMethod;payment.accountCode="CASH".equals(expense.paymentMethod)?"571":"521";payment.reference=expense.paymentReference;payment.valueDate=expense.paymentValueDate==null||expense.paymentValueDate.isEmpty()?LocalDate.now().toString():expense.paymentValueDate;payment.recordedByUid=session.getUserUid();payment.recordedByCapacity=com.afrinuts.farmos.utils.AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());payment.simulation=expense.simulation;payment.createdAt=System.currentTimeMillis();payment.updatedAt=payment.createdAt;
        AccountingCore.Entry entry=new AccountingCore.Entry();entry.journal="BPK";entry.date=LocalDate.parse(payment.valueDate).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();entry.sourceId="EXPENSE_PAYMENT:"+paymentId;entry.sourceKind="EXPENSE_PAYMENT";entry.simulation=expense.simulation;entry.narration="Payment with expense approval · "+expense.payeeName;
        if(db.accountingDao().bySource(farm,entry.sourceId)!=null){db.expensePaymentDao().save(payment);return;}
        entry.lines.add(line("401","We owe suppliers","Payment · "+expense.payeeName,expense.amountTtc,0,"",expense.supplierId.isEmpty()?expense.payeeName:expense.supplierId));entry.lines.add(line(payment.accountCode,"Bank / cash","Payment reference · "+expense.paymentReference,0,expense.amountTtc,"",expense.supplierId));
        new AccountingCore(context,farm).postAutomatic(entry);payment.journalEntryId=entry.id;db.expensePaymentDao().save(payment);db.syncDao().insert(new SyncEntity("expense_payment",payment.id,String.valueOf(farm),SyncEntity.SyncAction.CREATE));SyncManager.getInstance(context).triggerAutoSync();
    }
    private static com.google.gson.JsonObject line(String code,String name,String label,long debit,long credit,String lot,String supplier){com.google.gson.JsonObject o=new com.google.gson.JsonObject();o.addProperty("code",code);o.addProperty("name",name);o.addProperty("label",label);o.addProperty("debit",debit);o.addProperty("credit",credit);o.addProperty("lotRef",lot);o.addProperty("subledgerRef",supplier);return o;}
    private static void queue(Context context,long farm,ExpenseRecordEntity row){AppDatabase.getInstance(context).syncDao().insert(new SyncEntity("expense_record",row.id,String.valueOf(farm),SyncEntity.SyncAction.UPDATE));SyncManager.getInstance(context).triggerAutoSync();}
}
