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
        for(String name:new String[]{"All","Receipts","Reversals","Waivers"}){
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
        TextView heading=label("EXPENSE POLICY CHANGES",13,MUTED,true);LinearLayout.LayoutParams headingLp=new LinearLayout.LayoutParams(-1,-2);headingLp.topMargin=dp(16);target.addView(heading,headingLp);
        LinearLayout card=detailCard();LinearLayout.LayoutParams cardLp=new LinearLayout.LayoutParams(-1,-2);cardLp.topMargin=dp(8);target.addView(card,cardLp);card.addView(label("Loading policy changes…",14,MUTED,false));
        new Thread(()->{List<com.google.firebase.firestore.DocumentSnapshot> rows=new ArrayList<>();String failure="";try{com.google.firebase.firestore.QuerySnapshot snap=com.google.android.gms.tasks.Tasks.await(com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(farm)).collection("expense_policy_audit").orderBy("changedAt",com.google.firebase.firestore.Query.Direction.DESCENDING).limit(30).get(),15,java.util.concurrent.TimeUnit.SECONDS);rows=snap.getDocuments();}catch(Exception e){failure="Could not load expense policy changes.";}List<com.google.firebase.firestore.DocumentSnapshot> result=rows;String error=failure;runOnUiThread(()->{if(isFinishing())return;card.removeAllViews();if(!error.isEmpty()){card.addView(label(error,14,MUTED,false));return;}if(result.isEmpty()){card.addView(label("No expense policy changes yet.",14,MUTED,false));return;}for(int i=0;i<result.size();i++){com.google.firebase.firestore.DocumentSnapshot row=result.get(i);if(i>0){View divider=new View(this);divider.setBackgroundColor(0xffe4dac5);card.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));}String targetName=row.getString("target");if(targetName==null)targetName="Expense policy";String kind=row.getString("type");String old=row.getString("oldValue"),next=row.getString("newValue");String actor=row.getString("changedByName");Long at=row.getLong("changedAt");LinearLayout line=row();line.setGravity(Gravity.TOP);line.setPadding(0,dp(11),0,dp(11));ImageView glyph=new ImageView(this);glyph.setImageResource(R.drawable.ic_audit_document);glyph.setColorFilter(GREEN);glyph.setBackground(bg(0xffdcece2,12));glyph.setPadding(dp(9),dp(9),dp(9),dp(9));line.addView(glyph,dp(38),dp(38));LinearLayout copy=column();copy.setPadding(dp(12),0,0,0);copy.addView(label(targetName+(kind==null?"":" · "+kind),15,INK,true));if(old!=null||next!=null)copy.addView(label((old==null?"":old)+" → "+(next==null?"":next),14,MUTED,false));String actorLine=(actor==null?"Chief":actor)+(at==null?"":" · "+new SimpleDateFormat("d MMM yyyy · HH:mm",Locale.ENGLISH).format(new Date(at)));copy.addView(label(actorLine,13,MUTED,false));line.addView(copy,new LinearLayout.LayoutParams(0,-2,1));card.addView(line);}});},"expense-policy-audit-load").start();
    }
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
