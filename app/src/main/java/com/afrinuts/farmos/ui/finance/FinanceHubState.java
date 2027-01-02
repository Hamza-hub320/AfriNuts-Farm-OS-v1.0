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

public abstract class FinanceHubState extends BaseHubActivity {
    protected ScrollView focusedScroll;
    protected static final String UNRECORDED_SUPPLIER=SupplierLedgerPosition.UNRECORDED;

    public static final String EXTRA_FINANCE_SALE_ID="finance_sale_id";
    public static final String EXTRA_OPEN_RECORD_TYPE="finance_open_record_type", EXTRA_OPEN_RECORD_ID="finance_open_record_id";
    protected static final int INK=0xff1c1b1a, MUTED=0xff59544c, GREEN=0xff0e6b3c, SAND=0xffd9c7a7, BUTTON_SAND=0xfff3ead8,
        AMBER=0xfff2e6c9, RED=0xfff5dfd9, WHITE=0xffffffff;
    protected final PortalApiClient api=new PortalApiClient();
    protected JsonObject data=new JsonObject();
    protected LinearLayout content;
    protected LinearLayout chartSticky;
    protected LinearLayout accountDetailSticky;
    protected LinearLayout journalEntrySticky;
    protected LinearLayout trialBalanceSticky;
    protected LinearLayout profitLossSticky;
    protected LinearLayout balanceSheetSticky;
    protected LinearLayout marginSticky;
    protected LinearLayout arapSticky;
    protected LinearLayout expenseRows,expenseLegacyLine;
    protected TextView expenseTotal,expenseDue,expenseWaiting,expenseDue30,expenseEmpty,expenseHomeSub,expenseWaitingSub,expenseApprovedSub,expenseDueSub,expenseReviewSub;
    protected LinearLayout arapBuyerCard, arapSupplierCard;
    protected LinearLayout accountingBookList;
    protected ScrollView financeScroll;
    protected TabLayout tabs;
    protected FloatingActionButton fab;
    protected String capacity="";
    protected String[] keys;
    protected String filter="All";
    protected String auditFilter="All", auditSaleId=null;
    protected long farm=1;
    protected boolean loaded=false, offline=false, openedFromLink=false;
    protected Dialog detailDialog;
    protected JsonObject selected;
    protected String focusedSaleId="", focusedType="";
    protected String detailMode="", detailOriginTab="";
    protected int detailOriginScrollY=0;
    protected boolean suppressDetailOriginReturn=false;
    protected String expenseJournalOriginId="";
    protected int expenseJournalOriginScrollY=0;
    protected String accountingRoute="HOME", accountingFilter="All", accountingQuery="", selectedAccountCode="", selectedEntryId="";
    protected String arapReturnAccountCode="", arapInitialSection="BUYERS";
    protected String trialPeriod="January 2027";
    protected java.time.YearMonth expensePeriod=java.time.YearMonth.now();
    protected String marginFilter="Sold lots";
    protected String marginQuery="";
    protected String marginProgrammeFilter="";
    protected int marginListScrollY=0;
    protected boolean restoreMarginListScroll=false;
    protected String selectedMarginLotId="";
    protected final List<QualityBatchEntity> marginBatches=new ArrayList<>();
    protected final List<AccountingCore.Account> accountingAccounts=new ArrayList<>();
    protected final List<AccountingCore.Entry> accountingEntries=new ArrayList<>();
    protected AccountingCore.IntakeGuide intakeGuide=new AccountingCore.IntakeGuide();
    protected int chartVisibleLimit=8;
    protected final List<AccountingAttentionPolicy.Finding> accountingAttention=new ArrayList<>();
    protected SupplierAging supplierPositionCache;

    protected FrameLayout detailPane;
    protected java.io.File pendingEvidence;
    protected String pendingEvidenceName;
    protected TextView evidencePicker;
    protected static final class MarginLot {
        JsonObject sale,batch;String id="",grade="",programme="CONV";double weight;long revenue,cost,direct;boolean simulation;java.time.LocalDate date=java.time.LocalDate.of(2027,1,1);
    }
    protected static final class SupplierAgeLine {long date,amount;String lotRef;SupplierAgeLine(long date,long amount,String lotRef){this.date=date;this.amount=amount;this.lotRef=lotRef;}}
    protected static final class AgingParty {String ref,name,secondary;long amount;AgingParty(String ref,String name,String secondary,long amount){this.ref=ref;this.name=name;this.secondary=secondary;this.amount=amount;}}
    protected static final class SupplierAging {final long[] totals=new long[4];final List<Map<String,Long>> bySupplier=new ArrayList<>();final List<Map<String,Integer>> oldestDaysByBucket=new ArrayList<>();final Map<String,Long> balances=new LinkedHashMap<>();long undated;SupplierAging(){for(int i=0;i<4;i++){bySupplier.add(new LinkedHashMap<>());oldestDaysByBucket.add(new HashMap<>());}}}
    protected void addAttention(String kind,String reference,String reason,long amount,boolean sim){AccountingAttentionPolicy.add(accountingAttention,kind,reference,reason,amount,sim);}
    protected boolean chief(){return capacity.equals("CEO")||capacity.equals("CFO");}
}
