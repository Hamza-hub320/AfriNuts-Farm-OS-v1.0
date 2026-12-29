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

public abstract class ProfitLossScreen extends TrialBalanceScreen {
    protected void profitLossTopBar(){financeAccountingTopBar(profitLossSticky,"Profit & loss",19,"Back to Accounting","Profit & loss actions",v->{accountingRoute="HOME";render();},v->showProfitLossMenu(v));}
    protected void showProfitLossMenu(View anchor){
        LinearLayout panel=column();panel.setPadding(dp(6),dp(6),dp(6),dp(6));GradientDrawable surface=bg(WHITE,18);surface.setStroke(dp(1),0xffe4dac5);panel.setBackground(surface);PopupWindow popup=new PopupWindow(panel,dp(210),-2,true);popup.setBackgroundDrawable(surface);popup.setOutsideTouchable(true);popup.setElevation(dp(8));
        addTrialMenuItem(panel,"Choose period",()->{popup.dismiss();chooseTrialPeriod();});
        addTrialMenuItem(panel,"Export PDF",()->{popup.dismiss();exportCurrentProfitLossPdf();});
        popup.showAsDropDown(anchor,anchor.getWidth()-dp(210),dp(4));
    }
    protected void exportCurrentProfitLossPdf(){long revenue=0,costs=0;for(AccountingCore.Account account:accountingAccounts){long amount=periodAccountMovement(account.code);if(account.code.startsWith("7"))revenue+=amount;else if(account.code.startsWith("6")&& !"603".equals(account.code))costs+=amount;}long costOfSales=periodAccountMovement("603");exportProfitLossPdf(revenue,costOfSales,costs,revenue-costOfSales-costs);}
    protected void profitLossScreen(){
        boolean provisional=isTrialPeriodOpen();
        LinearLayout period=row();period.setGravity(Gravity.CENTER_VERTICAL);
        TextView periodChip=label(trialPeriodLabel()+" · "+(provisional?"Open":"Locked"),13,0xff075b36,true);periodChip.setGravity(Gravity.CENTER);periodChip.setPadding(dp(14),dp(10),dp(14),dp(10));GradientDrawable periodBg=bg(0xffe0efe5,30);periodBg.setStroke(dp(1),0xffb8d9c5);periodChip.setBackground(periodBg);periodChip.setOnClickListener(v->chooseTrialPeriod());period.addView(periodChip,new LinearLayout.LayoutParams(-2,-2));
        TextView state=label(provisional?"Provisional":"Final",13,INK,true);state.setGravity(Gravity.CENTER);state.setPadding(dp(14),dp(10),dp(14),dp(10));GradientDrawable stateBg=bg(WHITE,30);stateBg.setStroke(dp(1),0xffe4dac5);state.setBackground(stateBg);LinearLayout.LayoutParams stateLp=new LinearLayout.LayoutParams(-2,-2);stateLp.leftMargin=dp(8);period.addView(state,stateLp);LinearLayout.LayoutParams periodLp=new LinearLayout.LayoutParams(-1,-2);periodLp.bottomMargin=dp(14);content.addView(period,periodLp);

        long revenue=0;List<AccountingCore.Account> revenueAccounts=new ArrayList<>();
        long costOfSales=periodAccountMovement("603");
        for(AccountingCore.Account account:accountingAccounts){if(!account.code.startsWith("7"))continue;long amount=periodAccountMovement(account.code);if(amount==0)continue;revenueAccounts.add(account);revenue+=amount;}
        long grossMargin=revenue-costOfSales;
        LinearLayout made=statementCard("What we made");
        for(AccountingCore.Account account:revenueAccounts)profitLossLine(made,account.name,account.code+" · "+account.label,periodAccountMovement(account.code),true,account.code);
        if(revenueAccounts.isEmpty())profitLossLine(made,"Raw cashew sales","701 · Ventes de marchandises",0,true,"701");
        AccountingCore.Account costAccount=accountForCode("603");
        profitLossLine(made,"Cost of cashew sold",(costAccount==null?"603 · Variation des stocks":costAccount.code+" · "+costAccount.label)+" · lot cost",-costOfSales,true,"603");
        addJournalRule(made,true);statementTotal(made,"Gross margin",grossMargin,grossMargin>=0?INK:RED);content.addView(made);

        LinearLayout running=statementCard("Running costs");long runningCosts=0;int costLines=0;
        for(AccountingCore.Account account:accountingAccounts){if(!account.code.startsWith("6")||"603".equals(account.code))continue;long movement=periodAccountMovement(account.code);if(movement==0)continue;runningCosts+=movement;costLines++;profitLossLine(running,account.name,account.code+" · "+account.label,-movement,true,account.code);}
        if(costLines==0)running.addView(label("No running costs posted for this period.",13,MUTED,false));
        addJournalRule(running,true);statementTotal(running,"Total running costs",-runningCosts,INK);
        long result=grossMargin-runningCosts;
        LinearLayout resultRow=row();resultRow.setGravity(Gravity.CENTER_VERTICAL);resultRow.setPadding(dp(10),dp(10),dp(10),dp(10));resultRow.setBackground(bg(result>=0?0xffe0efe5:RED,0));TextView resultTitle=label("Result for "+(trialPeriod.startsWith("Year to date")?"2027":trialPeriod.split(" ")[0]),15,INK,true);resultRow.addView(resultTitle,new LinearLayout.LayoutParams(0,-2,1));TextView resultAmount=label(signed(result),15,result>=0?0xff075b36:0xffb3402a,true);resultAmount.setGravity(Gravity.RIGHT);resultRow.addView(resultAmount);running.addView(resultRow);content.addView(running);

        LinearLayout sim=row();sim.setGravity(Gravity.TOP);sim.setPadding(dp(14),dp(12),dp(14),dp(12));GradientDrawable simBg=bg(AMBER,18);simBg.setStroke(dp(1),0xffead59a);sim.setBackground(simBg);ImageView info=new ImageView(this);info.setImageResource(R.drawable.ic_info);info.setColorFilter(0xff735300);sim.addView(info,dp(20),dp(20));TextView simText=label("SIM sales are not revenue — excluded from sales, margin and result.",13,0xff735300,true);LinearLayout.LayoutParams simTextLp=new LinearLayout.LayoutParams(0,-2,1);simTextLp.leftMargin=dp(10);sim.addView(simText,simTextLp);LinearLayout.LayoutParams simLp=new LinearLayout.LayoutParams(-1,-2);simLp.topMargin=dp(14);content.addView(sim,simLp);
        final long periodRevenue=revenue,periodCostOfSales=costOfSales,periodRunningCosts=runningCosts,periodResult=result;
        LinearLayout actions=row();actions.setGravity(Gravity.CENTER_VERTICAL);TextView pdf=screen5Action("Export PDF",false,()->exportProfitLossPdf(periodRevenue,periodCostOfSales,periodRunningCosts,periodResult));TextView margin=label("Lot margin",14,WHITE,true);margin.setGravity(Gravity.CENTER);margin.setBackground(bg(GREEN,40));margin.setOnClickListener(v->{accountingRoute="MARGIN_LIST";render();});LinearLayout.LayoutParams actionLp=new LinearLayout.LayoutParams(0,dp(54),1);actions.addView(pdf,actionLp);LinearLayout.LayoutParams marginLp=new LinearLayout.LayoutParams(0,dp(54),1);marginLp.leftMargin=dp(10);actions.addView(margin,marginLp);LinearLayout.LayoutParams actionsLp=new LinearLayout.LayoutParams(-1,-2);actionsLp.topMargin=dp(14);content.addView(actions,actionsLp);
    }
    protected LinearLayout statementCard(String title){LinearLayout card=card(WHITE);card.setPadding(dp(18),dp(16),dp(18),dp(16));LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);header.addView(label(title,18,INK,true),new LinearLayout.LayoutParams(0,-2,1));header.addView(label("FCFA",14,MUTED,true));TextView amount=label("AMOUNT",12,MUTED,true);amount.setGravity(Gravity.RIGHT);LinearLayout.LayoutParams amountLp=new LinearLayout.LayoutParams(-1,-2);amountLp.topMargin=dp(10);header.addView(new View(this),new LinearLayout.LayoutParams(dp(1),dp(1)));card.addView(header);LinearLayout amountHeader=row();amountHeader.setGravity(Gravity.RIGHT);amountHeader.addView(amount);card.addView(amountHeader);LinearLayout.LayoutParams ruleLp=new LinearLayout.LayoutParams(-1,dp(1));ruleLp.topMargin=dp(8);card.addView(new View(this){{setBackgroundColor(0xffe4dac5);}},ruleLp);return card;}
    protected void profitLossLine(LinearLayout parent,String title,String detail,long amount,boolean divider,String code){LinearLayout line=column();LinearLayout top=row();top.setGravity(Gravity.CENTER_VERTICAL);TextView name=label(title,15,INK,true);top.addView(name,new LinearLayout.LayoutParams(0,-2,1));TextView money=label(amount<0?"−"+FinanceDisplay.money(Math.abs(amount)):FinanceDisplay.money(amount),15,INK,true);money.setGravity(Gravity.RIGHT);top.addView(money);line.addView(top);line.addView(label(detail,12,MUTED,false));line.setPadding(0,dp(10),0,dp(10));line.setOnClickListener(v->{selectedAccountCode=code;accountingRoute="ACCOUNT";render();});parent.addView(line);if(divider)addJournalRule(parent,false);}
    protected void statementTotal(LinearLayout parent,String title,long amount,int color){LinearLayout total=row();total.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(10);total.setLayoutParams(lp);total.addView(label(title,15,INK,true),new LinearLayout.LayoutParams(0,-2,1));TextView money=label(amount<0?"−"+FinanceDisplay.money(Math.abs(amount)):FinanceDisplay.money(amount),15,color,true);money.setGravity(Gravity.RIGHT);total.addView(money);parent.addView(total);}
    protected AccountingCore.Account accountForCode(String code){for(AccountingCore.Account account:accountingAccounts)if(code.equals(account.code))return account;return null;}
    protected long periodAccountMovement(String code){long debit=0,credit=0;java.time.LocalDate start=trialPeriodStart(),end=trialPeriodEnd();for(AccountingCore.Entry entry:accountingEntries){if(entry.simulation)continue;java.time.LocalDate date=java.time.Instant.ofEpochMilli(entry.date).atZone(java.time.ZoneId.systemDefault()).toLocalDate();if(date.isBefore(start)||date.isAfter(end))continue;for(JsonElement item:entry.lines){JsonObject line=item.getAsJsonObject();if(code.equals(FinanceState.str(line,"code"))){debit+=num(line,"debit");credit+=num(line,"credit");}}}return code.startsWith("7")?credit-debit:debit-credit;}
    protected void exportProfitLossPdf(long revenue,long costOfSales,long runningCosts,long result){try{android.graphics.pdf.PdfDocument doc=new android.graphics.pdf.PdfDocument();android.graphics.pdf.PdfDocument.Page page=doc.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(595,842,1).create());android.graphics.Canvas canvas=page.getCanvas();android.graphics.Paint paint=new android.graphics.Paint(3);paint.setColor(INK);paint.setTextSize(22);canvas.drawText("Profit & loss",42,54,paint);paint.setTextSize(11);canvas.drawText("AfriNuts Farm OS · "+trialPeriodLabel()+" · "+(isTrialPeriodOpen()?"Provisional":"Final")+" · SIM excluded",42,78,paint);paint.setTextSize(12);int y=116;canvas.drawText("Sales income",42,y,paint);canvas.drawText(FinanceDisplay.money(revenue),430,y,paint);y+=26;canvas.drawText("Cost of cashew sold",42,y,paint);canvas.drawText("-"+FinanceDisplay.money(costOfSales),430,y,paint);y+=26;canvas.drawText("Gross margin",42,y,paint);canvas.drawText(FinanceDisplay.money(revenue-costOfSales),430,y,paint);y+=34;for(AccountingCore.Account account:accountingAccounts){if(y>790)break;if(!account.code.startsWith("6")||"603".equals(account.code))continue;long movement=periodAccountMovement(account.code);if(movement==0)continue;canvas.drawText(account.code+" · "+account.name,42,y,paint);canvas.drawText("-"+FinanceDisplay.money(movement),430,y,paint);y+=22;}y+=14;canvas.drawText("Total running costs",42,y,paint);canvas.drawText("-"+FinanceDisplay.money(runningCosts),430,y,paint);y+=30;canvas.drawText("Result · "+signed(result),42,y,paint);doc.finishPage(page);java.io.File file=new java.io.File(getCacheDir(),"profit-and-loss-"+trialPeriodLabel().toLowerCase(Locale.ROOT).replace(' ','-')+".pdf");try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)){doc.writeTo(out);}doc.close();android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".fileprovider",file);startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),"Share Profit & loss"));}catch(Exception e){Toast.makeText(this,"Could not export statement",Toast.LENGTH_LONG).show();}}
}
