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
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.utils.*;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.gson.*;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.*;

public abstract class FinanceAuditScreen extends WhoOwesWhomScreen {
    protected void showAudit(String saleId){
        int index=Arrays.asList(keys).indexOf("FINANCE_AUDIT");
        if(index>=0){
            tabs.selectTab(tabs.getTabAt(index));
            auditSaleId=saleId;auditFilter="All";render();
        }
    }
    protected String auditCategory(String kind){
        if(kind.contains("REVERS"))return "Reversals";
        if((kind.contains("WAIVER")||kind.contains("WAIVED")))return "Waivers";
        if(kind.contains("RECEIPT")&&!kind.contains("ALERT"))return "Receipts";
        return "All";
    }
    protected String auditTitle(String kind){
        switch(kind){
            case "RECEIPT_RECORDED":return "Receipt recorded";
            case "RECEIPT_REVERSED":return "Receipt reversed";
            case "SALE_APPROVED":return "Sale approved";
            case "SALE_REJECTED":return "Sale rejected";
            case "GATE_WAIVER_RECORDED":case "DISPATCH_WAIVED":return "Gate waiver recorded";
            case "DELIVERY_RECORDED":return "Delivery recorded";
            case "DELIVERY_REVERSED":return "Delivery reversed";
            case "DISPATCH_BLOCKED":return "Dispatch blocked";
            case "INVOICE_GENERATED":return "Invoice generated";
            case "INVOICE_ISSUED":return "Invoice issued";
            case "DISPOSAL_LOSS_RECORDED":return "Disposal loss recorded";
            default:
                String text=kind.replace('_',' ').toLowerCase(Locale.ENGLISH);
                return text.isEmpty()?"Finance event":Character.toUpperCase(text.charAt(0))+text.substring(1);
        }
    }
    protected JsonObject auditSource(JsonObject sale,String id){
        if(sale==null||id.isEmpty())return null;
        for(JsonElement e:FinanceDisplay.array(sale,"events"))if(e.isJsonObject()&&id.equals(FinanceState.str(e.getAsJsonObject(),"id")))return e.getAsJsonObject();
        return null;
    }
    protected String auditTime(long millis){
        if(millis<=0)return "";
        return new SimpleDateFormat("d MMM yyyy, HH:mm",Locale.ENGLISH).format(new Date(millis));
    }
    protected String auditMoney(JsonObject event,JsonObject source,JsonObject sale){
        for(JsonObject o:new JsonObject[]{event,source}){
            if(o==null)continue;
            for(String key:new String[]{"amountFcfa","reversedAmountFcfa","totalFcfa","lossFcfa"})
                if(o.has(key)&&!o.get(key).isJsonNull())return money(FinanceDisplay.number(o,key));
        }
        String kind=FinanceState.str(event,"kind");
        if(sale!=null&&(kind.contains("APPROV")||kind.contains("INVOICE")))return money(FinanceDisplay.number(sale,"totalFcfa"));
        return "";
    }
    protected void auditList(String saleId,LinearLayout target){
        String selectedId=saleId!=null?saleId:auditSaleId;
        com.google.android.material.chip.ChipGroup chips=new com.google.android.material.chip.ChipGroup(this);
        chips.setChipSpacingHorizontal(dp(6));chips.setChipSpacingVertical(dp(4));
        for(String name:new String[]{"All","Expenses","Receipts","Reversals","Waivers"}){
            boolean active=auditFilter.equals(name);
            com.google.android.material.chip.Chip chip=new com.google.android.material.chip.Chip(this);
            chip.setText(name);chip.setTextSize(13);chip.setTypeface(ResourcesCompat.getFont(this,R.font.manrope_semibold));
            chip.setTextColor(active?WHITE:MUTED);
            chip.setChipBackgroundColor(android.content.res.ColorStateList.valueOf(active?INK:0xfff7f3eb));
            chip.setChipStrokeColor(android.content.res.ColorStateList.valueOf(0xffe4dac5));
            chip.setChipStrokeWidth(active?0:dp(1));chip.setChipMinHeight(dp(40));
            chip.setEnsureMinTouchTargetSize(false);chip.setCheckable(false);
            chip.setOnClickListener(v->{auditFilter=name;render();});chips.addView(chip);
        }
        target.addView(chips);
        if(chief())addExpensePolicyAudit(target);
        if(selectedId!=null&&!("COMMERCIAL_DIRECTOR".equals(capacity))){
            TextView scope=label("Sale: "+selectedId+"  ·  Show all",13,GREEN,true);
            scope.setOnClickListener(v->{auditSaleId=null;auditFilter="All";render();});target.addView(scope);
        }
        Map<String,JsonObject> saleMap=new HashMap<>();
        for(JsonObject sale:sales())saleMap.put(FinanceState.str(sale,"offerId"),sale);
        List<JsonObject> events=new ArrayList<>();
        for(JsonElement el:FinanceDisplay.array(data,"audit"))if(el.isJsonObject()){
            JsonObject e=el.getAsJsonObject();String id=FinanceState.str(e,"saleId");
            JsonObject sale=saleMap.get(id);
            if("COMMERCIAL_DIRECTOR".equals(capacity) && (sale==null || !sessionManager.getUserUid().equals(FinanceState.str(sale,"createdBy"))))continue;
            if(selectedId!=null&&!selectedId.equals(id))continue;
            if(!"All".equals(auditFilter)&&!auditFilter.equals(auditCategory(FinanceState.str(e,"kind"))))continue;
            events.add(e);
        }
        events.sort((a,b)->Long.compare(FinanceDisplay.number(b,"createdAt"),FinanceDisplay.number(a,"createdAt")));
        if(selectedId==null&&("All".equals(auditFilter)||"Expenses".equals(auditFilter))){addExpenseActivity(target,events,saleMap);return;}
        LinearLayout card=detailCard();
        for(int i=0;i<events.size();i++){
            JsonObject e=events.get(i),sale=saleMap.get(FinanceState.str(e,"saleId"));
            if(i>0){View divider=new View(this);divider.setBackgroundColor(0xffe4dac5);
                card.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));}
            auditRow(card,e,sale);
        }
        if(events.isEmpty())card.addView(label("No audit events match this view.",15,MUTED,false));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.topMargin=dp(10);target.addView(card,cp);
    }

    private void addExpensePolicyAudit(LinearLayout target){
        if(!"All".equals(auditFilter)&&!"Expenses".equals(auditFilter))return;
        TextView heading=label("EXPENSE POLICY CHANGES",13,MUTED,true);LinearLayout.LayoutParams headingLp=new LinearLayout.LayoutParams(-1,-2);headingLp.topMargin=dp(16);target.addView(heading,headingLp);
        LinearLayout card=detailCard();LinearLayout.LayoutParams cardLp=new LinearLayout.LayoutParams(-1,-2);cardLp.topMargin=dp(8);target.addView(card,cardLp);card.addView(label("Loading policy changes…",14,MUTED,false));
        new Thread(()->{List<com.google.firebase.firestore.DocumentSnapshot> rows=new ArrayList<>();String failure="";try{com.google.firebase.firestore.QuerySnapshot snap=com.google.android.gms.tasks.Tasks.await(com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm)).collection("expense_policy_audit").orderBy("changedAt",com.google.firebase.firestore.Query.Direction.DESCENDING).limit(30).get(),15,java.util.concurrent.TimeUnit.SECONDS);rows=snap.getDocuments();}catch(Exception e){failure="Could not load expense policy changes.";}List<com.google.firebase.firestore.DocumentSnapshot> result=rows;String error=failure;runOnUiThread(()->{if(isFinishing())return;card.removeAllViews();if(!error.isEmpty()){card.addView(label(error,14,MUTED,false));return;}if(result.isEmpty()){card.addView(label("No expense policy changes yet.",14,MUTED,false));return;}for(int i=0;i<result.size();i++){com.google.firebase.firestore.DocumentSnapshot row=result.get(i);if(i>0){View divider=new View(this);divider.setBackgroundColor(0xffe4dac5);card.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));}String targetName=row.getString("target");String old=row.getString("oldValue"),next=row.getString("newValue");String actor=row.getString("changedByName");Long at=row.getLong("changedAt");String title=policyAuditTitle(row.getString("type"),targetName,old,next);String diff=policyAuditDiff(row.getString("type"),old,next);LinearLayout line=row();line.setGravity(Gravity.TOP);line.setPadding(0,dp(11),0,dp(11));ImageView glyph=new ImageView(this);glyph.setImageResource(R.drawable.ic_audit_document);glyph.setColorFilter(GREEN);glyph.setBackground(bg(0xffdcece2,12));glyph.setPadding(dp(9),dp(9),dp(9),dp(9));line.addView(glyph,dp(38),dp(38));LinearLayout copy=column();copy.setPadding(dp(12),0,0,0);copy.addView(label(title,15,INK,true));if(!diff.isEmpty())copy.addView(label(diff,14,MUTED,false));String actorLine=(actor==null||actor.trim().isEmpty()?"Chief":actor)+(at==null?"":" · "+new SimpleDateFormat("d MMM yyyy · HH:mm",Locale.ENGLISH).format(new Date(at)));copy.addView(label(actorLine,13,MUTED,false));line.addView(copy,new LinearLayout.LayoutParams(0,-2,1));card.addView(line);}});},"expense-policy-audit-load").start();
    }
    private String policyAuditTitle(String type,String target,String old,String next){String name=ExpensePolicy.label(target);if("category".equalsIgnoreCase(type)){try{JsonObject value=JsonParser.parseString(next==null?"{}":next).getAsJsonObject();String saved=value.has("name")?value.get("name").getAsString():"";if(!saved.isEmpty())name=saved;}catch(Exception ignored){}return (old==null||old.isEmpty()?"Expense category created":"Expense category updated")+" · "+name;}return "Expense policy updated · "+("receipt".equalsIgnoreCase(target)?"Receipt threshold":"supplier".equalsIgnoreCase(target)?"Supplier requirement":"auto".equalsIgnoreCase(target)?"Auto-approval threshold":"single".equalsIgnoreCase(target)?"Single-approval threshold":"capital".equalsIgnoreCase(target)?"Capital treatment":"Expense policy");}
    private String policyAuditDiff(String type,String old,String next){if("category".equalsIgnoreCase(type)){try{JsonObject before=old==null||old.isEmpty()?new JsonObject():JsonParser.parseString(old).getAsJsonObject();JsonObject after=JsonParser.parseString(next==null?"{}":next).getAsJsonObject();List<String> changes=new ArrayList<>();String[] fields={"accountCode","lotAllocatable","evidenceRequired","autoApprovalEnabled","active","recorderScopes","travelRates"};String[] labels={"Ledger account","Lot allocation","Receipt required","Auto-approval","Active","Recorder roles","Travel rates"};for(int i=0;i<fields.length;i++){JsonElement a=before.get(fields[i]),b=after.get(fields[i]);if(Objects.equals(a,b))continue;String left=plainPolicyValue(fields[i],a),right=plainPolicyValue(fields[i],b);changes.add(labels[i]+(left.isEmpty()?": "+right:": "+left+" → "+right));}return String.join(" · ",changes);}catch(Exception ignored){return "Policy details updated";}}if(old==null&&next==null)return "";return policyCurrencyValue(old)+" → "+policyCurrencyValue(next)+" FCFA";}
    private String policyCurrencyValue(String value){if(value==null)return "";return value.trim().replaceFirst("(?i)\\s*FCFA\\s*$","").trim();}
    private String plainPolicyValue(String field,JsonElement value){if(value==null||value.isJsonNull())return "";try{if(value.isJsonPrimitive()&&value.getAsJsonPrimitive().isBoolean())return value.getAsBoolean()?"Yes":"No";if("recorderScopes".equals(field)&&value.isJsonArray()){List<String> names=new ArrayList<>();for(JsonElement e:value.getAsJsonArray())names.add(RecurringRecorderRoles.label(e.getAsString()));return names.isEmpty()?"None":""+String.join(", ",names)+" and chiefs";}if("travelRates".equals(field)&&value.isJsonObject()){List<String> rates=new ArrayList<>();for(Map.Entry<String,JsonElement> e:value.getAsJsonObject().entrySet())rates.add(e.getKey()+" · "+money(e.getValue().getAsLong()));return String.join(", ",rates);}return value.isJsonPrimitive()?policyCurrencyValue(value.getAsString()):"Updated";}catch(Exception ignored){return "Updated";}}
    private void addExpenseActivity(LinearLayout target,List<JsonObject> saleEvents,Map<String,JsonObject> saleMap){
        TextView heading=label("ACTIVITY · newest first",13,MUTED,true);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=dp(16);target.addView(heading,hp);
        LinearLayout card=detailCard();LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.topMargin=dp(8);target.addView(card,cp);card.addView(label("Loading activity…",14,MUTED,false));
        new Thread(()->{List<AuditTimelineItem> events=new ArrayList<>();for(JsonObject event:saleEvents)events.add(new AuditTimelineItem(event,saleMap.get(FinanceState.str(event,"saleId")),null,FinanceDisplay.number(event,"createdAt")));try{AppDatabase db=AppDatabase.getInstance(this);Map<String,ExpenseCategoryEntity> categories=new HashMap<>();for(ExpenseCategoryEntity c:db.expenseCategoryDao().forFarm(farm))categories.put(c.key,c);Map<String,String> names=new HashMap<>();for(com.afrinuts.farmos.data.local.entity.UserEntity u:db.userDao().getAllUsers())if(u.getUid()!=null)names.put(u.getUid(),u.getName());for(ExpenseRecordEntity expense:db.expenseRecordDao().byFarm(farm)){if(!chief()&&!sessionManager.getUserUid().equals(expense.recorderUid))continue;String category=ExpensePolicy.label(expense.categoryKey,categories.get(expense.categoryKey));for(JsonElement el:ExpenseHistory.parse(expense.historyJson))if(el.isJsonObject()){JsonObject e=el.getAsJsonObject();String kind=FinanceState.str(e,"type");String title=expenseEventTitle(kind);if(title.isEmpty())continue;String uid=FinanceState.str(e,"uid");String actor=resolveExpenseActor(expense,uid,FinanceState.str(e,"actorName"),FinanceState.str(e,"capacity"),names);ExpenseAuditEvent activity=new ExpenseAuditEvent(expense,category,title,FinanceDisplay.number(e,"at"),uid,actor,FinanceState.str(e,"capacity"),FinanceState.str(e,"reason"),"");events.add(new AuditTimelineItem(null,null,activity,activity.at));}if(expense.autoApproved&&expense.autoReviewReviewedAt>0){String uid=expense.autoReviewReviewedBy;String actor=resolveExpenseActor(expense,uid,"","Chief",names);ExpenseAuditEvent activity=new ExpenseAuditEvent(expense,category,"Chief review marked",expense.autoReviewReviewedAt,uid,actor,"Chief","","");events.add(new AuditTimelineItem(null,null,activity,activity.at));}}
            for(ExpensePaymentEntity payment:db.expensePaymentDao().forFarm(farm)){ExpenseRecordEntity expense=db.expenseRecordDao().get(farm,payment.expenseId);if(expense==null||(!chief()&&!sessionManager.getUserUid().equals(expense.recorderUid)))continue;String category=ExpensePolicy.label(expense.categoryKey,categories.get(expense.categoryKey));String actor=resolveExpenseActor(expense,payment.recordedByUid,"",payment.recordedByCapacity,names);ExpenseAuditEvent activity=new ExpenseAuditEvent(expense,category,"Payment recorded",payment.createdAt,payment.recordedByUid,actor,payment.recordedByCapacity,"",payment.id);events.add(new AuditTimelineItem(null,null,activity,activity.at));if(payment.reversalOfId!=null&&!payment.reversalOfId.isEmpty()){ExpenseAuditEvent reversed=new ExpenseAuditEvent(expense,category,"Payment reversed",payment.updatedAt,payment.recordedByUid,actor,payment.recordedByCapacity,"",payment.id);events.add(new AuditTimelineItem(null,null,reversed,reversed.at));}}
            }catch(Exception ignored){}events.sort((a,b)->Long.compare(b.at,a.at));List<AuditTimelineItem> result=events;runOnUiThread(()->{if(isFinishing())return;card.removeAllViews();if(result.isEmpty()){card.addView(label("No audit events match this view.",15,MUTED,false));return;}for(int i=0;i<result.size();i++){AuditTimelineItem item=result.get(i);if(i>0){View divider=new View(this);divider.setBackgroundColor(0xffe4dac5);card.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));}if(item.expenseEvent==null){auditRow(card,item.event,item.sale);continue;}ExpenseAuditEvent e=item.expenseEvent;LinearLayout row=row();row.setGravity(Gravity.TOP);row.setPadding(0,dp(10),0,dp(10));ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.ic_audit_document);icon.setColorFilter(GREEN);icon.setBackground(bg(0xffdcece2,12));icon.setPadding(dp(9),dp(9),dp(9),dp(9));row.addView(icon,dp(38),dp(38));LinearLayout copy=column();copy.setPadding(dp(12),0,0,0);copy.addView(label(e.title,15,INK,true));copy.addView(label(e.category+" · "+money(e.expense.amountTtc)+" · "+(e.expense.payeeName==null||e.expense.payeeName.trim().isEmpty()?"Payee not recorded":e.expense.payeeName),13,MUTED,false));String capacity=RecurringRecorderRoles.label(e.capacity);String actor=e.actor.isEmpty()?(e.uid.startsWith("system:")?"Farm OS":capacity.isEmpty()?"Expense recorder":capacity):e.actor;String meta=actor+(capacity.isEmpty()||capacity.equalsIgnoreCase(actor)?"":" · "+capacity)+(e.at<=0?"":" · "+auditTime(e.at));copy.addView(label(meta,12,MUTED,false));if(!e.reason.isEmpty())copy.addView(label("Reason: “"+e.reason+"”",12,MUTED,false));row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));row.setOnClickListener(v->ExpenseDetailScreen.show((FinanceHubActivity)this,e.expense,null));card.addView(row);}});},"expense-audit-activity").start();
    }
    private String resolveExpenseActor(ExpenseRecordEntity expense,String uid,String historyName,String capacity,Map<String,String> names){
        String name=historyName==null?"":historyName.trim();
        if(!name.isEmpty())return name;
        name=names.get(uid);
        if(name!=null&&!name.trim().isEmpty())return name.trim();
        name=storedExpenseActorName(expense.historyJson,uid);
        if(name.isEmpty())name=storedExpenseActorName(expense.approvalsJson,uid);
        if(!name.isEmpty())return name;
        String role=RecurringRecorderRoles.label(capacity);
        if(!role.isEmpty())return role;
        return uid==null||uid.isEmpty()?"Farm OS":"Expense recorder";
    }
    private String storedExpenseActorName(String json,String uid){
        if(uid==null||uid.isEmpty())return "";
        try{JsonArray rows=JsonParser.parseString(json==null?"[]":json).getAsJsonArray();for(JsonElement row:rows){if(!row.isJsonObject())continue;JsonObject value=row.getAsJsonObject();if(!uid.equals(FinanceState.str(value,"uid")))continue;for(String key:new String[]{"actorName","recorderName","approverName","displayName","name"}){String name=FinanceState.str(value,key).trim();if(!name.isEmpty())return name;}}}catch(Exception ignored){}
        return "";
    }
    private String expenseEventTitle(String kind){switch(kind){case "APPROVED":case "APPROVAL_STEP":return "Expense approved";case "AUTO_APPROVED":return "Auto-approved";case "RETURNED":return "Expense returned";case "REJECTED":return "Expense rejected";case "REVERSED":return "Expense reversed";case "WITHDRAWN":return "Expense withdrawn";case "DISCARDED":return "Draft discarded";case "SUBMITTED":case "RESUBMITTED":return "Expense submitted";case "RECORDED":return "Expense recorded";default:return "";}}
    private static final class ExpenseAuditEvent{final com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity expense;final String category,title,uid,actor,capacity,reason,paymentId;final long at;ExpenseAuditEvent(com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity e,String c,String t,long time,String id,String actorName,String role,String why,String payment){expense=e;category=c;title=t;at=time;uid=id==null?"":id;actor=actorName==null?"":actorName;capacity=role==null?"":role;reason=why==null?"":why;paymentId=payment==null?"":payment;}}
    private static final class AuditTimelineItem{final JsonObject event,sale;final ExpenseAuditEvent expenseEvent;final long at;AuditTimelineItem(JsonObject e,JsonObject s,ExpenseAuditEvent x,long time){event=e;sale=s;expenseEvent=x;at=time;}}
    protected void auditRow(LinearLayout card,JsonObject event,JsonObject sale){
        String kind=FinanceState.str(event,"kind"),category=auditCategory(kind);
        JsonObject source=auditSource(sale,FinanceState.str(event,"sourceId"));
        boolean reverse=kind.contains("REVERS"),waiver=(kind.contains("WAIVER")||kind.contains("WAIVED")),receipt="Receipts".equals(category);
        int icon=reverse?R.drawable.ic_audit_reverse:waiver||kind.contains("BLOCKED")?R.drawable.ic_audit_warning:receipt?R.drawable.ic_audit_receipt:
            kind.contains("APPROV")?R.drawable.ic_audit_shield:R.drawable.ic_audit_document;
        int tint=reverse?0xffb3402a:waiver||kind.contains("BLOCKED")?0xff80601d:GREEN;
        int tintBg=reverse?RED:waiver||kind.contains("BLOCKED")?BUTTON_SAND:0xffdcece2;
        LinearLayout line=row();line.setGravity(Gravity.TOP);line.setPadding(0,dp(12),0,dp(12));
        ImageView glyph=new ImageView(this);glyph.setImageResource(icon);glyph.setColorFilter(tint);
        glyph.setBackground(bg(tintBg,12));glyph.setPadding(dp(9),dp(9),dp(9),dp(9));
        line.addView(glyph,dp(38),dp(38));
        LinearLayout text=column();text.setPadding(dp(12),0,0,0);
        String title=auditTitle(kind);
        String receiptType=FinanceState.str(event,"receiptType");
        if(receipt&&("upfront".equalsIgnoreCase(receiptType)||"balance".equalsIgnoreCase(receiptType)))title+=" — "+receiptType.toLowerCase(Locale.ENGLISH);
        text.addView(label(title,16,INK,true));
        if(kind.equals("INVOICE_ISSUED") && !FinanceState.str(event,"invoiceNumber").isEmpty())
            text.addView(label(FinanceState.str(event,"invoiceNumber"),14,MUTED,false));
        String lot=sale==null?FinanceState.str(event,"saleId"):shortLot(sale);
        String buyer=sale==null?FinanceState.str(event,"buyerName"):FinanceState.str(sale,"buyerName");
        text.addView(label(joined(lot,buyer,auditMoney(event,source,sale)),14,MUTED,false));
        if(reverse && source!=null){
            JsonObject original=auditSource(sale,FinanceState.str(source,"reversesId"));
            if(original!=null){
                String before=FinanceState.str(original,"bankReference");
                String after=FinanceState.str(event,"newBankReference");
                if(!before.isEmpty())text.addView(label("Before: ref "+before+(after.isEmpty()?"":" → After: ref "+after),14,MUTED,false));
            }
        }
        String evidence=joined(FinanceState.str(event,"bankReference").isEmpty()?"":"Bank ref "+FinanceState.str(event,"bankReference"),
            FinanceState.str(event,"valueDate").isEmpty()?"":"value date "+displayWhen(event,"valueDate"));
        if(!evidence.isEmpty())text.addView(label(evidence,14,MUTED,false));
        String actor=FinanceState.str(event,"actorName"),capacityName=FinanceState.str(event,"capacity");
        String actorLine=joined(actor+(capacityName.isEmpty()?"":" ("+capacityName+")"),auditTime(FinanceDisplay.number(event,"createdAt")));
        TextView actorText=label(actorLine,14,MUTED,false);
        if(!actor.isEmpty()){
            android.text.SpannableString styled=new android.text.SpannableString(actorLine);
            styled.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),0,actor.length()+(capacityName.isEmpty()?0:capacityName.length()+3),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            actorText.setText(styled);
        }
        text.addView(actorText);
        String reason=FinanceState.str(event,"reason");
        if(!reason.isEmpty())text.addView(label("Reason: “"+reason+"”",14,MUTED,false));
        line.addView(text,new LinearLayout.LayoutParams(0,-2,1));card.addView(line);
        if(sale!=null)line.setOnClickListener(v->detail(sale,kind));
    }
}
