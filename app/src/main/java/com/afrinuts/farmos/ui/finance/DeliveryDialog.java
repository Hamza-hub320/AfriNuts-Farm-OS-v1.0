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

public abstract class DeliveryDialog extends ReasonDialog {
    protected void deliveryDialog(JsonObject sale){
        LinearLayout form=column();TextView date=dateField(form,"Delivery date (required)");
        Spinner type=new Spinner(this);String[] labels={"Buyer confirmation","Transporter proof of delivery","Exporter receipt"};
        type.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels));field(form,"Evidence type",type);
        EditText note=input(form,"Evidence note (required)","",false);note.setMinLines(3);evidenceField(form);
        showForm("Record delivery",form,"Record delivery",()->{
            String why=note.getText().toString().trim();if(why.isEmpty()){note.setError("Evidence is required");return false;}
            String day=String.valueOf(date.getTag());
            if(LocalDate.parse(day).isAfter(LocalDate.now())){date.setError("Delivery date cannot be in the future");return false;}
            JsonObject f=new JsonObject();f.addProperty("deliveryDate",day);f.addProperty("evidenceNote",why);
            f.addProperty("evidenceType",new String[]{"BUYER_CONFIRMATION","TRANSPORTER_POD","EXPORTER_RECEIPT"}[type.getSelectedItemPosition()]);
            f.addProperty("dispatched",true);addEvidence(f);submit("DELIVERY",sale,f,"DELIVERY_RECORDED");return true;
        });
    }
    protected void submit(String kind,JsonObject sale,JsonObject fields,String audit){
        new Thread(()->{
            try{
                FinanceStore store=new FinanceStore(this,farm);store.append(kind,sale,fields,audit);
                JsonObject merged=store.withLocal(data.deepCopy());
                runOnUiThread(()->{
                    data=merged;render();
                    refreshOpenDetail();
                    Toast.makeText(this,"Recorded · syncing to the portal",Toast.LENGTH_SHORT).show();
                    load();
                });
            }catch(Exception e){runOnUiThread(()->Toast.makeText(this,e.getMessage()==null?"Could not record":e.getMessage(),Toast.LENGTH_LONG).show());}
        }).start();
    }
}
