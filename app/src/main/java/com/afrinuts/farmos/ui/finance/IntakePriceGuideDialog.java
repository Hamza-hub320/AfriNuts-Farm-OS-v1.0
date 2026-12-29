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

public abstract class IntakePriceGuideDialog extends ReverseReceiptDialog {
    protected void showIntakePriceDialog(){
        LinearLayout form=column();form.setPadding(dp(18),dp(6),dp(18),0);
        EditText premium=accountInput("",String.valueOf(intakeGuide.premium)),standard=accountInput("",String.valueOf(intakeGuide.standard)),reject=accountInput("",String.valueOf(intakeGuide.reject));
        addDialogPriceField(form,"Premium",premium);addDialogPriceField(form,"Standard",standard);addDialogPriceField(form,"Path B Reject",reject);
        EditText season=accountInput("",intakeGuide.confirmed?intakeGuide.season:"");addDialogTextField(form,"Season",season);
        EditText effective=accountInput("",intakeGuide.effectiveFrom);addDialogTextField(form,"Effective date · YYYY-MM-DD",effective);
        TextView hint=label(intakeGuide.confirmed?"Guide only · prefill for new lots; never posted or applied to existing lots":"Unconfirmed guide · prefill only · never posted",12,MUTED,false);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=dp(8);form.addView(hint,hp);
        FinanceFormDialog[] ref={null};FinanceFormDialog dialog=new FinanceFormDialog();ref[0]=dialog;dialog.title="Season guide prices";dialog.form=form;dialog.confirm="Save guide";
        dialog.enabledWhen=()->positive(premium)>0&&positive(standard)>0&&positive(reject)>0&&!season.getText().toString().trim().isEmpty()&&validIsoDate(effective.getText().toString().trim());
        android.text.TextWatcher watcher=dialogWatcher(dialog);premium.addTextChangedListener(watcher);standard.addTextChangedListener(watcher);reject.addTextChangedListener(watcher);season.addTextChangedListener(watcher);effective.addTextChangedListener(watcher);
        dialog.save=()->{long p=positive(premium),s=positive(standard),r=positive(reject);String se=season.getText().toString().trim(),date=effective.getText().toString().trim();new Thread(()->{try{new AccountingCore(this,farm).saveIntakeGuide(p,s,r,se,date);runOnUiThread(()->{if(dialog.isAdded())dialog.dismiss();Toast.makeText(this,"Shared season guide saved · prefill only",Toast.LENGTH_SHORT).show();load();});}catch(Exception e){runOnUiThread(()->Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show());}}).start();return false;};
        dialog.show(getSupportFragmentManager(),"season-guide-prices");
    }
}
