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

public abstract class ActualPurchasePriceDialog extends IntakePriceGuideDialog {
    protected QualityBatchEntity findIntakeBatch(String reference){for(QualityBatchEntity batch:marginBatches)if(reference.equals(batch.getBatchNumber()))return batch;return null;}
    protected void showActualPurchasePriceDialog(QualityBatchEntity batch){
        if(!chief()||batch==null)return;new Thread(()->{AppDatabase db=AppDatabase.getInstance(this);com.afrinuts.farmos.data.local.entity.SupplierEntity supplier=batch.getSupplierId()==null?null:db.supplierDao().getSupplierById(batch.getSupplierId());String name=supplier==null?"Unknown supplier":supplier.getName();boolean posted=new AccountingCore(this,farm).hasPostedIntake(batch.getId());runOnUiThread(()->showActualPurchasePriceDialog(batch,supplier,name,posted));}).start();
    }
    protected void showActualPurchasePriceDialog(QualityBatchEntity batch,com.afrinuts.farmos.data.local.entity.SupplierEntity supplier,String supplierName,boolean posted){
        if(!chief()||batch==null)return;String id=batch.getBatchNumber()==null?"":batch.getBatchNumber();QualityBatchEntity.QualityGrade grade=batch.getIntakeGrade()==null?batch.getQualityGrade():batch.getIntakeGrade();long guide=intakeGuide.forGrade(grade);long prefill=batch.getPurchasePricePerKgFcfa()>0?batch.getPurchasePricePerKgFcfa():guide;
        LinearLayout form=column();form.setPadding(dp(18),dp(6),dp(18),0);
        LinearLayout summary=card(WHITE);summary.setPadding(dp(14),dp(12),dp(14),dp(12));summary.addView(label("Lot · "+shortAccountRef(id),16,INK,true));TextView supplierText=label(supplierName,14,MUTED,false);supplierText.setSingleLine(false);supplierText.setMaxLines(2);supplierText.setEllipsize(null);summary.addView(supplierText);summary.addView(label(prettyGrade(String.valueOf(grade))+" · "+FinanceDisplay.money(Math.round(batch.getWeightKg()))+" kg",13,MUTED,false));form.addView(summary);
        TextView guidePill=label("Guide — prefill only · "+(intakeGuide.confirmed?intakeGuide.season:"Unconfirmed guide")+" · "+FinanceDisplay.money(guide)+" FCFA/kg",12,GREEN,true);guidePill.setPadding(dp(12),dp(8),dp(12),dp(8));guidePill.setBackground(bg(0xffe0efe5,24));LinearLayout.LayoutParams guideLp=new LinearLayout.LayoutParams(-2,-2);guideLp.topMargin=dp(10);form.addView(guidePill,guideLp);
        EditText actual=accountInput("",String.valueOf(prefill));actual.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);addDialogPriceField(form,"Actual price paid",actual);
        LinearLayout amountCard=card(0xfff6f1e7);amountCard.setPadding(dp(14),dp(12),dp(14),dp(12));TextView computed=label("",14,INK,true);amountCard.addView(computed);LinearLayout.LayoutParams amountLp=new LinearLayout.LayoutParams(-1,-2);amountLp.topMargin=dp(10);form.addView(amountCard,amountLp);
        EditText reason=accountInput("","");reason.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);reason.setMinLines(2);TextView reasonHelper=null;if(posted){addDialogTextField(form,"Reason for changing a posted price",reason);reasonHelper=label("Required because this lot is already in the books. The change posts a correction journal — the old entry is reversed, never edited.",12,MUTED,false);LinearLayout.LayoutParams helperLp=new LinearLayout.LayoutParams(-1,-2);helperLp.topMargin=dp(5);form.addView(reasonHelper,helperLp);}
        Runnable update=()->{long price=positive(actual);if(price>0){computed.setText("Purchase amount · "+FinanceDisplay.money(Math.round(batch.getWeightKg()*price))+" FCFA");computed.setTextColor(INK);}else{computed.setText("Purchase amount · enter a valid price");computed.setTextColor(MUTED);}};update.run();
        FinanceFormDialog dialog=new FinanceFormDialog();dialog.title="Actual purchase price";dialog.form=form;dialog.confirm="Save price";dialog.enabledWhen=()->{long p=positive(actual);return p>0&&(!posted||p==batch.getPurchasePricePerKgFcfa()||!reason.getText().toString().trim().isEmpty());};
        android.text.TextWatcher watcher=new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){update.run();dialog.refreshActions();}public void afterTextChanged(android.text.Editable e){}};actual.addTextChangedListener(watcher);if(posted)reason.addTextChangedListener(dialogWatcher(dialog));
        dialog.save=()->{long price=positive(actual);String typedReason=posted?reason.getText().toString().trim():"";new Thread(()->{try{new AccountingCore(this,farm).setActualPurchasePrice(batch,price,typedReason,supplier==null?"":supplierName);runOnUiThread(()->{if(dialog.isAdded())dialog.dismiss();Toast.makeText(this,"Actual lot price saved and journal posted",Toast.LENGTH_SHORT).show();load();});}catch(Exception e){runOnUiThread(()->Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show());}}).start();return false;};dialog.show(getSupportFragmentManager(),"actual-purchase-price");
    }
    protected void addDialogPriceField(LinearLayout parent,String title,EditText field){field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);addDialogLabel(parent,title);LinearLayout row=row();row.setGravity(Gravity.CENTER_VERTICAL);row.setBackground(inputSurface());field.setBackgroundColor(Color.TRANSPARENT);field.setPadding(dp(12),dp(8),dp(4),dp(8));row.addView(field,new LinearLayout.LayoutParams(0,dp(54),1));TextView suffix=label("FCFA/kg",13,MUTED,true);suffix.setGravity(Gravity.CENTER);suffix.setPadding(dp(8),0,dp(12),0);row.addView(suffix,new LinearLayout.LayoutParams(-2,dp(54)));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(4);parent.addView(row,lp);}
    protected void addDialogTextField(LinearLayout parent,String title,EditText field){addDialogLabel(parent,title);field.setSingleLine(false);field.setBackground(inputSurface());field.setPadding(dp(12),dp(8),dp(12),dp(8));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(58));lp.topMargin=dp(4);parent.addView(field,lp);}
    protected void addDialogLabel(LinearLayout parent,String title){TextView text=label(title,13,MUTED,true);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(10);parent.addView(text,lp);}
}
