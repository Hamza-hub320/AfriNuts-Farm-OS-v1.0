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

public abstract class NewAccountDialog extends ActualPurchasePriceDialog {
    protected void newAccountDialog(){
        LinearLayout form=column();form.setPadding(dp(8),0,dp(8),0);
        LinearLayout badges=row();badges.setGravity(Gravity.CENTER_VERTICAL);TextView manual=label("MANUAL · TYPED BY HAND",11,0xff735300,true);manual.setBackground(bg(AMBER,24));manual.setPadding(dp(12),dp(6),dp(12),dp(6));badges.addView(manual);TextView chiefOnly=label("CHIEF ONLY",11,0xff735300,true);chiefOnly.setBackground(bg(AMBER,24));chiefOnly.setPadding(dp(12),dp(6),dp(12),dp(6));LinearLayout.LayoutParams chiefLp=new LinearLayout.LayoutParams(-2,-2);chiefLp.leftMargin=dp(8);badges.addView(chiefOnly,chiefLp);LinearLayout.LayoutParams badgesLp=new LinearLayout.LayoutParams(-1,-2);badgesLp.bottomMargin=dp(14);form.addView(badges,badgesLp);
        FrameLayout explanation=new FrameLayout(this);explanation.setMinimumHeight(dp(120));explanation.setBackground(bg(0xfff6f1e7,18));((GradientDrawable)explanation.getBackground()).setStroke(dp(1),0xffe9e1cf);TextView explanationText=label("Farm OS auto-writes journal entries to accounts that already exist. A new account is created here, by a chief, and nowhere else.",16,0xff3d3a35,true);explanationText.setGravity(Gravity.CENTER_VERTICAL);explanationText.setPadding(dp(16),dp(12),dp(16),dp(12));explanation.addView(explanationText,new FrameLayout.LayoutParams(-1,-1));LinearLayout.LayoutParams explanationLp=new LinearLayout.LayoutParams(-1,-2);explanationLp.bottomMargin=dp(12);form.addView(explanation,explanationLp);
        EditText code=input(form,"Account code","",true),name=input(form,"Plain name — what the team calls it","",false),labelInput=input(form,"French label — SYSCOHADA", "",false);Spinner type=new Spinner(this);String[] types={"1 · Money put in & borrowed","2 · Fixed assets","3 · Stock","4 · Who owes whom","5 · Bank & cash","6 · Costs","7 · Sales income","8 · Other income/expenses (HAO)","9 · Per-lot tracking"};stylePicker(type,Arrays.asList(types));field(form,"Type",type);Spinner parent=new Spinner(this);List<String> parentChoices=new ArrayList<>();parentChoices.add("No parent account");for(AccountingCore.Account a:accountingAccounts)parentChoices.add(a.code+" · "+a.name);stylePicker(parent,parentChoices);field(form,"Parent account",parent);
        FrameLayout preview=new FrameLayout(this);preview.setBackground(bg(0xfffbf8f1,18));((GradientDrawable)preview.getBackground()).setStroke(dp(1),0xffe9e1cf);LinearLayout previewBody=column();previewBody.setPadding(dp(16),dp(12),dp(16),dp(12));preview.addView(previewBody,new FrameLayout.LayoutParams(-1,-2));previewBody.addView(label("HOW IT WILL READ IN THE CHART",11,MUTED,true));TextView previewName=label("New account",16,INK,true);previewBody.addView(previewName);TextView previewMeta=label("Code · SYSCOHADA label",13,MUTED,false);previewBody.addView(previewMeta);TextView previewParent=label("No parent account · balance 0",12,MUTED,false);previewBody.addView(previewParent);LinearLayout.LayoutParams previewLp=new LinearLayout.LayoutParams(-1,-2);previewLp.topMargin=dp(14);form.addView(preview,previewLp);
        Runnable updatePreview=()->{String accountName=name.getText().toString().trim();String accountCode=code.getText().toString().trim();String french=labelInput.getText().toString().trim();String parentText=String.valueOf(parent.getSelectedItem());previewName.setText(accountName.isEmpty()?"New account":accountName);previewMeta.setText((accountCode.isEmpty()?"Code":accountCode)+" · "+(french.isEmpty()?"SYSCOHADA label":french));previewParent.setText(("No parent account".equals(parentText)?"No parent account":"under "+parentText)+" · balance 0");};
        android.text.TextWatcher previewWatcher=new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){updatePreview.run();}public void afterTextChanged(android.text.Editable e){}};code.addTextChangedListener(previewWatcher);name.addTextChangedListener(previewWatcher);labelInput.addTextChangedListener(previewWatcher);parent.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){updatePreview.run();}});updatePreview.run();
        showForm("New account",form,"Add account",()->{
            try{String cls=String.valueOf(type.getSelectedItem()).substring(0,1);String parentValue=String.valueOf(parent.getSelectedItem());String parentCode="No parent account".equals(parentValue)?"":parentValue.split(" · ",2)[0];AccountingCore.Account a=new AccountingCore.Account(code.getText().toString().trim(),name.getText().toString().trim(),labelInput.getText().toString().trim(),types[type.getSelectedItemPosition()].substring(4),cls,parentCode);new Thread(()->{try{new AccountingCore(this,farm).saveAccount(a,true);runOnUiThread(()->reloadAccounting());}catch(Exception e){runOnUiThread(()->Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show());}}).start();return true;}catch(Exception e){Toast.makeText(this,"Check account fields",Toast.LENGTH_LONG).show();return false;}
        },false);
    }
}
