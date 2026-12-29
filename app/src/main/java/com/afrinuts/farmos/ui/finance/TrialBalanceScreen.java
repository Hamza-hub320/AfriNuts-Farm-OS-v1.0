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

public abstract class TrialBalanceScreen extends JournalEntryScreen {
    protected void trialBalanceTopBar(){financeAccountingTopBar(trialBalanceSticky,"Trial balance",19,"Back to Accounting","Trial balance actions",v->{accountingRoute="HOME";render();},v->showTrialBalanceMenu(v));}
    protected void showTrialBalanceMenu(View anchor){
        LinearLayout panel=column();panel.setPadding(dp(6),dp(6),dp(6),dp(6));GradientDrawable surface=bg(WHITE,18);surface.setStroke(dp(1),0xffe4dac5);panel.setBackground(surface);
        PopupWindow popup=new PopupWindow(panel,dp(210),-2,true);popup.setBackgroundDrawable(surface);popup.setOutsideTouchable(true);popup.setElevation(dp(8));
        addTrialMenuItem(panel,"Choose period",()->{popup.dismiss();chooseTrialPeriod();});
        addTrialMenuItem(panel,"Export PDF",()->{popup.dismiss();exportAccountingPdf("Trial balance");});
        addTrialMenuItem(panel,"Export spreadsheet",()->{popup.dismiss();exportTrialSpreadsheet();});
        popup.showAsDropDown(anchor,anchor.getWidth()-dp(210),dp(4));
    }
    protected void trialBalanceScreen(){
        final java.time.LocalDate periodEnd=trialPeriodEnd();
        final boolean provisional=isTrialPeriodOpen();
        LinearLayout periods=row();periods.setGravity(Gravity.CENTER_VERTICAL);
        TextView selected=label(trialPeriod+" · "+(provisional?"Open":"Locked"),13,0xff075b36,true);selected.setGravity(Gravity.CENTER);selected.setPadding(dp(14),dp(10),dp(14),dp(10));GradientDrawable selectedBg=bg(0xffe0efe5,30);selectedBg.setStroke(dp(1),0xffb8d9c5);selected.setBackground(selectedBg);selected.setOnClickListener(v->chooseTrialPeriod());periods.addView(selected,new LinearLayout.LayoutParams(-2,-2));
        TextView state=label(provisional?"Provisional":"Final",13,INK,true);state.setGravity(Gravity.CENTER);state.setPadding(dp(14),dp(10),dp(14),dp(10));GradientDrawable stateBg=bg(WHITE,30);stateBg.setStroke(dp(1),0xffe4dac5);state.setBackground(stateBg);LinearLayout.LayoutParams stateLp=new LinearLayout.LayoutParams(-2,-2);stateLp.leftMargin=dp(8);periods.addView(state,stateLp);LinearLayout.LayoutParams periodsLp=new LinearLayout.LayoutParams(-1,-2);periodsLp.bottomMargin=dp(14);content.addView(periods,periodsLp);

        Map<String,Long> balances=new TreeMap<>();
        for(AccountingCore.Entry entry:accountingEntries){if(entry.simulation||entry.date>periodEnd.atTime(23,59,59).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())continue;for(JsonElement lineElement:entry.lines){JsonObject line=lineElement.getAsJsonObject();String code=FinanceState.str(line,"code");balances.put(code,balances.getOrDefault(code,0L)+num(line,"debit")-num(line,"credit"));}}
        LinearLayout table=card(WHITE);table.setPadding(dp(18),dp(14),dp(18),dp(14));
        LinearLayout tableTitle=row();tableTitle.setGravity(Gravity.CENTER_VERTICAL);tableTitle.addView(label("All accounts",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));TextView currency=label("FCFA",14,MUTED,true);currency.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);tableTitle.addView(currency);table.addView(tableTitle);
        LinearLayout columns=row();columns.setGravity(Gravity.CENTER_VERTICAL);TextView accountHeader=label("ACCOUNT",12,MUTED,true);accountHeader.setLetterSpacing(.05f);columns.addView(accountHeader,new LinearLayout.LayoutParams(0,-2,1));TextView debitHeader=label("DEBIT",12,MUTED,true);debitHeader.setGravity(Gravity.RIGHT);columns.addView(debitHeader,new LinearLayout.LayoutParams(dp(86),-2));TextView creditHeader=label("CREDIT",12,MUTED,true);creditHeader.setGravity(Gravity.RIGHT);LinearLayout.LayoutParams creditHeaderLp=new LinearLayout.LayoutParams(dp(86),-2);creditHeaderLp.leftMargin=dp(8);columns.addView(creditHeader,creditHeaderLp);LinearLayout.LayoutParams columnsLp=new LinearLayout.LayoutParams(-1,-2);columnsLp.topMargin=dp(12);columnsLp.bottomMargin=dp(8);table.addView(columns);addJournalRule(table,false);

