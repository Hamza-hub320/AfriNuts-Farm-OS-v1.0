package com.afrinuts.farmos.utils;

import android.content.Context;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.FinanceRecordEntity;
import com.afrinuts.farmos.data.local.entity.AccountEntity;
import com.afrinuts.farmos.data.local.entity.JournalEntryEntity;
import com.afrinuts.farmos.data.local.entity.JournalLineEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.google.gson.*;
import java.util.*;

/** Append-only F2 chart and journal primitives. Posted lines are never rewritten. */
public final class AccountingCore {
    private final Context context;
    private final AppDatabase db;
    private final SessionManager session;
    private final long farm;

    public AccountingCore(Context context,long farm) {
        this.context=context.getApplicationContext(); this.db=AppDatabase.getInstance(context);
        this.session=new SessionManager(context); this.farm=farm;
    }

    public static final class Account {
        public String code,name,label,className,type,parent;
        public boolean active=true,posted;
        public Account(String c,String n,String l,String cl,String t,String p) {
            code=c;name=n;label=l;className=cl;type=t;parent=p;
        }
        JsonObject json() {
            JsonObject o=new JsonObject();o.addProperty("code",code);o.addProperty("name",name);
            o.addProperty("label",label);o.addProperty("className",className);o.addProperty("type",type);
            o.addProperty("parent",parent);o.addProperty("active",active);o.addProperty("posted",posted);return o;
        }
        static Account from(JsonObject o) {
            Account a=new Account(FinanceState.str(o,"code"),FinanceState.str(o,"name"),FinanceState.str(o,"label"),
                FinanceState.str(o,"className"),FinanceState.str(o,"type"),FinanceState.str(o,"parent"));
            a.active=!o.has("active")||o.get("active").getAsBoolean();a.posted=o.has("posted")&&o.get("posted").getAsBoolean();return a;
        }
    }
    public static final class Entry {
        public String id,number,journal,narration,sourceId,sourceKind,actor,capacity,reversesId,reason;
        public long date,postedAt,total; public boolean simulation,manual;
        public JsonArray lines=new JsonArray();
        public JsonObject json() {
            JsonObject o=new JsonObject();o.addProperty("id",id);o.addProperty("number",number);o.addProperty("journal",journal);
            o.addProperty("narration",narration);o.addProperty("sourceId",sourceId);o.addProperty("sourceKind",sourceKind);
            o.addProperty("actor",actor);o.addProperty("capacity",capacity);o.addProperty("reversesId",reversesId);
            o.addProperty("reason",reason);o.addProperty("date",date);o.addProperty("postedAt",postedAt);
            long dr=0,cr=0;for(JsonElement x:lines){dr+=num(x.getAsJsonObject(),"debit");cr+=num(x.getAsJsonObject(),"credit");}
            o.addProperty("total",total);o.addProperty("debitTotal",dr);o.addProperty("creditTotal",cr);
            o.addProperty("simulation",simulation);o.addProperty("manual",manual);o.add("lines",lines);return o;
        }
        static Entry from(JsonObject o) {
            Entry e=new Entry();e.id=FinanceState.str(o,"id");e.number=FinanceState.str(o,"number");e.journal=FinanceState.str(o,"journal");
            e.narration=FinanceState.str(o,"narration");e.sourceId=FinanceState.str(o,"sourceId");e.sourceKind=FinanceState.str(o,"sourceKind");
            e.actor=FinanceState.str(o,"actor");e.capacity=FinanceState.str(o,"capacity");e.reversesId=FinanceState.str(o,"reversesId");
            e.reason=FinanceState.str(o,"reason");e.date=num(o,"date");e.postedAt=num(o,"postedAt");e.total=num(o,"total");
            e.simulation=o.has("simulation")&&o.get("simulation").getAsBoolean();e.manual=o.has("manual")&&o.get("manual").getAsBoolean();
            if(o.has("lines")&&o.get("lines").isJsonArray())e.lines=o.getAsJsonArray("lines");return e;
        }
    }

