package com.afrinuts.farmos.ui.finance;

import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Toast;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.AccountingCore;
import com.afrinuts.farmos.utils.FinanceDisplay;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.gson.JsonObject;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.UUID;

/** Chief-only payment door for an approved expense. */
final class RecordPaymentDialog {
    private RecordPaymentDialog(){}
    static void show(FinanceHubActivity h,ExpenseRecordEntity expense){
        if(!h.chief())return;
        new Thread(()->{
            AppDatabase db=AppDatabase.getInstance(h);long paid=0;for(ExpensePaymentEntity p:db.expensePaymentDao().forExpense(h.farm,expense.id))paid+=p.amount;
            long outstanding=Math.max(0,expense.amountTtc-paid);
            h.runOnUiThread(()->open(h,expense,outstanding));
        }).start();
    }
    private static void open(FinanceHubActivity h,ExpenseRecordEntity e,long outstanding){
        if(outstanding<=0){Toast.makeText(h,"This expense is already paid.",Toast.LENGTH_SHORT).show();return;}
        LinearLayout form=new LinearLayout(h);form.setOrientation(LinearLayout.VERTICAL);
        h.field(form,"Outstanding",h.label(FinanceDisplay.money(outstanding)+" FCFA",17,FinanceHubState.INK,true));
        EditText amount=h.input(form,"Amount paid · FCFA",String.valueOf(outstanding),true);
        Spinner method=new Spinner(h);h.styleManualAccountPicker(method,Arrays.asList("Bank transfer","Wave","Orange Money","Cash","Founder-paid"));h.field(form,"Method",method);
        EditText ref=h.input(form,"Reference · transfer / transaction / voucher","",false);
        android.widget.TextView date=h.dateField(form,"Value date");
        h.showForm("Record payment",form,"Record payment",()->{
            long value=h.parseAmount(amount.getText().toString());if(value<=0||value>outstanding){Toast.makeText(h,"Payment cannot exceed the outstanding "+FinanceDisplay.money(outstanding)+" FCFA.",Toast.LENGTH_LONG).show();return false;}
            if(ref.getText().toString().trim().isEmpty()){Toast.makeText(h,"Enter the bank reference, transaction ID or cash voucher number.",Toast.LENGTH_LONG).show();return false;}
            String[] methods={"BANK","WAVE","ORANGE_MONEY","CASH","FOUNDER_PAID"};String m=methods[method.getSelectedItemPosition()];
            ExpensePaymentEntity p=new ExpensePaymentEntity();p.id=UUID.randomUUID().toString();p.farmId=h.farm;p.expenseId=e.id;p.supplierId=e.supplierId;p.payeeName=e.payeeName;p.amount=value;p.method=m;p.reference=ref.getText().toString().trim();p.valueDate=String.valueOf(date.getTag());p.recordedByUid=new SessionManager(h).getUserUid();p.recordedByCapacity=h.capacity;p.accountCode="CASH".equals(m)?"571":"521";p.createdAt=System.currentTimeMillis();p.updatedAt=p.createdAt;p.simulation=e.simulation;
            new Thread(()->{
                AppDatabase db=AppDatabase.getInstance(h);db.expensePaymentDao().save(p);
                AccountingCore.Entry entry=new AccountingCore.Entry();entry.journal="CASH".equals(m)?"CAI":"BAN";entry.date=LocalDate.parse(p.valueDate).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();entry.sourceId="EXPENSE_PAYMENT:"+p.id;entry.sourceKind="EXPENSE_PAYMENT";entry.simulation=p.simulation;entry.narration="Payment · "+e.payeeName+" · "+p.reference;
                entry.lines.add(line("401","We owe suppliers","Fournisseurs · "+e.payeeName,value,0,e));entry.lines.add(line(p.accountCode,"Bank / cash","Payment account",0,value,e));new AccountingCore(h,h.farm).postAutomatic(entry);p.journalEntryId=entry.id;db.expensePaymentDao().save(p);db.syncDao().insert(new SyncEntity("expense_payment",p.id,String.valueOf(h.farm),SyncEntity.SyncAction.CREATE));SyncManager.getInstance(h).triggerAutoSync();h.runOnUiThread(()->{Toast.makeText(h,"Payment recorded",Toast.LENGTH_SHORT).show();ExpensesScreen.refresh(h);});
            }).start();return true;
        });
    }
    private static JsonObject line(String code,String name,String label,long debit,long credit,ExpenseRecordEntity e){JsonObject o=new JsonObject();o.addProperty("code",code);o.addProperty("name",name);o.addProperty("label",label);o.addProperty("debit",debit);o.addProperty("credit",credit);o.addProperty("subledgerRef",e.supplierId.isEmpty()?e.payeeName:e.supplierId);return o;}
}
