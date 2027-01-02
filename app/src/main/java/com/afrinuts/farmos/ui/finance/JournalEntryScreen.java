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

public abstract class JournalEntryScreen extends JournalListScreen {
    protected void journalEntryTopBar(){FrameLayout more=financeAccountingTopBar(journalEntrySticky,"Journal entry",19,"Back to journals","Journal entry actions",v->{if(!((FinanceHubActivity)this).returnFromExpenseJournal()){accountingRoute="JOURNALS";render();}},v->showJournalEntryMenu(v));LinearLayout bar=(LinearLayout)more.getParent();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);bar.setLayoutParams(lp);}
    protected void addTrialMenuItem(LinearLayout panel,String text,Runnable action){TextView item=label(text,14,INK,true);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(14),0,dp(14),0);item.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x180e6b3c),bg(0x00000000,12),null));item.setOnClickListener(v->action.run());panel.addView(item,new LinearLayout.LayoutParams(-1,dp(44)));}
    protected void showJournalEntryMenu(View anchor){
        AccountingCore.Entry e=findEntry(selectedEntryId);if(e==null)return;
        LinearLayout panel=column();panel.setPadding(dp(6),dp(6),dp(6),dp(6));GradientDrawable surface=bg(WHITE,18);surface.setStroke(dp(1),0xffe4dac5);panel.setBackground(surface);
        PopupWindow popup=new PopupWindow(panel,dp(200),-2,true);popup.setBackgroundDrawable(surface);popup.setOutsideTouchable(true);popup.setElevation(dp(8));
        TextView item=label(entryAlreadyReversed(e)?"Entry already reversed":"Reverse entry",15,entryAlreadyReversed(e)?MUTED:0xffb3402a,true);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(14),0,dp(14),0);
        item.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x18b3402a),bg(0x00000000,12),null));
        if(!entryAlreadyReversed(e)&&e.reversesId.isEmpty()&&chief())item.setOnClickListener(v->{popup.dismiss();reverseEntryDialog(e);});
        panel.addView(item,new LinearLayout.LayoutParams(-1,dp(48)));popup.showAsDropDown(anchor,anchor.getWidth()-dp(200),dp(4));
    }
    protected boolean entryAlreadyReversed(AccountingCore.Entry e){for(AccountingCore.Entry candidate:accountingEntries)if(e.id.equals(candidate.reversesId))return true;return false;}
    protected AccountingCore.Entry reversalFor(AccountingCore.Entry e){for(AccountingCore.Entry candidate:accountingEntries)if(e.id.equals(candidate.reversesId))return candidate;return null;}
    protected void entryScreen(){
        AccountingCore.Entry e=findEntry(selectedEntryId);if(e==null){content.addView(cardText(loaded?"Entry not found.":"Loading journal entry…",WHITE));return;}
        String displayNumber=e.number==null||e.number.isEmpty()?"Number pending sync":e.number;
        LinearLayout hero=card(WHITE);hero.setPadding(dp(18),dp(18),dp(18),dp(18));LinearLayout identity=row();identity.setGravity(Gravity.CENTER_VERTICAL);
        TextView badge=label(e.journal==null?"OD":e.journal,15,GREEN,true);badge.setGravity(Gravity.CENTER);badge.setBackground(bg(0xffe1efe6,999));identity.addView(badge,dp(58),dp(58));
        LinearLayout heroText=column();heroText.setPadding(dp(12),0,0,0);heroText.addView(label(entryTitle(e),20,INK,true));
        String date=new SimpleDateFormat("d MMM yyyy",Locale.ENGLISH).format(new Date(e.date));String period=new SimpleDateFormat("MMMM",Locale.ENGLISH).format(new Date(e.date));
        heroText.addView(label(displayNumber+" · "+date,14,MUTED,false));heroText.addView(label(period+" "+(isOpenPeriod(e.date)?"open":"period"),14,MUTED,false));identity.addView(heroText,new LinearLayout.LayoutParams(0,-2,1));hero.addView(identity);
        LinearLayout pills=column();LinearLayout.LayoutParams pillsLp=new LinearLayout.LayoutParams(-1,-2);pillsLp.topMargin=dp(14);
        TextView postedPill=detailPill(e.manual?"Manual · typed by "+(e.actor==null?"chief":e.actor):"Posted automatically",GREEN,0xffe1efe6,false);pills.addView(postedPill,new LinearLayout.LayoutParams(-2,-2));
        String context=journalEntryContext(e);if(!context.isEmpty()){TextView lotPill=detailPill(context,MUTED,WHITE,true);String ref=journalFullLot(e);if(!ref.isEmpty()){lotPill.setClickable(true);lotPill.setOnClickListener(v->{marginFilter="Sold lots";marginQuery=ref;accountingRoute="MARGIN_LIST";render();});}LinearLayout.LayoutParams lotLp=new LinearLayout.LayoutParams(-2,-2);lotLp.topMargin=dp(8);pills.addView(lotPill,lotLp);}hero.addView(pills,pillsLp);content.addView(hero);

        LinearLayout lines=card(WHITE);lines.setPadding(dp(16),dp(16),dp(16),dp(16));LinearLayout lineHead=row();lineHead.setGravity(Gravity.CENTER_VERTICAL);lineHead.addView(label("Lines",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));lineHead.addView(label("FCFA",14,MUTED,true));lines.addView(lineHead);
        LinearLayout columns=row();columns.setGravity(Gravity.CENTER_VERTICAL);columns.setPadding(0,dp(10),0,dp(8));columns.addView(label("ACCOUNT",11,MUTED,true),new LinearLayout.LayoutParams(0,-2,5));TextView debitHead=label("DEBIT",11,MUTED,true);debitHead.setGravity(Gravity.RIGHT);columns.addView(debitHead,new LinearLayout.LayoutParams(0,-2,3));TextView creditHead=label("CREDIT",11,MUTED,true);creditHead.setGravity(Gravity.RIGHT);columns.addView(creditHead,new LinearLayout.LayoutParams(0,-2,3));lines.addView(columns);addJournalRule(lines,false);
        long dr=0,cr=0;int lineIndex=0;for(JsonElement el:e.lines){JsonObject l=el.getAsJsonObject();long d=num(l,"debit"),c=num(l,"credit");dr+=d;cr+=c;LinearLayout line=row();line.setGravity(Gravity.TOP);line.setPadding(0,dp(9),0,dp(9));
            LinearLayout account=column();LinearLayout accountTitle=row();accountTitle.setGravity(Gravity.TOP);String code=FinanceState.str(l,"code");accountTitle.addView(codePill(code));TextView accountName=label(FinanceState.str(l,"name"),14,INK,true);LinearLayout.LayoutParams nameLp=new LinearLayout.LayoutParams(0,-2,1);nameLp.leftMargin=dp(4);accountTitle.addView(accountName,nameLp);account.addView(accountTitle);String sysco=journalLineLabel(e,l);if(!sysco.isEmpty())account.addView(label(sysco,11,MUTED,false));String sub=FinanceState.str(l,"subledgerRef"),lineLot=FinanceState.str(l,"lotRef");String party=supplierDisplayName(sub);if(!party.isEmpty()&&!sysco.contains(party))account.addView(label("Party · "+party,11,MUTED,false));if(!lineLot.isEmpty())account.addView(label("Lot · "+shortAccountRef(lineLot),11,MUTED,false));
            line.addView(account,new LinearLayout.LayoutParams(0,-2,5));TextView debit=label(d==0?"—":FinanceDisplay.money(d),14,INK,true);debit.setGravity(Gravity.RIGHT|Gravity.TOP);line.addView(debit,new LinearLayout.LayoutParams(0,-2,3));TextView credit=label(c==0?"—":FinanceDisplay.money(c),14,INK,true);credit.setGravity(Gravity.RIGHT|Gravity.TOP);line.addView(credit,new LinearLayout.LayoutParams(0,-2,3));lines.addView(line);lineIndex++;addJournalRule(lines,lineIndex==e.lines.size());
        }
        LinearLayout total=row();total.setGravity(Gravity.CENTER_VERTICAL);total.setPadding(0,dp(10),0,dp(4));total.addView(label("Total",14,INK,true),new LinearLayout.LayoutParams(0,-2,5));TextView drText=label(FinanceDisplay.money(dr),13,INK,true);drText.setGravity(Gravity.RIGHT);total.addView(drText,new LinearLayout.LayoutParams(0,-2,3));TextView crText=label(FinanceDisplay.money(cr),13,INK,true);crText.setGravity(Gravity.RIGHT);total.addView(crText,new LinearLayout.LayoutParams(0,-2,3));lines.addView(total);
        boolean balanced=dr==cr;long difference=Math.abs(dr-cr);String balanceText=balanced?"Balanced — debits equal credits. An unbalanced entry cannot save.":(dr>cr?"Credits are "+FinanceDisplay.money(difference)+" short.":"Debits are "+FinanceDisplay.money(difference)+" short.");
        LinearLayout balance= row();balance.setGravity(Gravity.CENTER_VERTICAL);balance.setPadding(dp(14),dp(12),dp(14),dp(12));balance.setBackground(bg(balanced?0xffe1efe6:0xfff8e4dd,18));if(balanced){ImageView check=new ImageView(this);check.setImageResource(R.drawable.ic_balance_check);check.setScaleType(ImageView.ScaleType.FIT_CENTER);LinearLayout.LayoutParams checkLp=new LinearLayout.LayoutParams(dp(24),dp(24));checkLp.rightMargin=dp(10);balance.addView(check,checkLp);}TextView balanceTextView=label(balanceText,14,balanced?GREEN:0xffb3402a,true);balanceTextView.setGravity(Gravity.CENTER_VERTICAL);balance.addView(balanceTextView,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams balanceLp=new LinearLayout.LayoutParams(-1,-2);balanceLp.topMargin=dp(12);lines.addView(balance,balanceLp);content.addView(lines);

        LinearLayout trace=card(WHITE);trace.setPadding(dp(16),dp(16),dp(16),dp(16));trace.addView(label("Where it came from",18,INK,true));
        addEntryTraceRow(trace,"Source event",entrySourceText(e));addEntryTraceRow(trace,"Narration",journalNarration(e));addEntryTraceRow(trace,"Posted by",(e.actor==null||e.actor.isEmpty()?"Farm OS":e.actor)+(e.capacity==null||e.capacity.isEmpty()?"":" · "+e.capacity));addEntryTraceRow(trace,"Posted at",e.postedAt>0?new SimpleDateFormat("d MMM yyyy · HH:mm",Locale.ENGLISH).format(new Date(e.postedAt)):"Time not recorded",e.reversesId.length()>0||reversalFor(e)!=null);
        if(!e.reversesId.isEmpty())addEntryTraceRow(trace,"Reverses",entryNumber(findEntry(e.reversesId))+" · "+(e.reason==null?"":e.reason),false);else{AccountingCore.Entry reversal=reversalFor(e);if(reversal!=null)addEntryTraceRow(trace,"Reversed by",entryNumber(reversal)+" · "+(reversal.reason==null?"":reversal.reason),false);}
        content.addView(trace);
        LinearLayout actions=row();actions.setGravity(Gravity.CENTER_VERTICAL);boolean saleLinked="SALE_INVOICE".equals(e.sourceKind);String lotReference=journalFullLot(e);
        if(saleLinked||!lotReference.isEmpty()){TextView view=screen5Action(saleLinked?"View sale":"View lot",false,()->{if(saleLinked)openSaleFromEntry(e);else openLotFromEntry(lotReference);});actions.addView(view,new LinearLayout.LayoutParams(0,dp(56),1));}
        if(chief()&&e.reversesId.isEmpty()&&!entryAlreadyReversed(e)){TextView reverse=screen5Action("Reverse entry",true,()->reverseEntryDialog(e));LinearLayout.LayoutParams reverseLp=new LinearLayout.LayoutParams(0,dp(56),1);if(actions.getChildCount()>0)reverseLp.leftMargin=dp(10);actions.addView(reverse,reverseLp);}
        if(actions.getChildCount()>0){LinearLayout.LayoutParams actionLp=new LinearLayout.LayoutParams(-1,-2);actionLp.topMargin=dp(14);content.addView(actions,actionLp);}
    }
    protected boolean isOpenPeriod(long timestamp){return java.time.YearMonth.from(new Date(timestamp).toInstant().atZone(java.time.ZoneId.systemDefault())).equals(java.time.YearMonth.now());}
    protected String journalEntryContext(AccountingCore.Entry e){
        String lot=journalFullLot(e);if(lot.isEmpty())return "";String context=entryLotId(lot),weight="",grade="";String raw=e.narration==null?"":e.narration;
        java.util.regex.Matcher weightMatch=java.util.regex.Pattern.compile("(?<![\\d,])(\\d[\\d,]*)\\s*kg\\b",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(raw);
        if(weightMatch.find())try{weight=FinanceDisplay.money(Long.parseLong(weightMatch.group(1).replace(",","")))+" kg";}catch(Exception ignored){}
        java.util.regex.Matcher gradeMatch=java.util.regex.Pattern.compile("\\b(PREMIUM|STANDARD|REJECT)\\b",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(raw);if(gradeMatch.find())grade=gradeMatch.group(1);
        String source=e.sourceId==null?"":e.sourceId;
        for(JsonObject sale:sales()){
            String saleId=FinanceState.str(sale,"offerId");boolean linked=source.contains(saleId)&&!saleId.isEmpty();JsonArray batches=FinanceDisplay.array(sale,"batches");JsonObject matchingBatch=null;
            for(JsonElement element:batches)if(element.isJsonObject()){JsonObject batch=element.getAsJsonObject();String batchId=FinanceState.str(batch,"batchId");if(!batchId.isEmpty()&&(batchId.equals(lot)||batchId.endsWith(lot)||lot.endsWith(batchId))){matchingBatch=batch;linked=true;break;}}
            if(!linked)continue;
            if(matchingBatch!=null){if(weight.isEmpty())for(String key:new String[]{"saleWeightKg","packedWeightKg","weightKg","rawWeightKg"}){double value=FinanceDisplay.number(matchingBatch,key);if(value>0){weight=FinanceDisplay.money(Math.round(value))+" kg";break;}}
                if(grade.isEmpty())for(String key:new String[]{"intakeGrade","qualityGrade","grade"}){grade=FinanceState.str(matchingBatch,key);if(!grade.isEmpty())break;}}
            if(weight.isEmpty()&&"SALE_INVOICE".equals(e.sourceKind))weight=product(sale).replaceFirst("^(RCN|Kernel) · ","");
        }
        if(weight.isEmpty()||grade.isEmpty())for(AccountingCore.Entry related:accountingEntries){if(related==e)continue;String relatedLot=journalFullLot(related);if(relatedLot.isEmpty()||!(relatedLot.equals(lot)||relatedLot.endsWith(lot)||lot.endsWith(relatedLot)))continue;String relatedNarration=related.narration==null?"":related.narration;
            if(weight.isEmpty()){java.util.regex.Matcher relatedWeight=java.util.regex.Pattern.compile("(?<![\\d,])(\\d[\\d,]*)\\s*kg\\b",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(relatedNarration);if(relatedWeight.find())try{weight=FinanceDisplay.money(Long.parseLong(relatedWeight.group(1).replace(",","")))+" kg";}catch(Exception ignored){}}
            if(grade.isEmpty()){java.util.regex.Matcher relatedGrade=java.util.regex.Pattern.compile("\\b(PREMIUM|STANDARD|REJECT)\\b",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(relatedNarration);if(relatedGrade.find())grade=relatedGrade.group(1);}
            if(!weight.isEmpty()&&!grade.isEmpty())break;
        }
        if(!grade.isEmpty()){grade=grade.toLowerCase(Locale.ENGLISH);grade=grade.substring(0,1).toUpperCase(Locale.ENGLISH)+grade.substring(1);}
        if(!weight.isEmpty())context+=" · "+weight;if(!grade.isEmpty())context+=" "+grade;return context;
    }
    protected String entryLotId(String value){String lot=value==null?"":value.trim();if(lot.isEmpty())return "";if(lot.startsWith("LOT-CONV-")||lot.startsWith("ORG-"))return lot;java.util.regex.Matcher conversion=java.util.regex.Pattern.compile("(?:^|-)CONV-([A-Za-z0-9]+)$",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(lot);if(conversion.find())return "LOT-CONV-"+conversion.group(1);return shortAccountRef(lot);}
    protected String entryTitle(AccountingCore.Entry e){if("REVERSAL".equals(e.sourceKind))return "Reversal entry";String title=journalNarration(e);int separator=title.indexOf(" — ");return separator<0?title:title.substring(0,separator);}
    protected String journalFullLot(AccountingCore.Entry e){for(JsonElement item:e.lines){String ref=FinanceState.str(item.getAsJsonObject(),"lotRef");if(!ref.isEmpty())return ref;}return "";}
    protected String entryNumber(AccountingCore.Entry e){return e==null?"Entry":(e.number==null||e.number.isEmpty()?"Entry":e.number);}
    protected String entrySourceText(AccountingCore.Entry e){String kind=e.sourceKind==null?"":e.sourceKind;String source=e.sourceId==null?"":e.sourceId;if("SALE_INVOICE".equals(kind)){String saleId=source.startsWith("SALE_INVOICE:")?source.substring("SALE_INVOICE:".length()):source;for(JsonObject sale:sales())if(saleId.equals(FinanceState.str(sale,"offerId"))){String invoice=FinanceState.str(sale,"invoiceNumber");return "Sale approved"+(invoice.isEmpty()?"":" · invoice "+invoice);}return "Sale approved · invoice source";}if("REVERSAL".equals(kind))return "Manual reversal · "+entryNumber(findEntry(e.reversesId));if(e.manual)return "Manual journal entry · OD";String lot=journalFullLot(e);return autoEventName(kind)+(lot.isEmpty()?"":" · "+shortAccountRef(lot));}
    protected String autoEventName(String kind){switch(kind){case "INTAKE":return "Intake QC accepted";case "SALE_INVOICE":return "Sale approved";case "RECEIPT":return "Receipt recorded";case "DISPATCH":return "Dispatch confirmed";case "INTAKE_CORRECTION":return "Intake cost correction";case "INTAKE_CORRECTION_REVERSAL":return "Intake cost reversal";case "EXPENSE_APPROVAL":return "Expense approved";case "EXPENSE_PAYMENT":return "Expense payment recorded";case "EXPENSE_PAYMENT_REVERSAL":return "Expense payment reversed";case "EXPENSE_REVERSAL":return "Expense reversed";default:if(kind==null||kind.trim().isEmpty())return "System event";String plain=kind.replace('_',' ').toLowerCase(Locale.ROOT);return Character.toUpperCase(plain.charAt(0))+plain.substring(1);}}
    protected void addEntryTraceRow(LinearLayout parent,String title,String value){addEntryTraceRow(parent,title,value,true);}
    protected void addEntryTraceRow(LinearLayout parent,String title,String value,boolean dividerAfter){LinearLayout item=row();item.setGravity(Gravity.TOP);item.setPadding(0,dp(10),0,dp(10));TextView key=label(title,13,MUTED,true);item.addView(key,new LinearLayout.LayoutParams(dp(92),-2));TextView text=label(value,14,INK,true);text.setGravity(Gravity.RIGHT);item.addView(text,new LinearLayout.LayoutParams(0,-2,1));parent.addView(item);if(dividerAfter)addJournalRule(parent,false);}
    protected void addJournalRule(LinearLayout parent,boolean heavy){View rule=new View(this);rule.setBackgroundColor(heavy?INK:0xffe4dac5);parent.addView(rule,new LinearLayout.LayoutParams(-1,dp(heavy?2:1)));}
    protected TextView codePill(String code){TextView pill=label(code,11,0xff80601d,true);pill.setGravity(Gravity.CENTER);pill.setPadding(dp(8),dp(3),dp(8),dp(3));pill.setBackground(bg(AMBER,99));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.bottomMargin=dp(4);pill.setLayoutParams(lp);return pill;}
    protected TextView screen5Action(String text,boolean danger,Runnable action){TextView button=label(text,15,danger?0xffb3402a:INK,true);button.setGravity(Gravity.CENTER);button.setBackground(bg(danger?0xfff8e4dd:BUTTON_SAND,40));button.setOnClickListener(v->action.run());return button;}
    protected void statementScreen(String kind){
        if("TRIAL".equals(kind)){trialBalanceScreen();return;}
        if("PL".equals(kind)){profitLossScreen();return;}
        balanceSheetScreen();
    }
}
