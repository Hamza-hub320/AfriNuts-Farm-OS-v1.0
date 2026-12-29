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

public abstract class ReverseEntryDialog extends ManualJournalDialog {
    protected void reverseEntryDialog(AccountingCore.Entry original){EditText reason=new EditText(this);reason.setHint("Why is this entry being reversed? (required)");reason.setMinLines(3);reason.setGravity(Gravity.TOP);reason.setBackground(inputSurface());reason.setPadding(dp(14),dp(10),dp(14),dp(10));new MaterialAlertDialogBuilder(this).setTitle("Reverse "+original.number).setMessage("The original remains in the journal. A mirror entry is added with your typed reason.").setView(reason).setNegativeButton("Cancel",null).setPositiveButton("Record reversal",(d,w)->{String why=reason.getText().toString().trim();if(why.isEmpty()){Toast.makeText(this,"A reason is required",Toast.LENGTH_LONG).show();return;}AccountingCore.Entry reversal=new AccountingCore.Entry();reversal.journal=original.journal;reversal.date=System.currentTimeMillis();reversal.sourceId="REVERSAL:"+original.id;reversal.sourceKind="REVERSAL";reversal.reversesId=original.id;reversal.reason=why;reversal.narration="Reversal of "+original.number+" — "+why;reversal.simulation=original.simulation;for(JsonElement item:original.lines){JsonObject old=item.getAsJsonObject();JsonObject l=old.deepCopy();long dr=num(old,"debit"),cr=num(old,"credit");l.addProperty("debit",cr);l.addProperty("credit",dr);reversal.lines.add(l);}new Thread(()->{try{new AccountingCore(this,farm).post(reversal);runOnUiThread(()->reloadAccounting());}catch(Exception ex){runOnUiThread(()->Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show());}}).start();}).show();}
}