        Set<String> groupedCodes=new LinkedHashSet<>(Arrays.asList("611","612","622","624","627","628","632","641","661","664","681"));boolean addedCosts=false;long totalDebits=0,totalCredits=0;
        for(AccountingCore.Account account:accountingAccounts){String code=account.code;long balance=balances.getOrDefault(code,0L);
            if(groupedCodes.contains(code)){
                if(addedCosts)continue;addedCosts=true;long costs=0;for(String costCode:groupedCodes)costs+=balances.getOrDefault(costCode,0L);if(costs==0)continue;
                long debit=Math.max(0,costs),credit=Math.max(0,-costs);totalDebits+=debit;totalCredits+=credit;
                trialBalanceRow(table,"611–661","Other costs","Transport, rent, inspection, salaries",debit,credit,null,true,groupedCodes);continue;
            }
            if(balance==0&& !"471".equals(code))continue;
            long debit=balance>0?balance:0,credit=balance<0?-balance:0;totalDebits+=debit;totalCredits+=credit;
            trialBalanceRow(table,code,account.name,account.label,debit,credit,code,false,null);
        }
        addJournalRule(table,true);
        LinearLayout total=row();total.setGravity(Gravity.CENTER_VERTICAL);total.setPadding(0,dp(10),0,dp(4));total.addView(label("Total",15,INK,true),new LinearLayout.LayoutParams(0,-2,1));TextView totalDebit=label(FinanceDisplay.money(totalDebits),15,INK,true);totalDebit.setGravity(Gravity.RIGHT);total.addView(totalDebit,new LinearLayout.LayoutParams(dp(86),-2));TextView totalCredit=label(FinanceDisplay.money(totalCredits),15,INK,true);totalCredit.setGravity(Gravity.RIGHT);LinearLayout.LayoutParams totalCreditLp=new LinearLayout.LayoutParams(dp(86),-2);totalCreditLp.leftMargin=dp(8);total.addView(totalCredit,totalCreditLp);table.addView(total);
        boolean balanced=totalDebits==totalCredits;LinearLayout balance=row();balance.setGravity(Gravity.CENTER_VERTICAL);balance.setPadding(dp(14),dp(12),dp(14),dp(12));GradientDrawable balanceBg=bg(balanced?0xffe2f0e8:0xfffae4dd,18);balanceBg.setStroke(dp(1),balanced?0xffb8d9c5:0xffe9b6a9);balance.setBackground(balanceBg);ImageView icon=new ImageView(this);icon.setImageResource(balanced?R.drawable.ic_balance_check:R.drawable.ic_info);icon.setColorFilter(balanced?GREEN:0xffb3402a);balance.addView(icon,dp(22),dp(22));TextView message=label(balanced?"Balanced — total debits equal total credits.":"Not balanced — totals differ by "+FinanceDisplay.money(Math.abs(totalDebits-totalCredits))+" FCFA. Data Integrity finding raised.",13,balanced?0xff075b36:0xffb3402a,true);LinearLayout.LayoutParams messageLp=new LinearLayout.LayoutParams(0,-2,1);messageLp.leftMargin=dp(12);balance.addView(message,messageLp);LinearLayout.LayoutParams balanceLp=new LinearLayout.LayoutParams(-1,-2);balanceLp.topMargin=dp(16);table.addView(balance,balanceLp);content.addView(table);

