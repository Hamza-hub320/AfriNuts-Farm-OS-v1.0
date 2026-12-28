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
    public static long purchaseRate(Context context,long farm,QualityBatchEntity.QualityGrade grade){
        String key=grade==QualityBatchEntity.QualityGrade.PREMIUM?"premium":grade==QualityBatchEntity.QualityGrade.STANDARD?"standard":grade==QualityBatchEntity.QualityGrade.REJECT?"reject":"";
        if(key.isEmpty())return 0;long seed=grade==QualityBatchEntity.QualityGrade.PREMIUM?500:grade==QualityBatchEntity.QualityGrade.STANDARD?450:350;
        return context.getApplicationContext().getSharedPreferences("f2_accounting_"+farm,Context.MODE_PRIVATE).getLong("intake_"+key,seed);
    }
    public static void setPurchaseRate(Context context,long farm,QualityBatchEntity.QualityGrade grade,long rate){
        if(rate<=0)throw new IllegalArgumentException("Price must be greater than zero.");SessionManager s=new SessionManager(context);String capacity=AccessMap.financeCapacity(s.getUserRole(),s.getBusinessRoles());if(!"CEO".equals(capacity)&&!"CFO".equals(capacity))throw new SecurityException("CFO or CEO required");
        String key=grade==QualityBatchEntity.QualityGrade.PREMIUM?"premium":grade==QualityBatchEntity.QualityGrade.STANDARD?"standard":grade==QualityBatchEntity.QualityGrade.REJECT?"reject":"";if(key.isEmpty())throw new IllegalArgumentException("Choose a supported intake grade.");context.getApplicationContext().getSharedPreferences("f2_accounting_"+farm,Context.MODE_PRIVATE).edit().putLong("intake_"+key,rate).apply();
    }
    public void postIntake(QualityBatchEntity batch,String supplierName){
        if(batch==null||batch.getBatchNumber()==null||batch.getBatchNumber().isEmpty()||batch.getWeightKg()<=0||batch.getPurchasePricePerKgFcfa()<=0||batch.getPurchaseAmountFcfa()<=0)return;
        String id=String.valueOf(batch.getId()),lot=batch.getBatchNumber();long updated=batch.getUpdatedAt()>0?batch.getUpdatedAt():batch.getCreatedAt();
        String base="INTAKE:"+id;Entry original=source(base);String grade=batch.getIntakeGrade()==null?"Not graded":batch.getIntakeGrade().name();String note="Intake accepted — "+lot+" · "+grade+" · KOR "+Math.round(batch.getKorGPerKg())+" g/kg · "+Math.round(batch.getWeightKg())+" kg × "+batch.getPurchasePricePerKgFcfa()+" FCFA/kg";
        Entry prior=original;for(Entry candidate:entries(true))if(candidate.sourceId!=null&&candidate.sourceId.startsWith("INTAKE_CORRECTED:"+id+":" )&&(prior==null||candidate.date>prior.date))prior=candidate;
        if(prior!=null&&prior.total==batch.getPurchaseAmountFcfa()&&prior.narration.equals(note))return;
        if(prior!=null){String version=updated+":"+batch.getPurchaseAmountFcfa()+":"+grade;Entry reversal=new Entry();reversal.journal="OD";reversal.date=updated;reversal.sourceId="INTAKE_CORRECTION_REV:"+id+":"+version;reversal.sourceKind="INTAKE_CORRECTION_REVERSAL";reversal.simulation=batch.isSimulation()||lot.toUpperCase(Locale.ROOT).startsWith("SIM");reversal.reversesId=prior.id;reversal.reason="Corrected intake QC for "+lot;reversal.narration="Intake cost reversed — "+lot+" · "+reversal.reason;
            for(JsonElement line:prior.lines){JsonObject p=line.getAsJsonObject();JsonObject reversed=p.deepCopy();reversed.addProperty("debit",num(p,"credit"));reversed.addProperty("credit",num(p,"debit"));reversal.lines.add(reversed);}postAutomatic(reversal);
        }
        Entry e=new Entry();e.journal="ACH";e.date=updated;e.sourceId=prior==null?base:"INTAKE_CORRECTED:"+id+":"+updated+":"+batch.getPurchaseAmountFcfa()+":"+grade;e.sourceKind=prior==null?"INTAKE":"INTAKE_CORRECTION";e.simulation=batch.isSimulation()||lot.toUpperCase(Locale.ROOT).startsWith("SIM");e.narration=note+(supplierName==null||supplierName.isEmpty()?"":" · supplier "+supplierName);
        String programme=com.afrinuts.farmos.ui.plant.WarehouseProgramme.of(batch);JsonObject debit=ledgerLine("311","Raw cashew in store","Stocks de marchandises",batch.getPurchaseAmountFcfa(),0,lot);debit.addProperty("programme",programme);JsonObject credit=ledgerLine("401","We owe suppliers","Fournisseurs · "+(batch.getSupplierId()==null?"unknown":batch.getSupplierId()),0,batch.getPurchaseAmountFcfa(),lot);credit.addProperty("subledgerRef",batch.getSupplierId()==null?"unknown":String.valueOf(batch.getSupplierId()));credit.addProperty("programme",programme);e.lines.add(debit);e.lines.add(credit);postAutomatic(e);
    }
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
