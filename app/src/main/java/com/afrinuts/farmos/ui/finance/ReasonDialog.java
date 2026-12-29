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

public abstract class ReasonDialog extends ReceiptDialog {
    protected void reasonDialog(JsonObject sale,JsonObject original,String kind,String audit){
        LinearLayout form=column();
        if(kind.equals("WAIVER")){
            FrameLayout warning=new FrameLayout(this);
            GradientDrawable surface=bg(AMBER,17);surface.setStroke(dp(1),0xffdfcb9d);
            warning.setBackground(surface);warning.setPadding(dp(14),dp(14),dp(14),dp(14));
            LinearLayout line=row();line.setGravity(Gravity.TOP);
            ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.ic_audit_warning);
            icon.setColorFilter(0xff805d11);line.addView(icon,dp(22),dp(22));
            TextView message=label("CEO only. This lets the truck leave before the "+money(shortfall(sale))+
                " upfront is recorded received. The waiver, your name and the reason stay on the sale, approval screen and audit trail.",15,0xff805d11,true);
            message.setPadding(dp(10),0,0,0);line.addView(message,new LinearLayout.LayoutParams(0,-2,1));
            warning.addView(line);form.addView(warning);
        }
        EditText reason=input(form,"Reason (required)","",false);
        reason.setMinLines(3);
        if(kind.equals("WAIVER")){
            reason.setGravity(Gravity.TOP|Gravity.START);
            ViewGroup.LayoutParams reasonSize=reason.getLayoutParams();reasonSize.height=dp(96);reason.setLayoutParams(reasonSize);
            reason.setHint("Why is this lot leaving before the upfront is recorded?");
            View caption=form.getChildAt(form.getChildCount()-2);
            if(caption instanceof TextView){
                android.text.SpannableString text=new android.text.SpannableString("Reason (required)");
                text.setSpan(new android.text.style.ForegroundColorSpan(0xffb3402a),7,text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ((TextView)caption).setText(text);
            }
            form.addView(label("Recorded by "+sessionManager.getUserName()+
                " (CEO). The upfront stays outstanding until the receipt is recorded — a waiver is not a payment.",13,MUTED,false));
        }
        showForm(kind.equals("WAIVER")?"Waive dispatch gate":kind.equals("RECEIPT_REVERSAL")?"Reverse receipt":"Reverse delivery",form,
            kind.equals("WAIVER")?"Record waiver":"Record reversal",()->{
                String why=reason.getText().toString().trim();if(why.isEmpty()){reason.setError("A reason is required");return false;}
                JsonObject f=new JsonObject();f.addProperty("reason",why);
                if(original!=null) {
                    f.addProperty("reversesId",FinanceState.str(original,"id"));
                    if(kind.equals("RECEIPT_REVERSAL"))f.addProperty("reversedAmountFcfa",FinanceDisplay.number(original,"amountFcfa"));
                }
                submit(kind,sale,f,audit);return true;
            });
    }
}
