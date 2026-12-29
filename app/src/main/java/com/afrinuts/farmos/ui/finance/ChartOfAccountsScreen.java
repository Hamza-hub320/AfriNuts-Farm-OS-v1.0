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

public abstract class ChartOfAccountsScreen extends AccountingHomeScreen {
    protected void chartScreen(){
        chartSticky.removeAllViews();
        LinearLayout shell=(LinearLayout)getLayoutInflater().inflate(R.layout.finance_chart_filter_shell,chartSticky,false);
        chartSticky.addView(shell);
        TextView back=shell.findViewById(R.id.chartBackToAccounting);back.setOnClickListener(v->{accountingRoute="HOME";render();});
        EditText search=shell.findViewById(R.id.chartSearch);search.setText(accountingQuery);
        LinearLayout filters=shell.findViewById(R.id.chartFilters);String[] options={"All","With a balance","Inactive"};
        for(int i=0;i<options.length;i++){String f=options[i];TextView filter=chartFilterChip(f,accountingFilter.equals(f),()->{accountingFilter=f;chartVisibleLimit=8;render();});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(44));if(i>0)lp.leftMargin=dp(8);filters.addView(filter,lp);}
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){accountingQuery=s.toString();renderChartRows();}public void afterTextChanged(android.text.Editable e){}});
        renderChartRows();
    }
    protected TextView chartFilterChip(String text,boolean active,Runnable run){
        TextView filter=label(text,14,active?WHITE:MUTED,true);filter.setGravity(Gravity.CENTER);filter.setPadding(dp(16),0,dp(16),0);filter.setBackground(bg(active?INK:0xfffbf8f1,28));
        if(!active)((GradientDrawable)filter.getBackground()).setStroke(dp(1),0xffe4dac5);
        filter.setOnClickListener(v->run.run());return filter;
    }
    protected void renderChartRows(){
        View old=content.findViewWithTag("account-chart-rows");if(old!=null)content.removeView(old);
        LinearLayout rows=column();rows.setTag("account-chart-rows");String current="";String q=accountingQuery.toLowerCase(Locale.ROOT);int shown=0,matching=0;
        for(AccountingCore.Account a:accountingAccounts){long bal=ledgerBalance(a.code);boolean inactive=!a.active;
            if("Inactive".equals(accountingFilter)!=inactive)continue;if("With a balance".equals(accountingFilter)&&bal==0)continue;
            if(!q.isEmpty()&&!a.code.contains(q)&&!a.name.toLowerCase(Locale.ROOT).contains(q)&&!a.label.toLowerCase(Locale.ROOT).contains(q))continue;
            if(matching++>=chartVisibleLimit)continue;
            if(!current.equals(a.className)){current=a.className;TextView classHeading=label(current.toUpperCase(Locale.ROOT),14,MUTED,true);LinearLayout.LayoutParams headingLp=new LinearLayout.LayoutParams(-1,-2);headingLp.topMargin=shown==0?dp(18):dp(30);headingLp.bottomMargin=dp(4);rows.addView(classHeading,headingLp);}
            LinearLayout item=card(WHITE);LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);LinearLayout left=column();left.addView(label(a.name,16,INK,true));LinearLayout code=row();TextView codePill=label(a.code,13,0xff80601b,true);codePill.setGravity(Gravity.CENTER);codePill.setPadding(dp(10),dp(4),dp(10),dp(4));codePill.setBackground(bg(BUTTON_SAND,24));code.addView(codePill);LinearLayout.LayoutParams labelLp=new LinearLayout.LayoutParams(-2,-2);labelLp.leftMargin=dp(4);code.addView(label(a.label,13,MUTED,false),labelLp);left.addView(code);line.addView(left,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout value=column();value.setGravity(Gravity.RIGHT);value.addView(label(FinanceDisplay.money(Math.abs(bal)),17,INK,true));value.addView(label(bal==0&&"471".equals(a.code)?"0 · clear ✓":bal==0?"—":(bal>0?"debit":"credit"),12,MUTED,true));line.addView(value);item.addView(line);
            item.setAlpha(a.active?1f:.7f);item.setOnClickListener(v->{selectedAccountCode=a.code;accountingRoute="ACCOUNT";render();});rows.addView(item);shown++;
        }
        if(shown==0)rows.addView(cardText("No accounts match this filter.",WHITE));
        else if(matching>shown){TextView more=label("Show more accounts  ↓",14,GREEN,true);more.setGravity(Gravity.CENTER);more.setPadding(0,dp(12),0,dp(12));more.setOnClickListener(v->{chartVisibleLimit+=8;renderChartRows();});rows.addView(more);}
        content.addView(rows);
    }
}
