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

public abstract class ReverseReceiptDialog extends DeliveryDialog {
    protected void reverseReceiptPicker(JsonObject sale,List<JsonObject> receipts){
        LinearLayout rows=column();
        List<Runnable> choices=new ArrayList<>();
        for(int i=0;i<receipts.size();i++){
            JsonObject receipt=receipts.get(i);
            String choice=joined(money(FinanceDisplay.number(receipt,"amountFcfa")),
                FinanceState.str(receipt,"bankReference"),displayWhen(receipt,"valueDate"));
            TextView row=label(choice,16,INK,true);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinHeight(dp(56));
            row.setPadding(dp(16),dp(10),dp(16),dp(10));
            GradientDrawable surface=bg(WHITE,16);
            android.content.res.ColorStateList ripple=android.content.res.ColorStateList.valueOf(0x220E6B3C);
            row.setBackground(new android.graphics.drawable.RippleDrawable(ripple,surface,null));
            LinearLayout.LayoutParams rowParams=new LinearLayout.LayoutParams(-1,-2);
            rows.addView(row,rowParams);
            choices.add(()->reasonDialog(sale,receipt,"RECEIPT_REVERSAL","RECEIPT_REVERSED"));
            if(i<receipts.size()-1){
                View divider=new View(this);divider.setBackgroundColor(0xffe9e1cf);
                LinearLayout.LayoutParams dividerParams=new LinearLayout.LayoutParams(-1,dp(1));
                dividerParams.setMargins(dp(12),dp(5),dp(12),dp(5));
                rows.addView(divider,dividerParams);
            }
        }
        FinanceFormDialog dialog=new FinanceFormDialog();
        dialog.title="Reverse receipt";dialog.form=rows;dialog.choiceActions=choices;dialog.choiceMode=true;
        dialog.show(getSupportFragmentManager(),"reverse-receipt-picker");
    }
}
