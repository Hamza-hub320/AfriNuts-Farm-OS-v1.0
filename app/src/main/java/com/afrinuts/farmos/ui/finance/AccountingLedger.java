package com.afrinuts.farmos.ui.finance;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.core.content.res.ResourcesCompat;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.ui.BaseHubActivity;
import com.afrinuts.farmos.ui.auth.LoginActivity;
import com.afrinuts.farmos.ui.settings.SettingsActivity;
import com.afrinuts.farmos.ui.users.UsersListActivity;
import com.afrinuts.farmos.ui.farm.FarmDialogStyle;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.utils.*;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.gson.*;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.*;

public abstract class AccountingLedger extends ReverseEntryDialog {
    protected void reconcileIntakeCosts(AccountingCore core){
        AppDatabase db=AppDatabase.getInstance(this);
        for(QualityBatchEntity batch:db.qualityBatchDao().getBatchesByFarmId(farm)){
            if(batch.isCancelled()||batch.isKernel())continue;
            QualityBatchEntity.QualityGrade grade=batch.getIntakeGrade()==null?batch.getQualityGrade():batch.getIntakeGrade();
            boolean accepted=batch.isSaleable()||(grade==QualityBatchEntity.QualityGrade.REJECT&&batch.getPurchasePricePerKgFcfa()>0);
            if(!accepted)continue;
            long rate=batch.getPurchasePricePerKgFcfa();boolean changed=false;
            if(batch.getWeightKg()>0&&rate>0){long amount=Math.round(batch.getWeightKg()*rate);if(batch.getPurchaseAmountFcfa()!=amount){batch.setPurchaseAmountFcfa(amount);changed=true;}}
            if(batch.getBatchNumber()!=null&&batch.getBatchNumber().toUpperCase(Locale.ROOT).startsWith("SIM")&&!batch.isSimulation()){batch.setSimulation(true);changed=true;}
            if(changed){db.qualityBatchDao().update(batch);com.afrinuts.farmos.data.sync.SyncManager.getInstance(this).queueForSync("quality_batch",batch.getId(),com.afrinuts.farmos.data.local.entity.SyncEntity.SyncAction.UPDATE);}
            if(batch.getWeightKg()<=0||rate<=0||batch.getPurchaseAmountFcfa()<=0){if(grade!=QualityBatchEntity.QualityGrade.REJECT)addAttention("INTAKE_PRICE",batch.getBatchNumber(),"Purchase price not typed yet",0,batch.isSimulation());continue;}
            com.afrinuts.farmos.data.local.entity.SupplierEntity supplier=batch.getSupplierId()==null?null:db.supplierDao().getSupplierById(batch.getSupplierId());
            core.postIntake(batch,supplier==null?"":supplier.getName());
        }
    }
    protected void computeStatementAttention(){long debits=0,credits=0;for(AccountingCore.Entry e:accountingEntries)if(!e.simulation)for(JsonElement item:e.lines){JsonObject line=item.getAsJsonObject();debits+=num(line,"debit");credits+=num(line,"credit");}long assets=ledgerBalance("218")+ledgerBalance("281")+Math.max(0,ledgerBalance("311"))+Math.max(0,ledgerBalance("321"))+Math.max(0,ledgerBalance("331"))+Math.max(0,ledgerBalance("361"))+Math.max(0,ledgerBalance("411"))+Math.max(0,ledgerBalance("521"))+Math.max(0,ledgerBalance("571"));long result=0;for(AccountingCore.Account account:accountingAccounts)if(account.code.startsWith("6")||account.code.startsWith("7"))result-=ledgerBalance(account.code);long posted=ledgerBalance("121");if(posted!=0)result=-posted;long owed=Math.max(0,-ledgerBalance("401"))+Math.max(0,-ledgerBalance("162"))+Math.max(0,-ledgerBalance("101"))+Math.max(0,-ledgerBalance("106"))+result;for(AccountingAttentionPolicy.Finding f:AccountingAttentionPolicy.statementDifferences(debits,credits,assets,owed,trialPeriod))addAttention(f.kind,f.reference,f.reason,f.amount,f.sim);}
    protected long ledgerBalance(String code){long n=0;for(AccountingCore.Entry e:accountingEntries)if(!e.simulation)for(JsonElement x:e.lines){JsonObject l=x.getAsJsonObject();if(code.equals(FinanceState.str(l,"code")))n+=num(l,"debit")-num(l,"credit");}return n;}
    protected long positiveSum(Map<String,Long> values){long total=0;for(long value:values.values())if(value>0)total+=value;return total;}
    protected AccountingCore.Account accountByCode(String code){for(AccountingCore.Account account:accountingAccounts)if(code.equals(account.code))return account;return null;}
    protected void exportAccountingPdf(String title){
        if("Trial balance".equals(title)){exportTrialPdf();return;}
        try{android.graphics.pdf.PdfDocument doc=new android.graphics.pdf.PdfDocument();android.graphics.pdf.PdfDocument.PageInfo info=new android.graphics.pdf.PdfDocument.PageInfo.Builder(595,842,1).create();android.graphics.pdf.PdfDocument.Page page=doc.startPage(info);android.graphics.Canvas canvas=page.getCanvas();android.graphics.Paint paint=new android.graphics.Paint(3);paint.setColor(INK);paint.setTextSize(22);canvas.drawText(title,42,54,paint);paint.setTextSize(11);canvas.drawText("AfriNuts Farm OS · January 2027 · SIM excluded",42,78,paint);int y=110;for(AccountingCore.Account a:accountingAccounts){if(y>795)break;long b=ledgerBalance(a.code);if(b==0)continue;canvas.drawText(a.code+" · "+a.name,42,y,paint);canvas.drawText(FinanceDisplay.money(Math.abs(b))+" "+(b>0?"debit":"credit"),400,y,paint);y+=22;}doc.finishPage(page);java.io.File file=new java.io.File(getCacheDir(),"finance-"+title.toLowerCase(Locale.ROOT).replace(' ','-')+".pdf");try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)){doc.writeTo(out);}doc.close();android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".fileprovider",file);startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),"Share accounting statement"));}catch(Exception e){Toast.makeText(this,"Could not export statement",Toast.LENGTH_LONG).show();}
    }
    protected long[] trialPeriodMovement(String code){long opening=0,debits=0,credits=0;java.time.LocalDate start=trialPeriod.startsWith("Year to date")?java.time.LocalDate.of(2027,1,1):trialPeriodStart();java.time.LocalDate end=trialPeriodEnd();for(AccountingCore.Entry entry:accountingEntries){if(entry.simulation)continue;java.time.LocalDate date=java.time.Instant.ofEpochMilli(entry.date).atZone(java.time.ZoneId.systemDefault()).toLocalDate();for(JsonElement item:entry.lines){JsonObject line=item.getAsJsonObject();if(!code.equals(FinanceState.str(line,"code")))continue;long debit=num(line,"debit"),credit=num(line,"credit");if(date.isBefore(start))opening+=debit-credit;else if(!date.isAfter(end)){debits+=debit;credits+=credit;}}}return new long[]{opening,debits,credits,opening+debits-credits};}
    protected java.time.LocalDate trialPeriodStart(){if(trialPeriod.startsWith("Year to date"))return java.time.LocalDate.of(2027,1,1);try{return java.time.YearMonth.parse(trialPeriod,java.time.format.DateTimeFormatter.ofPattern("MMMM uuuu",Locale.ENGLISH)).atDay(1);}catch(Exception ignored){return java.time.LocalDate.of(2027,1,1);}}
    protected String trialPeriodLabel(){return trialPeriod.startsWith("Year to date")?"Year to date 2027":trialPeriod;}
    protected String csvCell(String value){return "\""+String.valueOf(value==null?"":value).replace("\"","\"\"")+"\"";}
    protected void exportTrialSpreadsheet(){
        try{StringBuilder csv=new StringBuilder("Code,Account,SYSCOHADA label,Opening FCFA,Debits FCFA,Credits FCFA,Closing FCFA\n");for(AccountingCore.Account account:accountingAccounts){long[] movement=trialPeriodMovement(account.code);csv.append(csvCell(account.code)).append(',').append(csvCell(account.name)).append(',').append(csvCell(account.label)).append(',').append(movement[0]).append(',').append(movement[1]).append(',').append(movement[2]).append(',').append(movement[3]).append('\n');}java.io.File file=new java.io.File(getCacheDir(),"trial-balance-"+trialPeriodLabel().toLowerCase(Locale.ROOT).replace(' ','-')+".csv");try(java.io.FileOutputStream output=new java.io.FileOutputStream(file)){output.write(csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".fileprovider",file);startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),"Share trial balance spreadsheet"));}catch(Exception e){Toast.makeText(this,"Could not export spreadsheet",Toast.LENGTH_LONG).show();}
    }
    protected void exportTrialPdf(){
        android.graphics.pdf.PdfDocument doc=new android.graphics.pdf.PdfDocument();android.graphics.Paint paint=new android.graphics.Paint(3);paint.setColor(INK);int pageNumber=1,y=0;android.graphics.pdf.PdfDocument.Page page=null;android.graphics.Canvas canvas=null;
        try{for(int index=0;index<accountingAccounts.size();index++){if(page==null||y>780){if(page!=null)doc.finishPage(page);page=doc.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(595,842,pageNumber++).create());canvas=page.getCanvas();paint.setTextSize(21);canvas.drawText("Trial balance",40,48,paint);paint.setTextSize(9);canvas.drawText("AfriNuts Farm OS · "+trialPeriodLabel()+" · "+(isTrialPeriodOpen()?"Provisional":"Final")+" · SIM excluded",40,68,paint);paint.setTextSize(8);canvas.drawText("ACCOUNT",40,96,paint);canvas.drawText("OPENING",245,96,paint);canvas.drawText("DEBIT",320,96,paint);canvas.drawText("CREDIT",390,96,paint);canvas.drawText("CLOSING",475,96,paint);y=116;}AccountingCore.Account account=accountingAccounts.get(index);long[] m=trialPeriodMovement(account.code);String row=account.code+" · "+account.name+" · "+account.label;canvas.drawText(row.length()>54?row.substring(0,51)+"…":row,40,y,paint);canvas.drawText(FinanceDisplay.money(m[0]),245,y,paint);canvas.drawText(FinanceDisplay.money(m[1]),320,y,paint);canvas.drawText(FinanceDisplay.money(m[2]),390,y,paint);canvas.drawText(FinanceDisplay.money(m[3]),475,y,paint);y+=19;}if(page!=null)doc.finishPage(page);java.io.File file=new java.io.File(getCacheDir(),"trial-balance-"+trialPeriodLabel().toLowerCase(Locale.ROOT).replace(' ','-')+".pdf");try(java.io.FileOutputStream output=new java.io.FileOutputStream(file)){doc.writeTo(output);}android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".fileprovider",file);startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),"Share trial balance PDF"));}catch(Exception e){Toast.makeText(this,"Could not export statement",Toast.LENGTH_LONG).show();}finally{doc.close();}
    }
    protected void reloadAccounting(){new Thread(()->{AccountingCore core=new AccountingCore(this,farm);core.seedChart();List<AccountingCore.Account> aa=core.accounts(true);List<AccountingCore.Entry> ee=core.entries(true);runOnUiThread(()->{accountingAccounts.clear();accountingAccounts.addAll(aa);accountingEntries.clear();accountingEntries.addAll(ee);render();});}).start();}
    protected void postSalesToLedger(AccountingCore core,JsonArray saleRows){
        if(saleRows==null)return;
        for(JsonElement element:saleRows){if(!element.isJsonObject())continue;JsonObject sale=element.getAsJsonObject();String saleId=FinanceState.str(sale,"offerId");if(saleId.isEmpty())continue;
            boolean sim=FinanceDisplay.flag(sale,"isSimulation");String buyer=FinanceState.str(sale,"buyerName");String lot=shortLot(sale);long total=FinanceDisplay.number(sale,"totalFcfa");
            String invoice=FinanceState.str(sale,"invoiceNumber");
            if(!invoice.isEmpty()&&total>0){AccountingCore.Entry e=new AccountingCore.Entry();e.journal="VEN";e.date=FinanceDisplay.number(sale,"invoiceAt");if(e.date<=0)e.date=System.currentTimeMillis();e.sourceId="SALE_INVOICE:"+saleId;e.sourceKind="SALE_INVOICE";e.simulation=sim;e.narration="Sale invoiced — "+buyer+" — "+lot;
                String revenueCode=product(sale).toLowerCase(Locale.ROOT).contains("kernel")?"702":"701";String revenueName="702".equals(revenueCode)?"Kernel sales":"Raw cashew sales";String revenueLabel="702".equals(revenueCode)?"Ventes de produits finis":"Ventes de marchandises";
                e.lines.add(ledgerLine("411","Buyers who owe us","Clients · "+buyer,total,0,lot));e.lines.add(ledgerLine(revenueCode,revenueName,revenueLabel,0,total,lot));core.postAutomatic(e);}
            List<JsonObject> events=new ArrayList<>();for(JsonElement ev:FinanceDisplay.array(sale,"events"))if(ev.isJsonObject())events.add(ev.getAsJsonObject());events.sort(Comparator.comparingLong(x->FinanceDisplay.number(x,"createdAt")));
            long netRecorded=0;Map<String,AccountingCore.Entry> posted=new HashMap<>();
            for(JsonObject event:events){String kind=FinanceState.str(event,"kind"),eventId=FinanceState.str(event,"id");if(eventId.isEmpty())continue;
                if("RECEIPT".equals(kind)){long amount=FinanceDisplay.number(event,"amountFcfa");if(amount<=0)continue;long ar=Math.min(amount,Math.max(0,total-netRecorded)),over=amount-ar;AccountingCore.Entry e=new AccountingCore.Entry();e.journal="BAN";e.date=ledgerDate(event,"valueDate");e.sourceId="RECEIPT:"+eventId;e.sourceKind="RECEIPT";e.simulation=sim;e.narration="Receipt recorded — "+buyer+" — bank ref "+FinanceState.str(event,"bankReference");
                    e.lines.add(ledgerLine("521","Bank","Banques · "+FinanceState.str(event,"bankReference"),amount,0,lot));if(ar>0)e.lines.add(ledgerLine("411","Buyers who owe us","Clients · "+buyer,0,ar,lot));if(over>0)e.lines.add(ledgerLine("419","Buyer credit held","Clients créditeurs · "+buyer,0,over,lot));core.postAutomatic(e);netRecorded+=amount;posted.put(eventId,e);
                } else if("RECEIPT_REVERSAL".equals(kind)){String ref=FinanceState.str(event,"reversesId");long amount=FinanceDisplay.number(event,"reversedAmountFcfa");if(amount<=0)continue;AccountingCore.Entry e=new AccountingCore.Entry();e.journal="BAN";e.date=ledgerDate(event,"valueDate");e.sourceId="RECEIPT_REVERSAL:"+eventId;e.sourceKind="RECEIPT_REVERSAL";e.simulation=sim;e.reversesId=ref;e.reason=FinanceState.str(event,"reason");e.narration="Receipt reversal — "+buyer+" — "+e.reason;e.lines.add(ledgerLine("411","Buyers who owe us","Clients · "+buyer,amount,0,lot));e.lines.add(ledgerLine("521","Bank","Banques",0,amount,lot));core.postAutomatic(e);netRecorded=Math.max(0,netRecorded-amount);}
            }
            long dispatched=FinanceDisplay.number(sale,"dispatchedAt");
            if(dispatched>0){JsonArray parts=FinanceDisplay.array(sale,"batches");if(parts.size()==0)addAttention("DISPATCH_DETAILS",lot,"Dispatched with no lot cost details in the ledger",0,sim);
                for(JsonElement partEl:parts){if(!partEl.isJsonObject())continue;JsonObject part=partEl.getAsJsonObject();String batchId=FinanceState.str(part,"batchId");if(batchId.isEmpty())continue;
                    if(core.hasSource("DISPATCH:"+saleId+":"+batchId))continue;
                    QualityBatchEntity batch=AppDatabase.getInstance(this).qualityBatchDao().getBatchByNumber(batchId);boolean kernel=FinanceDisplay.flag(part,"packed")||"KERNEL".equalsIgnoreCase(FinanceState.str(part,"productType"))||(batch!=null&&batch.isKernel());String stock=kernel?"361":"311";long available=core.lotBalance(stock,batchId);if(available<=0){addAttention("DISPATCH_COST",batchId,"Dispatched with no carrying cost in the ledger",0,sim||(batch!=null&&batch.isSimulation()));continue;}
                    double remainingWeight=batch==null?0:batch.getWeightKg();if(batch!=null&&batch.getPurchaseAmountFcfa()>0&&batch.getWeightKg()>0){double carryingRate=(double)batch.getPurchaseAmountFcfa()/batch.getWeightKg();if(carryingRate>0)remainingWeight=(double)available/carryingRate;}double dispatchWeight=0;for(String key:new String[]{"saleWeightKg","packedWeightKg","weightKg","rawWeightKg"}){try{if(part.has(key)&&part.get(key).getAsDouble()>0){dispatchWeight=part.get(key).getAsDouble();break;}}catch(Exception ignored){}}
                    long cost=remainingWeight>0&&dispatchWeight>0&&dispatchWeight<remainingWeight?Math.min(available,Math.round(available*dispatchWeight/remainingWeight)):available;
                    AccountingCore.Entry e=new AccountingCore.Entry();e.journal="OD";e.date=dispatched;e.sourceId="DISPATCH:"+saleId+":"+batchId;e.sourceKind="DISPATCH";e.simulation=sim||(batch!=null&&batch.isSimulation());e.narration="Lot dispatched — "+batchId+" · ledger carrying cost";e.lines.add(ledgerLine("603","Stock sold or used","Variation des stocks",cost,0,batchId));e.lines.add(ledgerLine(stock,kernel?"Packed kernels":"Raw cashew in store",kernel?"Produits finis":"Stocks de marchandises",0,cost,batchId));core.postAutomatic(e);
                }
            }
        }
    }
    protected JsonObject ledgerLine(String code,String name,String label,long debit,long credit,String lot){JsonObject o=new JsonObject();o.addProperty("code",code);o.addProperty("name",name);o.addProperty("label",label);o.addProperty("debit",debit);o.addProperty("credit",credit);o.addProperty("lotRef",lot);if("401".equals(code)||"411".equals(code)){String[] parts=label.split("·",2);o.addProperty("subledgerRef",parts.length==2?parts[1].trim():label);}return o;}
    protected long ledgerDate(JsonObject event,String field){try{String s=FinanceState.str(event,field);if(s.matches("\\d{4}-\\d{2}-\\d{2}"))return LocalDate.parse(s).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();}catch(Exception ignored){}long t=FinanceDisplay.number(event,"createdAt");return t>0?t:System.currentTimeMillis();}
}
