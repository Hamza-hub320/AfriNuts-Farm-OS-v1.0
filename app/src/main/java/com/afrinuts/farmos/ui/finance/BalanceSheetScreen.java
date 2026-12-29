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

public abstract class BalanceSheetScreen extends ProfitLossScreen {
    protected void balanceSheetTopBar(){financeAccountingTopBar(balanceSheetSticky,"Balance sheet",19,"Back to Accounting","Balance sheet actions",v->{accountingRoute="HOME";render();},v->showBalanceSheetMenu(v));}
    protected void showBalanceSheetMenu(View anchor){
        LinearLayout panel=column();panel.setPadding(dp(6),dp(6),dp(6),dp(6));GradientDrawable surface=bg(WHITE,18);surface.setStroke(dp(1),0xffe4dac5);panel.setBackground(surface);
        PopupWindow popup=new PopupWindow(panel,dp(210),-2,true);popup.setBackgroundDrawable(surface);popup.setOutsideTouchable(true);popup.setElevation(dp(8));
        addTrialMenuItem(panel,"Export PDF",()->{popup.dismiss();exportAccountingPdf("Balance sheet");});
        addTrialMenuItem(panel,"Trial balance",()->{popup.dismiss();accountingRoute="TRIAL";render();});
        popup.showAsDropDown(anchor,anchor.getWidth()-dp(210),dp(4));
    }
    protected void balanceSheetScreen(){
        final long asOf=java.time.LocalDate.of(2027,1,14).atTime(23,59,59).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        final boolean provisional=true;
        LinearLayout period=row();period.setGravity(Gravity.CENTER_VERTICAL);
        TextView date=label("At 14 Jan 2027",13,0xff075b36,true);date.setGravity(Gravity.CENTER);date.setPadding(dp(14),dp(10),dp(14),dp(10));GradientDrawable dateBg=bg(0xffe0efe5,30);dateBg.setStroke(dp(1),0xffb8d9c5);date.setBackground(dateBg);period.addView(date,new LinearLayout.LayoutParams(-2,-2));
        TextView state=label(provisional?"Provisional":"Final",13,INK,true);state.setGravity(Gravity.CENTER);state.setPadding(dp(14),dp(10),dp(14),dp(10));GradientDrawable stateBg=bg(WHITE,30);stateBg.setStroke(dp(1),0xffe4dac5);state.setBackground(stateBg);LinearLayout.LayoutParams stateLp=new LinearLayout.LayoutParams(-2,-2);stateLp.leftMargin=dp(8);period.addView(state,stateLp);LinearLayout.LayoutParams periodLp=new LinearLayout.LayoutParams(-1,-2);periodLp.bottomMargin=dp(14);content.addView(period,periodLp);

        Map<String,Long> balances=new TreeMap<>();for(AccountingCore.Entry entry:accountingEntries){if(entry.simulation||entry.date>asOf)continue;for(JsonElement item:entry.lines){JsonObject line=item.getAsJsonObject();String code=FinanceState.str(line,"code");balances.put(code,balances.getOrDefault(code,0L)+num(line,"debit")-num(line,"credit"));}}
        long assets=0,owned=0;
        LinearLayout ownedCard=statementCard("What we own");
        for(AccountingCore.Account account:accountingAccounts){String code=account.code;long balance=balances.getOrDefault(code,0L);if(balance==0)continue;
            if(code.startsWith("2")){if(balance==0)continue;assets+=balance;balanceSheetLine(ownedCard,account.name,code+" "+account.label,balance,code,false);continue;}
            if(code.startsWith("3")){long value=balance;if(value<=0)continue;assets+=value;String name="311".equals(code)?"Raw cashew in store":account.name;String lotText=code+" "+account.label;balanceSheetLine(ownedCard,name,lotText,value,code,true);continue;}
            if("411".equals(code)||"521".equals(code)||"571".equals(code)){long value=Math.max(0,balance);if(value==0)continue;assets+=value;balanceSheetLine(ownedCard,account.name,code+" "+account.label,value,code,false);}
        }
        owned=assets;addJournalRule(ownedCard,true);statementTotal(ownedCard,"Total owned",owned,INK);content.addView(ownedCard);

        long result=balanceSheetCurrentResult(balances),owed=0;
        LinearLayout oursCard=statementCard("What we owe & what is ours");
        for(AccountingCore.Account account:accountingAccounts){String code=account.code;long balance=balances.getOrDefault(code,0L);if("401".equals(code)||"162".equals(code)||"101".equals(code)||"106".equals(code)){
                long value=Math.max(0,-balance);if(value==0)continue;owed+=value;String detail=code+" "+account.label;if("101".equals(code))detail+=" · 200 parts × 5,000";balanceSheetLine(oursCard,"101".equals(code)?"Share capital":account.name,detail,value,code,false);
            }}
        owed+=result;balanceSheetLine(oursCard,"Result so far","121 Résultat de l’exercice · provisional",result,"121",false);
        addJournalRule(oursCard,true);statementTotal(oursCard,"Total owed & ours",owed,INK);
        boolean balanced=assets==owed;
        LinearLayout balance=row();balance.setGravity(Gravity.CENTER_VERTICAL);balance.setPadding(dp(14),dp(12),dp(14),dp(12));GradientDrawable balanceBg=bg(balanced?0xffe2f0e8:0xfffae4dd,18);balanceBg.setStroke(dp(1),balanced?0xffb8d9c5:0xffe9b6a9);balance.setBackground(balanceBg);ImageView icon=new ImageView(this);icon.setImageResource(balanced?R.drawable.ic_balance_check:R.drawable.ic_info);icon.setColorFilter(balanced?GREEN:0xffb3402a);balance.addView(icon,dp(22),dp(22));TextView message=label(balanced?"Balances — what we own equals what we owe plus what is ours.":"Not balanced — what we own differs by "+FinanceDisplay.money(Math.abs(assets-owed))+" FCFA. Data Integrity finding raised.",13,balanced?0xff075b36:0xffb3402a,true);LinearLayout.LayoutParams messageLp=new LinearLayout.LayoutParams(0,-2,1);messageLp.leftMargin=dp(12);balance.addView(message,messageLp);LinearLayout.LayoutParams balanceLp=new LinearLayout.LayoutParams(-1,-2);balanceLp.topMargin=dp(16);oursCard.addView(balance,balanceLp);content.addView(oursCard);

        LinearLayout sim=row();sim.setGravity(Gravity.TOP);sim.setPadding(dp(14),dp(12),dp(14),dp(12));GradientDrawable simBg=bg(AMBER,18);simBg.setStroke(dp(1),0xffead59a);sim.setBackground(simBg);ImageView info=new ImageView(this);info.setImageResource(R.drawable.ic_info);info.setColorFilter(0xff735300);sim.addView(info,dp(20),dp(20));TextView simText=label("SIM entries are excluded from every total on this screen — labelled, never counted.",13,0xff735300,true);LinearLayout.LayoutParams simTextLp=new LinearLayout.LayoutParams(0,-2,1);simTextLp.leftMargin=dp(10);sim.addView(simText,simTextLp);LinearLayout.LayoutParams simLp=new LinearLayout.LayoutParams(-1,-2);simLp.topMargin=dp(14);content.addView(sim,simLp);
        LinearLayout actions=row();actions.setGravity(Gravity.CENTER_VERTICAL);TextView pdf=screen5Action("Export PDF",false,()->exportAccountingPdf("Balance sheet"));TextView trial=label("Trial balance",14,WHITE,true);trial.setGravity(Gravity.CENTER);trial.setBackground(bg(GREEN,40));trial.setOnClickListener(v->{accountingRoute="TRIAL";render();});LinearLayout.LayoutParams actionLp=new LinearLayout.LayoutParams(0,dp(54),1);actions.addView(pdf,actionLp);LinearLayout.LayoutParams trialLp=new LinearLayout.LayoutParams(0,dp(54),1);trialLp.leftMargin=dp(10);actions.addView(trial,trialLp);LinearLayout.LayoutParams actionsLp=new LinearLayout.LayoutParams(-1,-2);actionsLp.topMargin=dp(14);content.addView(actions,actionsLp);
    }
    protected long balanceSheetCurrentResult(Map<String,Long> balances){long result=0;for(AccountingCore.Account account:accountingAccounts)if(account.code.startsWith("6")||account.code.startsWith("7"))result-=balances.getOrDefault(account.code,0L);long posted=balances.getOrDefault("121",0L);return posted!=0?-posted:result;}
    protected void balanceSheetLine(LinearLayout parent,String title,String detail,long amount,String accountCode,boolean lotDrill){
        if(parent.getChildCount()>3)addJournalRule(parent,false);
        LinearLayout line=column();LinearLayout top=row();top.setGravity(Gravity.TOP);TextView name=label(title,15,INK,true);top.addView(name,new LinearLayout.LayoutParams(0,-2,1));TextView value=label(amount<0?"−"+FinanceDisplay.money(Math.abs(amount)):FinanceDisplay.money(amount),15,INK,true);value.setGravity(Gravity.RIGHT);top.addView(value);line.addView(top);if(detail!=null&&!detail.isEmpty())line.addView(label(detail,12,MUTED,false));line.setPadding(0,dp(10),0,dp(10));parent.addView(line);line.setOnClickListener(v->{if(lotDrill)showBalanceSheetLots(accountCode);else{selectedAccountCode=accountCode;accountingRoute="ACCOUNT";render();}});
    }
    protected void showBalanceSheetLots(String accountCode){
        new Thread(()->{try{Map<String,Long> byLot=new LinkedHashMap<>();for(AccountingCore.Entry entry:accountingEntries){if(entry.simulation)continue;for(JsonElement item:entry.lines){JsonObject line=item.getAsJsonObject();if(!accountCode.equals(FinanceState.str(line,"code")))continue;String lot=FinanceState.str(line,"lotRef");if(lot.isEmpty())continue;byLot.put(lot,byLot.getOrDefault(lot,0L)+num(line,"debit")-num(line,"credit"));}}
            List<String> lots=new ArrayList<>();List<Long> values=new ArrayList<>();for(Map.Entry<String,Long> entry:byLot.entrySet())if(entry.getValue()>0){lots.add(entry.getKey());values.add(entry.getValue());}
            runOnUiThread(()->{if(lots.isEmpty()){marginFilter="In store";accountingRoute="MARGIN_LIST";render();return;}marginFilter="In store";marginQuery="";accountingRoute="MARGIN_LIST";render();});
        }catch(Exception ignored){runOnUiThread(()->Toast.makeText(this,"Could not load lot balances.",Toast.LENGTH_LONG).show());}}).start();
    }
    protected void statementLine(String title,String sub,String debit,String credit){LinearLayout c=card(WHITE);c.addView(label(title,15,INK,true));c.addView(label(sub,12,MUTED,false));c.addView(label("Debit  "+debit+"     Credit  "+credit,14,MUTED,true));content.addView(c);}
}