        LinearLayout sim=row();sim.setGravity(Gravity.TOP);sim.setPadding(dp(14),dp(12),dp(14),dp(12));GradientDrawable simBg=bg(AMBER,18);simBg.setStroke(dp(1),0xffead59a);sim.setBackground(simBg);ImageView info=new ImageView(this);info.setImageResource(R.drawable.ic_info);info.setColorFilter(0xff735300);sim.addView(info,dp(20),dp(20));TextView simText=label("SIM entries are excluded from every total on this screen — labelled, never counted.",13,0xff735300,true);LinearLayout.LayoutParams simTextLp=new LinearLayout.LayoutParams(0,-2,1);simTextLp.leftMargin=dp(10);sim.addView(simText,simTextLp);LinearLayout.LayoutParams simLp=new LinearLayout.LayoutParams(-1,-2);simLp.topMargin=dp(14);content.addView(sim,simLp);
        LinearLayout exports=row();exports.setGravity(Gravity.CENTER_VERTICAL);TextView pdf=screen5Action("Export PDF",false,()->exportAccountingPdf("Trial balance"));TextView sheet=label("Export spreadsheet",14,WHITE,true);sheet.setGravity(Gravity.CENTER);sheet.setBackground(bg(GREEN,40));sheet.setOnClickListener(v->exportTrialSpreadsheet());LinearLayout.LayoutParams exportLp=new LinearLayout.LayoutParams(0,dp(54),1);exports.addView(pdf,exportLp);LinearLayout.LayoutParams sheetLp=new LinearLayout.LayoutParams(0,dp(54),1);sheetLp.leftMargin=dp(10);exports.addView(sheet,sheetLp);LinearLayout.LayoutParams exportsLp=new LinearLayout.LayoutParams(-1,-2);exportsLp.topMargin=dp(14);content.addView(exports,exportsLp);
    }
    protected void trialBalanceRow(LinearLayout table,String code,String name,String labelText,long debit,long credit,String accountCode,boolean grouped,Set<String> group){
        LinearLayout row=row();row.setGravity(Gravity.TOP);LinearLayout identity=column();LinearLayout nameRow=row();nameRow.setGravity(Gravity.TOP);TextView pill=label(code,11,0xff80601d,true);pill.setGravity(Gravity.CENTER);pill.setPadding(dp(8),dp(3),dp(8),dp(3));pill.setBackground(bg(AMBER,99));LinearLayout.LayoutParams pillLp=new LinearLayout.LayoutParams(-2,-2);pillLp.rightMargin=dp(4);nameRow.addView(pill,pillLp);TextView title=label(name,14,INK,true);title.setMaxLines(3);nameRow.addView(title,new LinearLayout.LayoutParams(0,-2,1));identity.addView(nameRow);TextView french=label(labelText,12,MUTED,false);french.setMaxLines(3);identity.addView(french);row.addView(identity,new LinearLayout.LayoutParams(0,-2,1));TextView debitText=label("471".equals(accountCode)&&debit==0?"0":(debit==0?"—":FinanceDisplay.money(debit)),14,INK,true);debitText.setGravity(Gravity.RIGHT|Gravity.TOP);row.addView(debitText,new LinearLayout.LayoutParams(dp(86),-2));TextView creditText=label("471".equals(accountCode)&&credit==0?"0":(credit==0?"—":FinanceDisplay.money(credit)),14,INK,true);creditText.setGravity(Gravity.RIGHT|Gravity.TOP);LinearLayout.LayoutParams creditLp=new LinearLayout.LayoutParams(dp(86),-2);creditLp.leftMargin=dp(8);row.addView(creditText,creditLp);LinearLayout.LayoutParams rowLp=new LinearLayout.LayoutParams(-1,-2);rowLp.topMargin=dp(9);rowLp.bottomMargin=dp(9);table.addView(row,rowLp);if(grouped)row.setOnClickListener(v->showGroupedTrialAccounts(group));else row.setOnClickListener(v->{selectedAccountCode=accountCode;accountingRoute="ACCOUNT";render();});addJournalRule(table,false);
    }
    protected void showGroupedTrialAccounts(Set<String> codes){List<AccountingCore.Account> accounts=new ArrayList<>();for(AccountingCore.Account account:accountingAccounts)if(codes.contains(account.code))accounts.add(account);String[] labels=new String[accounts.size()];for(int i=0;i<accounts.size();i++){AccountingCore.Account account=accounts.get(i);labels[i]=account.code+" · "+account.name+" — "+account.label;}new MaterialAlertDialogBuilder(this).setTitle("Other costs · choose account").setItems(labels,(dialog,which)->{selectedAccountCode=accounts.get(which).code;accountingRoute="ACCOUNT";render();}).setNegativeButton("Close",null).show();}
    protected boolean isTrialPeriodOpen(){return trialPeriod.equals("January 2027")||trialPeriod.startsWith("Year to date");}
    protected java.time.LocalDate trialPeriodEnd(){if(trialPeriod.startsWith("Year to date"))return java.time.LocalDate.of(2027,12,31);try{return java.time.YearMonth.parse(trialPeriod,java.time.format.DateTimeFormatter.ofPattern("MMMM uuuu",Locale.ENGLISH)).atEndOfMonth();}catch(Exception ignored){return java.time.LocalDate.of(2027,1,31);}}
    protected void chooseTrialPeriod(){
        List<String> options=new ArrayList<>();
        options.add("Year to date 2027");
        Set<String> periods=new TreeSet<>((a,b)->java.time.YearMonth.parse(b,java.time.format.DateTimeFormatter.ofPattern("MMMM uuuu",Locale.ENGLISH)).compareTo(java.time.YearMonth.parse(a,java.time.format.DateTimeFormatter.ofPattern("MMMM uuuu",Locale.ENGLISH))));
        for(AccountingCore.Entry entry:accountingEntries)if(!entry.simulation){String month=java.time.YearMonth.from(java.time.Instant.ofEpochMilli(entry.date).atZone(java.time.ZoneId.systemDefault())).format(java.time.format.DateTimeFormatter.ofPattern("MMMM uuuu",Locale.ENGLISH));periods.add(month);}
        if(periods.isEmpty())periods.add("January 2027");
        options.addAll(periods);

        LinearLayout choices=column();
        choices.setPadding(0,0,0,0);
        List<Runnable> selections=new ArrayList<>();
        for(int i=0;i<options.size();i++){
            final String option=options.get(i);
            TextView choice=label(option,15,option.equals(trialPeriod)?0xff075b36:INK,option.equals(trialPeriod));
            choice.setGravity(Gravity.CENTER_VERTICAL);
            choice.setMinHeight(dp(52));
            choice.setPadding(dp(16),dp(10),dp(16),dp(10));
            GradientDrawable background=bg(option.equals(trialPeriod)?0xffe0efe5:WHITE,16);
            background.setStroke(dp(1),option.equals(trialPeriod)?0xffb8d9c5:0xffe4dac5);
            choice.setBackground(background);
            LinearLayout.LayoutParams choiceLp=new LinearLayout.LayoutParams(-1,-2);
            choiceLp.bottomMargin=dp(8);
            choices.addView(choice,choiceLp);
            selections.add(()->{trialPeriod=option;render();});
        }
        FinanceFormDialog dialog=new FinanceFormDialog();
        dialog.title="Trial balance period";
        dialog.form=choices;
        dialog.choiceMode=true;
        dialog.choiceActions=selections;
        dialog.show(getSupportFragmentManager(),"trial-balance-period");
    }
}
