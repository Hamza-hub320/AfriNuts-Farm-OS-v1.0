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

public abstract class FinanceHubController extends FinanceHubState {
    protected abstract void render();
    protected abstract void reconcileIntakeCosts(AccountingCore core);
    protected abstract void postSalesToLedger(AccountingCore core,JsonArray rows);
    protected abstract void computeStatementAttention();
    protected abstract void refreshOpenDetail();
    protected abstract String shortLot(JsonObject sale);
    protected abstract void submit(String kind,JsonObject sale,JsonObject fields,String audit);
    protected abstract long shortfall(JsonObject sale);
    protected abstract String displayWhen(JsonObject item,String key);
    protected abstract void addDialogPriceField(LinearLayout parent,String title,EditText field);
    protected abstract void addDialogTextField(LinearLayout parent,String title,EditText field);
    protected abstract String prettyGrade(String value);
    protected abstract void reloadAccounting();
    protected abstract java.time.LocalDate trialPeriodEnd();
    protected abstract boolean isTrialPeriodOpen();
    protected abstract String product(JsonObject sale);
    protected abstract Map<String,Long> supplierBalances();
    protected abstract ImageView circleIcon(int resource,String description);
    protected abstract TextView detailPill(String value,int foreground,int background,boolean outline);
    protected abstract void openSaleFromEntry(AccountingCore.Entry e);
    protected abstract void openLotFromEntry(String reference);
    protected abstract void trialBalanceScreen();
    protected abstract void profitLossScreen();
    protected abstract void balanceSheetScreen();
    protected abstract long lotLedgerBalance(String lot);
    protected abstract void renderInStoreMargins(List<MarginLot> sold,LinearLayout target);
    protected abstract void renderProgrammeMargins(List<MarginLot> lots,LinearLayout target);
    protected abstract void renderMarginListCard(MarginLot lot,LinearLayout parent);
    protected abstract TextView detailButton(String title,boolean primary,Runnable run);
    protected abstract LinearLayout detailCard();
    protected abstract String joined(String... values);
    protected abstract void detail(JsonObject sale);
    protected abstract void detail(JsonObject sale,String focusKind);
    protected abstract int stateTextColor(JsonObject sale);
    protected abstract int stateBackground(JsonObject sale);
    protected abstract void bar(LinearLayout box,JsonObject sale);
    protected abstract String dueDate(JsonObject sale);
    protected abstract String plural(long count,String one,String many);
    protected abstract String balanceTerm(JsonObject sale);
    protected void load() {
        String uid=sessionManager.getUserUid();
        new Thread(()->{
            try {
                com.afrinuts.farmos.data.local.entity.UserEntity u=AppDatabase.getInstance(this).userDao().getUserByUid(uid);
                if(u!=null && u.getFarmId()>0)farm=u.getFarmId();
                List<QualityBatchEntity> localMarginBatches=AppDatabase.getInstance(FinanceHubController.this).qualityBatchDao().getBatchesByFarmId(farm);
                marginBatches.clear();marginBatches.addAll(localMarginBatches);
                if(chief()) {
                    AccountingCore core=new AccountingCore(FinanceHubController.this,farm);core.seedChart();
                    core.loadRemote();
                    intakeGuide=core.loadIntakeGuide();
                }
                FinanceStore store=new FinanceStore(this,farm);
                JsonObject cached=store.cached();
                JsonObject local=store.withLocal(cached);
                boolean expensesOnly=keys!=null&&keys.length==1&&"EXPENSES".equals(keys[0]);
                if(expensesOnly){runOnUiThread(()->{if(!isFinishing()){data=local;loaded=true;offline=false;render();}});return;}
                if(chief()) {
                    AccountingCore core=new AccountingCore(FinanceHubController.this,farm);core.seedChart();core.loadRemote();
                    intakeGuide=core.loadIntakeGuide();
                    accountingAttention.clear();reconcileIntakeCosts(core);
                    postSalesToLedger(core,local.has("sales")&&local.get("sales").isJsonArray()?local.getAsJsonArray("sales"):new JsonArray());
                    core.repairDispatchedAdjustmentFlags();
                    core.backfillDispatchedPriceCorrections(AppDatabase.getInstance(FinanceHubController.this).qualityBatchDao().getBatchesByFarmId(farm));
                    accountingAccounts.clear();accountingAccounts.addAll(core.accounts(true));
                    accountingEntries.clear();accountingEntries.addAll(core.entries(true));computeStatementAttention();
                }
                runOnUiThread(()->{if(!isFinishing()){data=local;render();}});
                api.financeSales(new PortalApiClient.FinanceCallback(){
                    public void onSuccess(JsonObject response){
                        new Thread(()->{
                            store.cache(response);
                            JsonObject merged=store.withLocal(response.deepCopy());
                            if(chief()) {
                                AccountingCore core=new AccountingCore(FinanceHubController.this,farm);core.seedChart();
                                core.loadRemote();
                                intakeGuide=core.loadIntakeGuide();
                                accountingAttention.clear();
                                reconcileIntakeCosts(core);
                                accountingAccounts.clear();accountingAccounts.addAll(core.accounts(true));
                                postSalesToLedger(core,merged.has("sales")&&merged.get("sales").isJsonArray()?merged.getAsJsonArray("sales"):new JsonArray());
                                core.repairDispatchedAdjustmentFlags();
                                core.backfillDispatchedPriceCorrections(AppDatabase.getInstance(FinanceHubController.this).qualityBatchDao().getBatchesByFarmId(farm));
                                accountingEntries.clear();accountingEntries.addAll(core.entries(true));computeStatementAttention();
                            }
                            marginBatches.clear();marginBatches.addAll(AppDatabase.getInstance(FinanceHubController.this).qualityBatchDao().getBatchesByFarmId(farm));
                            runOnUiThread(()->{if(!isFinishing()){data=merged;loaded=true;offline=false;render();refreshOpenDetail();}});
                        }).start();
                    }
                    public void onError(String message){
                        runOnUiThread(()->{if(!isFinishing()){loaded=true;offline=true;render();}});
                    }
                });
            }catch(Exception e){runOnUiThread(()->{loaded=true;offline=true;render();});}
        }).start();
    }
    protected List<JsonObject> sales(){
        List<JsonObject> list=new ArrayList<>();
        for(JsonElement e:FinanceDisplay.array(data,"sales")) if(e.isJsonObject()) list.add(e.getAsJsonObject());
        return list;
    }
}