    public void seedChart() {
        for(Account a:seedAccounts()) {
            if(db.accountingDao().accountByCode(farm,a.code)==null) saveAccount(a,false);
        }
    }
    /** Reads the chief-only shared ledger and keeps an offline local copy. */
    public void loadRemote() {
        if(!chief())return;
        try {
            com.google.firebase.firestore.FirebaseFirestore fs=com.google.firebase.firestore.FirebaseFirestore.getInstance();
            for(String collection:new String[]{"accounts","journal_entries"}) {
                com.google.firebase.firestore.QuerySnapshot snap=com.google.android.gms.tasks.Tasks.await(
                    fs.collection("farms").document(String.valueOf(farm)).collection(collection).get(),30,java.util.concurrent.TimeUnit.SECONDS);
                for(com.google.firebase.firestore.DocumentSnapshot doc:snap.getDocuments()) {
                    JsonObject o=JsonParser.parseString(new com.google.gson.Gson().toJson(doc.getData())).getAsJsonObject();
                    String id=doc.getId();
                    if("accounts".equals(collection)){Account a=Account.from(o);AccountEntity row=accountEntity(a,id);row.farmId=farm;db.accountingDao().replaceAccount(row);}
                    else {Entry e=Entry.from(o);if(e.id==null||e.id.isEmpty())e.id=id;saveJournal(e,true);}
                }
            }
        } catch(Exception ignored) { /* offline reads keep the cached ledger visible */ }
    }
    public List<Account> accounts(boolean includeInactive) {
        List<Account> out=new ArrayList<>();
        for(AccountEntity r:db.accountingDao().accounts(farm))if(includeInactive||r.active)out.add(accountModel(r));
        return out;
    }
    public void saveAccount(Account a,boolean manual) {
        if(!chief())throw new SecurityException("CFO or CEO required");
        if(a.code==null||!a.code.matches("[1-9][0-9]{2,3}")||a.name.trim().isEmpty()||a.label.trim().isEmpty())throw new IllegalArgumentException("Complete a valid code, plain name and SYSCOHADA label.");
        if(Integer.parseInt(a.code.substring(0,1))!=Integer.parseInt(a.type.substring(0,1)))throw new IllegalArgumentException("Account type must match the first digit of its code.");
        if(db.accountingDao().accountByCode(farm,a.code)!=null)throw new IllegalArgumentException("That account code is already in use.");
        String id="account:"+farm+":"+a.code;AccountEntity row=accountEntity(a,id);row.farmId=farm;
        if(db.accountingDao().insertAccount(row)<0)throw new IllegalArgumentException("That account code is already in use.");
        db.syncDao().insert(new SyncEntity("accounting_account",id,String.valueOf(farm),SyncEntity.SyncAction.CREATE));SyncManager.getInstance(context).triggerAutoSync();
    }
    public void deactivateAccount(String code) {
        if(!chief())throw new SecurityException("CFO or CEO required");
        if(db.accountingDao().deactivate(farm,code)==0)throw new IllegalArgumentException("Account not found.");
        db.syncDao().insert(new SyncEntity("accounting_account","account:"+farm+":"+code,String.valueOf(farm),SyncEntity.SyncAction.UPDATE));SyncManager.getInstance(context).triggerAutoSync();
    }
    public void reactivateAccount(String code) {
        if(!chief())throw new SecurityException("CFO or CEO required");
        if(db.accountingDao().reactivate(farm,code)==0)throw new IllegalArgumentException("Account not found.");
        db.syncDao().insert(new SyncEntity("accounting_account","account:"+farm+":"+code,String.valueOf(farm),SyncEntity.SyncAction.UPDATE));SyncManager.getInstance(context).triggerAutoSync();
    }
    public List<Entry> entries(boolean includeSimulation) {
        List<Entry> out=new ArrayList<>();
        for(JournalEntryEntity r:db.accountingDao().entries(farm)){Entry e=entryModel(r,db.accountingDao().lines(farm,r.id));if(includeSimulation||!e.simulation)out.add(e);}return out;
    }
    public boolean hasSource(String sourceId) {
        if(sourceId==null||sourceId.isEmpty())return false;
        for(Entry e:entries(true))if(sourceId.equals(e.sourceId))return true;return false;
    }
    public Entry source(String sourceId){for(Entry e:entries(true))if(sourceId!=null&&sourceId.equals(e.sourceId))return e;return null;}
    public long lotBalance(String code,String lotRef){return db.accountingDao().lotBalance(farm,code,lotRef);}
    public static final class IntakeGuide {
        public long premium=500,standard=450,reject=350;
        public String season="Unconfirmed guide",effectiveFrom="";public boolean confirmed;
        public long forGrade(QualityBatchEntity.QualityGrade grade){if(grade==QualityBatchEntity.QualityGrade.PREMIUM)return premium;if(grade==QualityBatchEntity.QualityGrade.STANDARD)return standard;if(grade==QualityBatchEntity.QualityGrade.REJECT)return reject;return 0;}
    }
    public IntakeGuide loadIntakeGuide(){
        requireChief();IntakeGuide guide=new IntakeGuide();
        try {
            com.google.firebase.firestore.DocumentSnapshot doc=com.google.android.gms.tasks.Tasks.await(
                com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm))
                    .collection("finance_settings").document("intake_prices").get(),30,java.util.concurrent.TimeUnit.SECONDS);
            if(doc.exists()){guide.premium=doc.getLong("premium")==null?0:doc.getLong("premium");guide.standard=doc.getLong("standard")==null?0:doc.getLong("standard");guide.reject=doc.getLong("reject")==null?0:doc.getLong("reject");guide.season=doc.getString("season")==null?"":doc.getString("season");guide.effectiveFrom=doc.getString("effectiveFrom")==null?"":doc.getString("effectiveFrom");guide.confirmed=true;}
        } catch(Exception ignored) { /* the prefill-only seed remains available while offline */ }
        return guide;
    }
    public void saveIntakeGuide(long premium,long standard,long reject,String season,String effectiveFrom){
        requireChief();if(premium<=0||standard<=0||reject<=0)throw new IllegalArgumentException("Enter all three positive guide prices.");
        if(season==null||season.trim().isEmpty())throw new IllegalArgumentException("Season is required.");
        try{java.time.LocalDate.parse(effectiveFrom);}catch(Exception e){throw new IllegalArgumentException("Enter an effective date as YYYY-MM-DD.");}
        String capacity=AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());long now=System.currentTimeMillis();
        java.util.Map<String,Object> values=new java.util.HashMap<>();values.put("farmId",farm);values.put("premium",premium);values.put("standard",standard);values.put("reject",reject);values.put("season",season.trim());values.put("effectiveFrom",effectiveFrom);values.put("updatedBy",session.getUserUid());values.put("updatedAt",now);
        try{com.google.android.gms.tasks.Tasks.await(com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm)).collection("finance_settings").document("intake_prices").set(values),30,java.util.concurrent.TimeUnit.SECONDS);}catch(Exception e){throw new IllegalStateException("Season guide could not sync. Try again when online.",e);}
        com.google.gson.JsonObject audit=new com.google.gson.JsonObject();audit.addProperty("season",season.trim());audit.addProperty("effectiveFrom",effectiveFrom);audit.addProperty("premium",premium);audit.addProperty("standard",standard);audit.addProperty("reject",reject);audit.addProperty("updatedAt",now);audit.addProperty("actorUid",session.getUserUid());audit.addProperty("actorName",session.getUserName());audit.addProperty("capacity",capacity);appendFinanceAudit("INTAKE_GUIDE_UPDATED",audit);
    }
    public void setActualPurchasePrice(QualityBatchEntity batch,long price,String reason,String supplierName){
        requireChief();if(batch==null||batch.getId()<=0||batch.getWeightKg()<=0)throw new IllegalArgumentException("Lot weight is required before pricing.");if(price<=0)throw new IllegalArgumentException("Actual price must be greater than zero.");
        long oldPrice=batch.getPurchasePricePerKgFcfa(),oldAmount=batch.getPurchaseAmountFcfa();boolean alreadyPosted=hasIntakeJournal(batch.getId());
        if(alreadyPosted&&oldPrice!=price&&(reason==null||reason.trim().isEmpty()))throw new IllegalArgumentException("Enter a reason for changing an already-posted price.");
        long amount=Math.round(batch.getWeightKg()*price),now=System.currentTimeMillis();
        try{com.google.android.gms.tasks.Tasks.await(com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm)).collection("rcn_quality_batches").document(String.valueOf(batch.getId())).update("purchasePricePerKgFcfa",price,"purchaseAmountFcfa",amount,"updatedAt",now),30,java.util.concurrent.TimeUnit.SECONDS);}catch(Exception e){throw new IllegalStateException("Actual price could not sync. Try again when online.",e);}
        batch.setPurchasePricePerKgFcfa(price);batch.setPurchaseAmountFcfa(amount);batch.setUpdatedAt(now);db.qualityBatchDao().update(batch);
        postIntake(batch,supplierName,reason);
        com.google.gson.JsonObject audit=new com.google.gson.JsonObject();audit.addProperty("batchId",batch.getId());audit.addProperty("lotId",batch.getBatchNumber());audit.addProperty("previousPricePerKgFcfa",oldPrice);audit.addProperty("previousAmountFcfa",oldAmount);audit.addProperty("purchasePricePerKgFcfa",price);audit.addProperty("purchaseAmountFcfa",amount);audit.addProperty("reason",reason==null?"":reason.trim());audit.addProperty("actorUid",session.getUserUid());audit.addProperty("actorName",session.getUserName());audit.addProperty("capacity",AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles()));audit.addProperty("createdAt",now);appendFinanceAudit("INTAKE_PRICE_SET",audit);
    }
    private boolean hasIntakeJournal(long batchId){for(Entry e:entries(true))if(e.sourceId!=null&&((e.sourceId.startsWith("INTAKE:"+batchId)&&"INTAKE".equals(e.sourceKind))||e.sourceId.startsWith("INTAKE_CORRECTED:"+batchId+":")))return true;return false;}
    public boolean hasPostedIntake(long batchId){return hasIntakeJournal(batchId);}
    private void appendFinanceAudit(String kind,JsonObject fields){
        JsonObject payload=fields.deepCopy();String id=UUID.randomUUID().toString();payload.addProperty("id",id);payload.addProperty("kind",kind);payload.addProperty("farmId",farm);payload.addProperty("createdAt",payload.has("createdAt")?num(payload,"createdAt"):System.currentTimeMillis());
        FinanceRecordEntity row=new FinanceRecordEntity();row.id=id;row.farmId=farm;row.kind="INTAKE_PRICE_AUDIT";row.payloadJson=payload.toString();db.financeRecordDao().append(row);db.syncDao().insert(new SyncEntity("finance_record",row.id,String.valueOf(farm),SyncEntity.SyncAction.CREATE));com.afrinuts.farmos.data.sync.SyncManager.getInstance(context).triggerAutoSync();
    }
    private void requireChief(){if(!chief())throw new SecurityException("CFO or CEO required");}
    public void postIntake(QualityBatchEntity batch,String supplierName){postIntake(batch,supplierName,"");}
    public void postIntake(QualityBatchEntity batch,String supplierName,String correctionReason){
        if(batch==null||batch.getBatchNumber()==null||batch.getBatchNumber().isEmpty()||batch.getWeightKg()<=0||batch.getPurchasePricePerKgFcfa()<=0||batch.getPurchaseAmountFcfa()<=0)return;
        String id=String.valueOf(batch.getId()),lot=batch.getBatchNumber();long updated=batch.getUpdatedAt()>0?batch.getUpdatedAt():batch.getCreatedAt();
        String base="INTAKE:"+id;String grade=batch.getIntakeGrade()==null?"Not graded":batch.getIntakeGrade().name();String supplierRef=batch.getSupplierId()==null?"unknown":String.valueOf(batch.getSupplierId());String note="Intake accepted — "+lot+" · "+grade+" · KOR "+Math.round(batch.getKorGPerKg())+" g/kg · "+Math.round(batch.getWeightKg())+" kg × "+batch.getPurchasePricePerKgFcfa()+" FCFA/kg";String fullNarration=note+(supplierName==null||supplierName.isEmpty()?"":" · supplier "+supplierName);
        String programme=com.afrinuts.farmos.ui.plant.WarehouseProgramme.of(batch);IntakePostingFacts facts=new IntakePostingFacts(lot,grade,batch.getWeightKg(),batch.getPurchasePricePerKgFcfa(),batch.getPurchaseAmountFcfa(),supplierRef,supplierName,fullNarration);
        Entry prior=null;for(Entry candidate:entries(true))if(candidate.sourceId!=null&&((candidate.sourceId.equals(base)||candidate.sourceId.startsWith(base+":"))&&"INTAKE".equals(candidate.sourceKind)||candidate.sourceId.startsWith("INTAKE_CORRECTED:"+id+":"))&&(prior==null||Math.max(candidate.postedAt,candidate.date)>=Math.max(prior.postedAt,prior.date)))prior=candidate;
        if(prior!=null&&facts.matches(prior))return;
        String transition=facts.versionKey()+":"+(prior==null?"new":prior.sourceId);String version=stableHash(transition);
        if(prior!=null){Entry reversal=new Entry();reversal.journal="OD";reversal.date=updated;reversal.sourceId="INTAKE_CORRECTION_REV:"+id+":"+version;reversal.sourceKind="INTAKE_CORRECTION_REVERSAL";reversal.simulation=batch.isSimulation()||lot.toUpperCase(Locale.ROOT).startsWith("SIM");reversal.reversesId=prior.id;reversal.reason=correctionReason==null||correctionReason.trim().isEmpty()?"Corrected intake QC for "+lot:correctionReason.trim();reversal.narration="Intake cost reversed — "+lot+" · "+reversal.reason;
            for(JsonElement line:prior.lines){JsonObject p=line.getAsJsonObject();JsonObject reversed=p.deepCopy();reversed.addProperty("debit",num(p,"credit"));reversed.addProperty("credit",num(p,"debit"));reversal.lines.add(reversed);}postAutomatic(reversal);
        }
        Entry e=new Entry();e.journal="ACH";e.date=updated;e.sourceId=prior==null?base+":"+facts.versionKey():"INTAKE_CORRECTED:"+id+":"+facts.versionKey()+":"+version;e.sourceKind=prior==null?"INTAKE":"INTAKE_CORRECTION";e.simulation=batch.isSimulation()||lot.toUpperCase(Locale.ROOT).startsWith("SIM");e.narration=fullNarration;e.reason=prior==null?"":(correctionReason==null||correctionReason.trim().isEmpty()?"Corrected intake QC for "+lot:correctionReason.trim());
        JsonObject debit=ledgerLine("311","Raw cashew in store","Stocks de marchandises",batch.getPurchaseAmountFcfa(),0,lot);debit.addProperty("programme",programme);JsonObject credit=ledgerLine("401","We owe suppliers","Fournisseurs · "+supplierRef,0,batch.getPurchaseAmountFcfa(),lot);credit.addProperty("subledgerRef",supplierRef);credit.addProperty("programme",programme);e.lines.add(debit);e.lines.add(credit);postAutomatic(e);
        if(prior!=null){long oldAmount=entryAmount(prior,"311");postDispatchedPriceAdjustment(lot,oldAmount,batch.getPurchaseAmountFcfa(),e.sourceId,e.simulation,e.reason,updated);}
    }
    /** Repairs the dispatched share after an intake correction without rewriting either posted entry. */
    private void postDispatchedPriceAdjustment(String lot,long oldAmount,long newAmount,String correctionVersion,boolean simulation,String reason,long date){
        if(oldAmount<=0||newAmount==oldAmount||correctionVersion==null)return;
        DispatchCosts dispatched=dispatchCosts(entries(true),lot);long costBefore=dispatched.total();
        if(costBefore<=0)return;
        long share=dispatchedPriceShare(oldAmount,newAmount,costBefore);if(share==0)return;
        String source=dispatchedAdjustmentSource(lot,correctionVersion);
        if(hasSource(source))return;
        String expenseCode=dispatched.kernelCost>0?"736":"603";
        String stockCode="736".equals(expenseCode)?"361":"311";
        long amount=Math.abs(share);boolean increase=share>0;
        Entry adjustment=new Entry();adjustment.journal="OD";adjustment.date=date;adjustment.sourceId=source;adjustment.sourceKind="INTAKE_PRICE_DISPATCH_ADJUSTMENT";adjustment.simulation=dispatched.simulationFlag(simulation);adjustment.reason=reason==null?"":reason;
        adjustment.narration="Dispatched lot cost correction — "+lot+" · "+oldAmount+" → "+newAmount+" FCFA · "+(reason==null||reason.trim().isEmpty()?"intake price correction":reason.trim());
        adjustment.lines.add(ledgerLine(stockCode,"361".equals(stockCode)?"Packed kernels":"Raw cashew in store","361".equals(stockCode)?"Produits finis":"Stocks de marchandises",increase?0:amount,increase?amount:0,lot));
        adjustment.lines.add(ledgerLine(expenseCode,"736".equals(expenseCode)?"Kernel stock variation":"Stock sold or used","736".equals(expenseCode)?"Variation des stocks de produits finis":"Variation des stocks",increase?amount:0,increase?0:amount,lot));postAutomatic(adjustment);
    }
    private long entryAmount(Entry entry,String code){long amount=0;for(JsonElement line:entry.lines){JsonObject row=line.getAsJsonObject();if(code.equals(FinanceState.str(row,"code")))amount+=num(row,"debit")+num(row,"credit");}return amount;}
    private static final class DispatchCosts {long real,sim,kernelCost;long total(){return originalDispatchedCost(real,sim);}boolean simulationFlag(boolean fallback){return preferSimulationDispatch(real,sim,fallback);}}
    private static DispatchCosts dispatchCosts(List<Entry> entries,String lot){DispatchCosts out=new DispatchCosts();for(Entry entry:entries){if(!countsAsOriginalDispatchCost(entry.sourceKind))continue;for(JsonElement item:entry.lines){JsonObject line=item.getAsJsonObject();String code=FinanceState.str(line,"code");if(!lot.equals(FinanceState.str(line,"lotRef"))||!("603".equals(code)||"736".equals(code)))continue;long value=num(line,"debit")-num(line,"credit");if(entry.simulation)out.sim+=value;else out.real+=value;if("736".equals(code))out.kernelCost+=value;}}return out;}
    public static boolean countsAsOriginalDispatchCost(String sourceKind){return "DISPATCH".equals(sourceKind);}
    public static long originalDispatchedCost(long realCost,long simulationCost){return Math.max(0,realCost)+Math.max(0,simulationCost);}
    public static boolean preferSimulationDispatch(long realCost,long simulationCost,boolean fallback){if(simulationCost>realCost)return true;if(realCost>simulationCost)return false;return fallback;}
    public static boolean needsAdjustmentFlagRepair(boolean adjustmentSimulation,long realDispatch,long simDispatch,boolean fixedAlready){return !fixedAlready&&originalDispatchedCost(realDispatch,simDispatch)>0&&adjustmentSimulation!=preferSimulationDispatch(realDispatch,simDispatch,adjustmentSimulation);}
    public static boolean adjustmentAlreadyHandled(boolean originalExists,boolean reversalExists,boolean fixedExists){return originalExists||reversalExists||fixedExists;}
    public static long dispatchedPriceShare(long oldAmount,long newAmount,long dispatchedCostBefore){if(oldAmount<=0||dispatchedCostBefore<=0)return 0;double proportion=Math.max(0d,Math.min(1d,(double)dispatchedCostBefore/(double)oldAmount));long share=Math.round((double)(newAmount-oldAmount)*proportion);return Math.max(-dispatchedCostBefore,Math.min(dispatchedCostBefore,share));}
    public static String dispatchedAdjustmentSource(String lot,String correctionVersion){return "INTAKE_PRICE_DISPATCH_ADJ:"+lot+":"+stableHash(correctionVersion==null?"":correctionVersion);}
    public static String adjustmentRepairReversalSource(String source){return "INTAKE_PRICE_DISPATCH_ADJ_REV:"+stableHash(source==null?"":source);}
    public static String adjustmentRepairFixedSource(String source){return "INTAKE_PRICE_DISPATCH_ADJ_FIXED:"+stableHash(source==null?"":source);}
    /** Reclassifies legacy adjustments with append-only reversal and repost entries. */
    public List<String> repairDispatchedAdjustmentFlags(){List<String> repaired=new ArrayList<>();List<Entry> all=entries(true);for(Entry original:all){if(!"INTAKE_PRICE_DISPATCH_ADJUSTMENT".equals(original.sourceKind)||original.sourceId==null)continue;String lot=entryLot(original);if(lot.isEmpty())continue;DispatchCosts dispatch=dispatchCosts(all,lot);boolean fixedAlready=hasSource(adjustmentRepairFixedSource(original.sourceId));if(!needsAdjustmentFlagRepair(original.simulation,dispatch.real,dispatch.sim,fixedAlready))continue;boolean correctSimulation=dispatch.simulationFlag(original.simulation);String reversalSource=adjustmentRepairReversalSource(original.sourceId),fixedSource=adjustmentRepairFixedSource(original.sourceId);
            if(!hasSource(reversalSource)){Entry reversal=new Entry();reversal.journal="OD";reversal.date=original.date;reversal.sourceId=reversalSource;reversal.sourceKind="INTAKE_PRICE_DISPATCH_ADJUSTMENT_REPAIR_REVERSAL";reversal.simulation=original.simulation;reversal.reversesId=original.id;reversal.reason="Correct simulation classification for "+lot;reversal.narration="Dispatched cost adjustment reversed for SIM classification — "+lot;for(JsonElement item:original.lines){JsonObject row=item.getAsJsonObject(),swapped=row.deepCopy();swapped.addProperty("debit",num(row,"credit"));swapped.addProperty("credit",num(row,"debit"));reversal.lines.add(swapped);}postAutomatic(reversal);}
            Entry fixed=new Entry();fixed.journal="OD";fixed.date=original.date;fixed.sourceId=fixedSource;fixed.sourceKind="INTAKE_PRICE_DISPATCH_ADJUSTMENT";fixed.simulation=correctSimulation;fixed.reversesId=original.id;fixed.reason="Correct simulation classification for "+lot;fixed.narration="Dispatched lot cost adjustment — "+lot+" · classification corrected to "+(correctSimulation?"SIM":"real")+" · original price correction reason: "+original.reason;fixed.lines=original.lines.deepCopy();postAutomatic(fixed);if(hasSource(reversalSource)&&hasSource(fixedSource))repaired.add(lot+":"+original.sourceId);
        }return repaired;}
    private String entryLot(Entry entry){for(JsonElement item:entry.lines){String lot=FinanceState.str(item.getAsJsonObject(),"lotRef");if(!lot.isEmpty())return lot;}return "";}
    /** Backfills legacy corrections whose old reversal is still present but whose dispatch share was never moved. */
    public List<String> backfillDispatchedPriceCorrections(List<QualityBatchEntity> batches){
        List<String> repaired=new ArrayList<>();if(batches==null)return repaired;
        List<Entry> all=entries(true);
        for(QualityBatchEntity batch:batches){if(batch==null||batch.getBatchNumber()==null||batch.getPurchaseAmountFcfa()<=0)continue;String id=String.valueOf(batch.getId()),lot=batch.getBatchNumber();Entry latest=null;
            for(Entry entry:all)if(entry.sourceKind!=null&&entry.sourceKind.equals("INTAKE_CORRECTION")&&entry.sourceId!=null&&entry.sourceId.startsWith("INTAKE_CORRECTED:"+id+":")&&(latest==null||entry.postedAt>latest.postedAt))latest=entry;
            if(latest==null)continue;String version=latest.sourceId.substring(latest.sourceId.lastIndexOf(':')+1);Entry reversal=null,prior=null;
            for(Entry entry:all)if(("INTAKE_CORRECTION_REV:"+id+":"+version).equals(entry.sourceId)){reversal=entry;break;}
            if(reversal==null)continue;for(Entry entry:all)if(entry.id!=null&&entry.id.equals(reversal.reversesId)){prior=entry;break;}if(prior==null)continue;
            long oldAmount=entryAmount(prior,"311");if(oldAmount<=0)continue;String adjustmentSource=dispatchedAdjustmentSource(lot,latest.sourceId);if(adjustmentAlreadyHandled(hasSource(adjustmentSource),hasSource(adjustmentRepairReversalSource(adjustmentSource)),hasSource(adjustmentRepairFixedSource(adjustmentSource))))continue;
            DispatchCosts dispatch=dispatchCosts(all,lot);long before=dispatch.total();long potential=dispatchedPriceShare(oldAmount,batch.getPurchaseAmountFcfa(),before);if(potential==0)continue;
            postDispatchedPriceAdjustment(lot,oldAmount,batch.getPurchaseAmountFcfa(),latest.sourceId,latest.simulation,latest.reason,latest.date);if(hasSource(adjustmentSource))repaired.add(lot+":"+potential);
        }
        return repaired;
    }
    private static String stableHash(String value){try{byte[] d=java.security.MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));StringBuilder s=new StringBuilder();for(byte b:d)s.append(String.format(Locale.ROOT,"%02x",b));return s.toString();}catch(Exception e){throw new IllegalStateException(e);}}
    public void post(Entry entry) {
        if(!chief())throw new SecurityException("CFO or CEO required");
        if(entry.lines.size()<2)throw new IllegalArgumentException("At least two journal lines are required.");
        long dr=0,cr=0;Set<String> codes=new HashSet<>();for(Account a:accounts(false))codes.add(a.code);
        for(JsonElement el:entry.lines) {
            JsonObject l=el.getAsJsonObject();String code=FinanceState.str(l,"code");long d=num(l,"debit"),c=num(l,"credit");
            if(!codes.contains(code))throw new IllegalArgumentException("Choose an active chart account for every line.");
            if(d<0||c<0||((d>0)==(c>0)))throw new IllegalArgumentException("Each line needs one positive debit or credit amount.");
            if(("401".equals(code)||"411".equals(code))&&FinanceState.str(l,"subledgerRef").trim().isEmpty())throw new IllegalArgumentException("Add the supplier or buyer subledger reference for account "+code+".");
            if(("311".equals(code)||"321".equals(code)||"331".equals(code)||"361".equals(code))&&FinanceState.str(l,"lotRef").trim().isEmpty())throw new IllegalArgumentException("Add the lot reference for stock account "+code+".");
            dr=Math.addExact(dr,d);cr=Math.addExact(cr,c);
        }
        if(dr<=0||dr!=cr)throw new IllegalArgumentException("Not balanced — "+(dr>cr?"credits are "+FinanceDisplay.money(dr-cr)+" FCFA short":"debits are "+FinanceDisplay.money(cr-dr)+" FCFA short")+".");
        if(entry.narration==null||entry.narration.trim().isEmpty())throw new IllegalArgumentException("A reason is required.");
        if(entry.date<=0)throw new IllegalArgumentException("A posting date is required.");
        if(entry.sourceId!=null&&!entry.sourceId.isEmpty()&&hasSource(entry.sourceId))return;
        entry.id=UUID.randomUUID().toString();if(entry.sourceId==null||entry.sourceId.isEmpty())entry.sourceId="MANUAL:"+entry.id;entry.total=dr;entry.postedAt=System.currentTimeMillis();entry.actor=session.getUserName();
        entry.capacity=AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());entry.manual=true;
        entry.number="";saveJournal(entry,false);
        // Historical accounts remain; once posted, an account is not deletable.
        for(JsonElement el:entry.lines){String code=FinanceState.str(el.getAsJsonObject(),"code");markAccountPosted(code);}
    }
    public void postAutomatic(Entry entry) {
        if(entry.sourceId==null||entry.sourceId.isEmpty()||hasSource(entry.sourceId))return;
        if(entry.lines.size()<2)return;long dr=0,cr=0;
        for(JsonElement el:entry.lines){JsonObject l=el.getAsJsonObject();dr+=num(l,"debit");cr+=num(l,"credit");}
        if(dr<=0||dr!=cr)return;
        entry.id=UUID.nameUUIDFromBytes((farm+":"+entry.sourceId).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();entry.total=dr;entry.postedAt=System.currentTimeMillis();entry.actor="Farm OS";entry.capacity="System event";
        entry.manual=false;entry.number="";saveJournal(entry,false);
        for(JsonElement el:entry.lines)markAccountPosted(FinanceState.str(el.getAsJsonObject(),"code"));
    }
    public Map<String,Long> balances(boolean includeSimulation) {
        Map<String,Long> b=new HashMap<>();for(Entry e:entries(includeSimulation))for(JsonElement el:e.lines){JsonObject l=el.getAsJsonObject();String code=FinanceState.str(l,"code");b.put(code,b.getOrDefault(code,0L)+num(l,"debit")-num(l,"credit"));}return b;
    }
    public long balance(String code,boolean sims){return balances(sims).getOrDefault(code,0L);}
    private void markAccountPosted(String code){db.accountingDao().markPosted(farm,code);}
    private boolean chief(){String c=AccessMap.financeCapacity(session.getUserRole(),session.getBusinessRoles());return "CEO".equals(c)||"CFO".equals(c);}
    private void saveJournal(Entry e,boolean synced){
        if(e.id==null||e.id.isEmpty())return;JournalEntryEntity row=new JournalEntryEntity();row.id=e.id;row.farmId=farm;row.number=e.number==null?"":e.number;row.journal=e.journal==null?"OD":e.journal;row.fiscalYear=e.date>0?year(e.date):0;row.date=e.date;row.postedAt=e.postedAt;row.narration=e.narration==null?"":e.narration;row.sourceId=e.sourceId==null||e.sourceId.isEmpty()?"MANUAL:"+e.id:e.sourceId;row.sourceKind=e.sourceKind==null?"":e.sourceKind;row.actor=e.actor==null?"":e.actor;row.capacity=e.capacity==null?"":e.capacity;row.reversesId=e.reversesId==null?"":e.reversesId;row.reason=e.reason==null?"":e.reason;row.total=e.total;row.simulation=e.simulation;row.manual=e.manual;row.synced=synced;
        List<JournalLineEntity> lines=new ArrayList<>();int index=0;for(JsonElement item:e.lines){JsonObject l=item.getAsJsonObject();JournalLineEntity line=new JournalLineEntity();line.farmId=farm;line.entryId=e.id;line.lineNumber=index++;line.code=FinanceState.str(l,"code");line.name=FinanceState.str(l,"name");line.label=FinanceState.str(l,"label");line.debit=num(l,"debit");line.credit=num(l,"credit");line.lotRef=FinanceState.str(l,"lotRef");line.subledgerRef=FinanceState.str(l,"subledgerRef");line.programme=FinanceState.str(l,"programme");lines.add(line);}
        db.accountingDao().saveEntry(row,lines);
        if(synced)db.accountingDao().markSynced(farm,e.id,e.number==null?"":e.number);
        if(!synced){db.syncDao().insert(new SyncEntity("accounting_journal",e.id,String.valueOf(farm),SyncEntity.SyncAction.CREATE));SyncManager.getInstance(context).triggerAutoSync();}
    }
    private static AccountEntity accountEntity(Account a,String id){AccountEntity r=new AccountEntity();r.id=id;r.code=a.code;r.name=a.name;r.label=a.label;r.className=a.className;r.type=a.type;r.parent=a.parent==null?"":a.parent;r.active=a.active;r.posted=a.posted;return r;}
    private static JsonObject ledgerLine(String code,String name,String label,long debit,long credit,String lot){JsonObject o=new JsonObject();o.addProperty("code",code);o.addProperty("name",name);o.addProperty("label",label);o.addProperty("debit",debit);o.addProperty("credit",credit);o.addProperty("lotRef",lot);return o;}
    private static Account accountModel(AccountEntity r){Account a=new Account(r.code,r.name,r.label,r.className,r.type,r.parent);a.active=r.active;a.posted=r.posted;return a;}
    private static Entry entryModel(JournalEntryEntity r,List<JournalLineEntity> lines){Entry e=new Entry();e.id=r.id;e.number=r.number;e.journal=r.journal;e.date=r.date;e.postedAt=r.postedAt;e.narration=r.narration;e.sourceId=r.sourceId;e.sourceKind=r.sourceKind;e.actor=r.actor;e.capacity=r.capacity;e.reversesId=r.reversesId;e.reason=r.reason;e.total=r.total;e.simulation=r.simulation;e.manual=r.manual;for(JournalLineEntity l:lines){JsonObject o=new JsonObject();o.addProperty("code",l.code);o.addProperty("name",l.name);o.addProperty("label",l.label);o.addProperty("debit",l.debit);o.addProperty("credit",l.credit);o.addProperty("lotRef",l.lotRef);o.addProperty("subledgerRef",l.subledgerRef);o.addProperty("programme",l.programme);e.lines.add(o);}return e;}
    private static long num(JsonObject o,String k){try{return o.has(k)&&!o.get(k).isJsonNull()?o.get(k).getAsLong():0;}catch(Exception e){return 0;}}
    private static int number(String s){try{return Integer.parseInt(s.substring(s.lastIndexOf('-')+1));}catch(Exception e){return 0;}}
    private static int year(long t){return java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).getYear();}
    public static List<Account> seedAccounts(){
        String[][] rows={
            {"101","Share capital","Capital social","1 · Money put in & borrowed","1",""},{"106","Reserves","Réserves","1 · Money put in & borrowed","1",""},{"121","Current-year result","Résultat de l’exercice","1 · Money put in & borrowed","1",""},{"162","Loans","Emprunts","1 · Money put in & borrowed","1",""},
            {"218","Equipment & vehicles","Immobilisations corporelles","2 · Fixed assets","2",""},{"281","Accumulated depreciation","Amortissements","2 · Fixed assets","2",""},
            {"311","Raw cashew in store","Stocks de marchandises","3 · Stock","3",""},{"321","Raw cashew for processing","Stocks de matières premières","3 · Stock","3",""},{"331","Work in progress","Produits en cours","3 · Stock","3",""},{"361","Packed kernels","Produits finis","3 · Stock","3",""},
            {"401","We owe suppliers","Fournisseurs","4 · Who owes whom","4",""},{"409","Supplier advances","Fournisseurs débiteurs","4 · Who owes whom","4",""},{"411","Buyers who owe us","Clients","4 · Who owes whom","4",""},{"419","Buyer credit held","Clients créditeurs","4 · Who owes whom","4",""},{"421","Staff pay due","Personnel — rémunérations dues","4 · Who owes whom","4",""},{"431","Social security due","Sécurité sociale (CNPS)","4 · Who owes whom","4",""},{"441","Income tax due","État — impôt sur les bénéfices","4 · Who owes whom","4",""},{"443","VAT charged","TVA facturée","4 · Who owes whom","4",""},{"445","VAT recoverable","TVA récupérable","4 · Who owes whom","4",""},{"447","Other taxes due","Autres impôts et taxes","4 · Who owes whom","4",""},{"471","Waiting account","Comptes d’attente","4 · Who owes whom","4",""},
            {"521","Bank","Banques","5 · Bank & cash","5",""},{"531","Cheques not cleared","Chèques à encaisser","5 · Bank & cash","5",""},{"571","Cash","Caisse","5 · Bank & cash","5",""},
            {"601","Cashew purchases","Achats de marchandises","6 · Costs","6",""},{"602","Cashew for processing","Achats de matières premières","6 · Costs","6",""},{"603","Stock sold or used","Variation des stocks de biens achetés","6 · Costs","6",""},{"604","Supplies","Achats de fournitures","6 · Costs","6",""},{"605","Other purchases","Autres achats","6 · Costs","6",""},{"611","Transport in","Transports sur achats","6 · Costs","6",""},{"612","Transport to buyer","Transports sur ventes","6 · Costs","6",""},{"622","Rent","Locations","6 · Costs","6",""},{"624","Maintenance","Entretien et réparations","6 · Costs","6",""},{"627","Advertising","Publicité","6 · Costs","6",""},{"628","Phone & internet","Frais de télécommunications","6 · Costs","6",""},{"632","Inspection & commissions","Rémunérations d’intermédiaires","6 · Costs","6",""},{"641","Taxes and levies","Impôts et taxes","6 · Costs","6",""},{"661","Salaries","Rémunérations du personnel","6 · Costs","6",""},{"664","Employer social charges","Charges sociales","6 · Costs","6",""},{"681","Depreciation expense","Dotations aux amortissements","6 · Costs","6",""},
            {"701","Raw cashew sales","Ventes de marchandises","7 · Sales income","7",""},{"702","Kernel sales","Ventes de produits finis","7 · Sales income","7",""},{"707","Ancillary income","Produits accessoires","7 · Sales income","7",""},{"736","Finished stock movement","Variations des stocks de produits","7 · Sales income","7",""},{"771","Interest income","Intérêts et produits assimilés","7 · Sales income","7",""},{"831","Disposal losses","Charges HAO","8 · Other income/expenses (HAO)","8",""},{"841","Other extraordinary income","Produits HAO","8 · Other income/expenses (HAO)","8",""},{"900","Lot and programme tracking","Comptabilité analytique","9 · Per-lot tracking","9",""}
        };List<Account> out=new ArrayList<>();for(String[] r:rows)out.add(new Account(r[0],r[1],r[2],r[3],r[4],r[5]));return out;
    }
}
