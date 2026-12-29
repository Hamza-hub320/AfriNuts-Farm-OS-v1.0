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

public abstract class AccountingHomeScreen extends AccountingLedger {
    protected void accountingHome(){
        LinearLayout pills=column();TextView period=chip("January 2027 · Open",true,()->{});period.setBackground(bg(0xffe0efe5,24));((GradientDrawable)period.getBackground()).setStroke(dp(1),0xffb8d9c5);pills.addView(period,new LinearLayout.LayoutParams(-2,-2));
        TextView provisional=chip("Provisional until month close",false,()->{});provisional.setTextColor(INK);provisional.setBackground(bg(WHITE,24));((GradientDrawable)provisional.getBackground()).setStroke(dp(1),0xffe4dac5);LinearLayout.LayoutParams provisionalLp=new LinearLayout.LayoutParams(-2,-2);provisionalLp.topMargin=dp(10);pills.addView(provisional,provisionalLp);content.addView(pills);
        long bank=ledgerBalance("521")+ledgerBalance("571"), result=-(ledgerBalance("701")+ledgerBalance("702")+ledgerBalance("707")+ledgerBalance("736")+ledgerBalance("771")
            +ledgerBalance("603")+ledgerBalance("611")+ledgerBalance("612")+ledgerBalance("622")+ledgerBalance("624")+ledgerBalance("627")+ledgerBalance("628")+ledgerBalance("632")+ledgerBalance("641")+ledgerBalance("661")+ledgerBalance("664")+ledgerBalance("681"));
        long owed=ledgerBalance("411"), owing=-ledgerBalance("401"), wait=ledgerBalance("471");
        View periodKpiGap=new View(this);content.addView(periodKpiGap,new LinearLayout.LayoutParams(1,dp(14)));
        accountingMetricPair("Money in bank & cash",bank,"521 Banques + 571 Caisse","Result so far",signed(result),"Provisional · January open");
        View metricGap=new View(this);content.addView(metricGap,new LinearLayout.LayoutParams(1,dp(12)));
        accountingMetricPair("Buyers owe us",owed,"411 Clients · buyer subledger","We owe suppliers",FinanceDisplay.money(owing),"401 Fournisseurs · supplier subledger");
        View noteGap=new View(this);content.addView(noteGap,new LinearLayout.LayoutParams(1,dp(14)));
        LinearLayout note=card(AMBER);((GradientDrawable)note.getBackground()).setStroke(dp(1),0xffead59a);note.addView(label("ⓘ  SIM entries are excluded from every total on this screen — labelled, never counted.",14,0xff735300,true));content.addView(note);
        LinearLayout booksHeader=row();booksHeader.setGravity(Gravity.CENTER_VERTICAL);booksHeader.addView(label("The books",18,INK,true),new LinearLayout.LayoutParams(0,-2,1));booksHeader.addView(label("Chief only",13,MUTED,false));content.addView(booksHeader);
        accountingBookList=column();ScrollView booksScroll=new ScrollView(this);booksScroll.setFillViewport(false);booksScroll.setVerticalScrollBarEnabled(true);booksScroll.setClipToPadding(false);booksScroll.addView(accountingBookList,new ScrollView.LayoutParams(-1,-2));content.addView(booksScroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView rates=label("Season guide prices · chief only",13,GREEN,true);rates.setPadding(dp(2),dp(4),0,dp(4));rates.setOnClickListener(v->showIntakePriceDialog());accountingBookList.addView(rates);
        accountingNav("Chart of accounts","Every account, in plain words with its SYSCOHADA code", "CHART");
        accountingNav("Journals","Every entry, balanced — newest first", "JOURNALS");
        long trial=0;for(AccountingCore.Entry entry:accountingEntries)if(!entry.simulation)trial+=entry.total;
        long assets=ledgerBalance("218")+ledgerBalance("281")+ledgerBalance("311")+ledgerBalance("321")+ledgerBalance("331")+ledgerBalance("361")+ledgerBalance("411")+ledgerBalance("521")+ledgerBalance("571");
        accountingNavValue("Trial balance","All accounts · debits must equal credits",FinanceDisplay.money(trial),"FCFA each side ✓","TRIAL");
        accountingNavValue("Profit & loss","Sales less costs for the period",signed(result),"FCFA provisional","PL");
        accountingNavValue("Balance sheet","What we own, what we owe, what is ours",FinanceDisplay.money(assets),"FCFA · balances ✓","BS");
        accountingNav("Lot margin","What each lot really made", "MARGIN_LIST");
        accountingNav("Who owes whom","Buyer and supplier ageing — AR / AP", "ARAP");
        LinearLayout waiting=card(wait==0?0xffe0efe5:AMBER);
        GradientDrawable waitingBg=(GradientDrawable)waiting.getBackground();waitingBg.setStroke(dp(1),wait==0?0xffb8d9c5:0xffead59a);waiting.setMinimumHeight(dp(104));waiting.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout waitingRow=row();waitingRow.setGravity(Gravity.CENTER_VERTICAL);ImageView waitingIcon=new ImageView(this);waitingIcon.setImageResource(wait==0?R.drawable.ic_balance_check:R.drawable.ic_info);waitingIcon.setColorFilter(wait==0?0xff075b36:0xff735300);waitingRow.addView(waitingIcon,new LinearLayout.LayoutParams(dp(24),dp(24)));TextView waitingText=label(wait==0?"Waiting account is clear. 471 Comptes d’attente is 0 — nothing parked unexplained."
            :"Waiting account · 471 Comptes d’attente · "+money(Math.abs(wait))+" parked · review age and reason",15,wait==0?0xff075b36:0xff735300,true);LinearLayout.LayoutParams waitingTextLp=new LinearLayout.LayoutParams(0,-2,1);waitingTextLp.leftMargin=dp(12);waitingRow.addView(waitingText,waitingTextLp);waiting.addView(waitingRow);accountingBookList.addView(waiting);
        renderAccountingAttention();
    }
    protected void renderAccountingAttention(){
        List<AccountingAttentionPolicy.Finding> findings=AccountingAttentionPolicy.ordered(accountingAttention);int count=AccountingAttentionPolicy.counted(findings);boolean hasSim=count<findings.size();
        if(findings.isEmpty()){LinearLayout clear=card(0xffe0efe5);((GradientDrawable)clear.getBackground()).setStroke(dp(1),0xffb8d9c5);clear.addView(label("✓  Nothing needs accounting attention.",15,0xff075b36,true));accountingBookList.addView(clear);return;}
        LinearLayout box=card(WHITE);((GradientDrawable)box.getBackground()).setStroke(dp(1),0xffead59a);LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);TextView icon=label("!",16,0xff735300,true);icon.setGravity(Gravity.CENTER);icon.setBackground(bg(AMBER,999));header.addView(icon,new LinearLayout.LayoutParams(dp(32),dp(32)));TextView title=label("Needs accounting attention · "+count,17,INK,true);LinearLayout.LayoutParams titleLp=new LinearLayout.LayoutParams(0,-2,1);titleLp.leftMargin=dp(10);header.addView(title,titleLp);box.addView(header);attentionRule(box);
        for(int i=0;i<findings.size();i++){AccountingAttentionPolicy.Finding f=findings.get(i);LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);LinearLayout text=column();String id=f.reference.isEmpty()?f.reason:shortAccountRef(f.reference);LinearLayout idLine=row();idLine.setGravity(Gravity.CENTER_VERTICAL);idLine.addView(label(id,14,INK,true));if(f.sim){TextView sim=label("SIM",10,0xff735300,true);sim.setGravity(Gravity.CENTER);sim.setPadding(dp(7),dp(3),dp(7),dp(3));sim.setBackground(bg(AMBER,99));LinearLayout.LayoutParams slp=new LinearLayout.LayoutParams(-2,-2);slp.leftMargin=dp(6);idLine.addView(sim,slp);}text.addView(idLine);if(!f.reference.isEmpty())text.addView(label(f.reason,12,MUTED,false));line.addView(text,new LinearLayout.LayoutParams(0,-2,1));ImageView arrow=new ImageView(this);arrow.setImageResource(R.drawable.ic_finance_back_chevron);arrow.setRotation(180);arrow.setColorFilter(MUTED);line.addView(arrow,dp(20),dp(20));line.setPadding(0,dp(10),0,dp(10));box.addView(line);line.setOnClickListener(v->{if("INTAKE_PRICE".equals(f.kind)){QualityBatchEntity batch=findIntakeBatch(f.reference);if(batch!=null)showActualPurchasePriceDialog(batch);return;}accountingFilter="All";accountingQuery="";if("TRIAL_DIFFERENCE".equals(f.kind))accountingRoute="TRIAL";else if("BALANCE_DIFFERENCE".equals(f.kind))accountingRoute="BS";else{accountingRoute="JOURNALS";accountingQuery=f.reference;}render();});if(i<findings.size()-1)attentionRule(box);}
        if(hasSim){TextView foot=label("SIM findings are labelled, never counted.",11,MUTED,false);LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.topMargin=dp(8);box.addView(foot,fp);}LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(12);accountingBookList.addView(box,lp);
    }
    protected void accountingMetricPair(String left,long a,String as,String right,long b,String bs){
        LinearLayout grid=row();grid.setGravity(Gravity.TOP);grid.addView(accountMetric(left,FinanceDisplay.money(a),as,"Money in bank & cash".equals(left)),new LinearLayout.LayoutParams(0,-2,1));
        View spacer=new View(this);grid.addView(spacer,dp(14),1);grid.addView(accountMetric(right,signed(b),bs,false),new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams gridLp=new LinearLayout.LayoutParams(-1,-2);gridLp.topMargin=dp(14);content.addView(grid,gridLp);
    }
    protected void accountingMetricPair(String left,long a,String as,String right,String b,String bs){
        LinearLayout grid=row();grid.setGravity(Gravity.TOP);grid.addView(accountMetric(left,FinanceDisplay.money(a),as,"Money in bank & cash".equals(left)),new LinearLayout.LayoutParams(0,-2,1));
        grid.addView(new View(this),dp(10),1);grid.addView(accountMetric(right,b,bs),new LinearLayout.LayoutParams(0,-2,1));content.addView(grid);
    }
    protected View accountMetric(String title,String value,String hint){return accountMetric(title,value,hint,false);}
    protected View accountMetric(String title,String value,String hint,boolean featured){LinearLayout c=card(featured?GREEN:WHITE);c.setMinimumHeight(dp(156));c.addView(label(title,14,featured?0xffd5ebdf:MUTED,true));c.addView(label(value,23,featured?0xffffffff:INK,true));c.addView(label("FCFA · "+hint,12,featured?0xffd5ebdf:MUTED,false));return c;}
    protected void accountingNav(String title,String detail,String route){
        LinearLayout c=card(WHITE);LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);LinearLayout text=column();text.addView(label(title,17,INK,true));text.addView(label(detail,13,MUTED,false));line.addView(text,new LinearLayout.LayoutParams(0,-2,1));ImageView arrow=new ImageView(this);arrow.setImageResource(R.drawable.ic_finance_back_chevron);arrow.setColorFilter(0xff6b6254);arrow.setRotation(180);arrow.setPadding(dp(7),dp(7),dp(7),dp(7));arrow.setBackground(bg(BUTTON_SAND,999));line.addView(arrow,new LinearLayout.LayoutParams(dp(28),dp(28)));c.addView(line);c.setOnClickListener(v->{if("ARAP".equals(route)){arapReturnAccountCode="";arapInitialSection="BUYERS";}accountingRoute=route;accountingFilter="All";render();});(accountingBookList==null?content:accountingBookList).addView(c);
    }
    protected void accountingNavValue(String title,String detail,String value,String caption,String route){
        LinearLayout c=card(WHITE);LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);LinearLayout text=column();text.addView(label(title,17,INK,true));text.addView(label(detail,13,MUTED,false));line.addView(text,new LinearLayout.LayoutParams(0,-2,1));LinearLayout amount=column();amount.setGravity(Gravity.RIGHT);amount.addView(label(value,16,INK,true));amount.addView(label(caption,12,MUTED,true));line.addView(amount);c.addView(line);c.setOnClickListener(v->{accountingRoute=route;accountingFilter="All";render();});(accountingBookList==null?content:accountingBookList).addView(c);
    }
}
