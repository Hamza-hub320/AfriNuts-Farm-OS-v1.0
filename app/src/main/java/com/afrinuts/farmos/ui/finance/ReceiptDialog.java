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

public abstract class ReceiptDialog extends FinanceUi {
    protected void receiptDialog(JsonObject preselected){
        if(!chief())return;
        List<JsonObject> open=new ArrayList<>();
        for(JsonObject s:sales())if(!FinanceState.str(s,"invoiceNumber").isEmpty() && FinanceDisplay.number(s,"outstanding")>0)open.add(s);
        if(preselected!=null){open.clear();open.add(preselected);}
        if(open.isEmpty()){Toast.makeText(this,"No open invoiced sales",Toast.LENGTH_SHORT).show();return;}
        LinearLayout form=column();
        Spinner picker=new Spinner(this);List<String> names=new ArrayList<>();
        for(JsonObject s:open)names.add(FinanceState.str(s,"buyerName")+" · "+shortLot(s)+" · "+FinanceState.str(s,"invoiceNumber"));
        stylePicker(picker,names);
        field(form,"Sale",picker);
        EditText amount=input(form,"Amount received (FCFA)","",true);
        TextView hint=label("",13,MUTED,false);form.addView(hint);
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p){}
            public void onItemSelected(AdapterView<?> p,View v,int i,long id){
                JsonObject s=open.get(i);
                long needed=FinanceDisplay.overdueDays(s)>0?0:Math.max(0,FinanceDisplay.number(s,"expectedUpfront")-FinanceDisplay.number(s,"received"));
                amount.setText(String.valueOf(needed>0?needed:FinanceDisplay.number(s,"outstanding")));
                hint.setText("Expected upfront: "+money(FinanceDisplay.number(s,"expectedUpfront"))+
                    ". Enter the amount actually received.");
            }
        });
        LinearLayout required=row();
        required.setBaselineAligned(false);
        LinearLayout referenceColumn=column(),dateColumn=column();
        required.addView(referenceColumn,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams dateParams=new LinearLayout.LayoutParams(0,-2,1);
        dateParams.leftMargin=dp(12);
        required.addView(dateColumn,dateParams);
        form.addView(required);
        EditText reference=input(referenceColumn,"Bank reference","",false);
        reference.setSingleLine(true);
        reference.setHint("TRF-884120");
        TextView date=dateField(dateColumn,"Value date");
        requiredCaption(referenceColumn); requiredCaption(dateColumn);
        for(View control:new View[]{reference,date}){
            ViewGroup.LayoutParams params=control.getLayoutParams();
            params.height=dp(52);control.setLayoutParams(params);
        }
        TextView bank=label("Company bank account",16,INK,false);
        bank.setGravity(Gravity.CENTER_VERTICAL);bank.setMinHeight(dp(52));
        bank.setPadding(dp(16),0,dp(16),0);bank.setBackground(inputSurface());
        field(form,"Received into",bank);
        evidenceField(form,"Bank advice (optional)");
        showForm("Record receipt",form,"Record receipt",()->{
            long value;
            try{value=Long.parseLong(amount.getText().toString().trim().replace(",",""));}catch(Exception e){amount.setError("Enter a whole FCFA amount");return false;}
            if(value<=0){amount.setError("Amount must be greater than zero");return false;}
            String ref=reference.getText().toString().trim();
            if(ref.isEmpty()){reference.setError("Give the bank reference — a receipt without one cannot be reconciled.");return false;}
            String day=String.valueOf(date.getTag());
            if(LocalDate.parse(day).isAfter(LocalDate.now())){date.setError("Value date cannot be in the future");return false;}
            JsonObject f=new JsonObject();f.addProperty("amountFcfa",value);f.addProperty("bankReference",ref);
            f.addProperty("valueDate",day);f.addProperty("bankAccount","Company bank account");
            addEvidence(f);
            submit("RECEIPT",open.get(picker.getSelectedItemPosition()),f,"RECEIPT_RECORDED");return true;
        });
    }
}
