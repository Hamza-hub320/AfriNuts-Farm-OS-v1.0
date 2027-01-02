package com.afrinuts.farmos.ui.finance;

import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.AccountEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.AccountingCore;
import com.afrinuts.farmos.utils.FinanceDisplay;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.gson.JsonObject;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Chief-only payment door for an approved expense. */
final class RecordPaymentDialog {
    private RecordPaymentDialog(){}
    static void show(FinanceHubActivity h,ExpenseRecordEntity expense){
        if(!h.chief())return;
        new Thread(()->{
            AppDatabase db=AppDatabase.getInstance(h);long paid=0;for(ExpensePaymentEntity p:db.expensePaymentDao().forExpense(h.farm,expense.id))paid+=p.amount;
            long outstanding=Math.max(0,expense.amountTtc-paid);
            List<AccountEntity> accounts=db.accountingDao().accounts(h.farm);com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity category=db.expenseCategoryDao().get(h.farm,expense.categoryKey);String categoryName=ExpensePolicy.label(expense.categoryKey,category);
            h.runOnUiThread(()->open(h,expense,outstanding,accounts,categoryName));
        }).start();
    }
    private static void open(FinanceHubActivity h,ExpenseRecordEntity e,long outstanding,List<AccountEntity> accounts,String categoryName){
        if(outstanding<=0){Toast.makeText(h,"This expense is already paid.",Toast.LENGTH_SHORT).show();return;}
        LinearLayout form=new LinearLayout(h);form.setOrientation(LinearLayout.VERTICAL);
        LinearLayout flags=new LinearLayout(h);flags.setGravity(Gravity.CENTER_VERTICAL);TextView typed=h.label("TYPED BY HAND",11,0xff765500,true);typed.setGravity(Gravity.CENTER);typed.setPadding(h.dp(12),h.dp(6),h.dp(12),h.dp(6));typed.setBackground(h.bg(0xfff5ebd0,24));flags.addView(typed);TextView required=h.label("EVIDENCE REQUIRED",11,0xffb3402a,true);required.setTag("payment_evidence_status");required.setGravity(Gravity.CENTER);required.setPadding(h.dp(12),h.dp(6),h.dp(12),h.dp(6));required.setBackground(h.bg(0xfffae4dd,24));LinearLayout.LayoutParams requiredLp=new LinearLayout.LayoutParams(-2,-2);requiredLp.leftMargin=h.dp(8);flags.addView(required,requiredLp);h.paymentEvidenceStatus=required;form.addView(flags);
        android.widget.FrameLayout dueCard=new android.widget.FrameLayout(h);android.graphics.drawable.GradientDrawable dueSurface=new android.graphics.drawable.GradientDrawable();dueSurface.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);dueSurface.setColor(0xfff6f1e7);dueSurface.setCornerRadius(h.dp(16));dueSurface.setStroke(h.dp(1),0xffe9e1cf);dueCard.setBackground(dueSurface);dueCard.setClipToOutline(true);dueCard.setPadding(h.dp(16),h.dp(14),h.dp(16),h.dp(14));dueCard.setMinimumHeight(h.dp(112));LinearLayout due=new LinearLayout(h);due.setOrientation(LinearLayout.VERTICAL);dueCard.addView(due,new android.widget.FrameLayout.LayoutParams(-1,-2));
        String payee=e.payeeName.isEmpty()?"Supplier":e.payeeName;due.addView(h.label("OUTSTANDING",12,FinanceHubState.MUTED,true));due.addView(h.label(FinanceDisplay.money(outstanding)+" FCFA · "+payee,17,FinanceHubState.INK,true));
        String reference=e.reference==null?"":e.reference.trim();String dateText=e.dueDate;try{dateText=h.displayDate(LocalDate.parse(e.dueDate));}catch(Exception ignored){}String details=(reference.isEmpty()?"":reference+" ")+categoryName+" · due "+dateText+(e.simulation?" · SIM, excluded from the books":"");due.addView(h.label(details,13,FinanceHubState.MUTED,false));LinearLayout.LayoutParams dueLp=new LinearLayout.LayoutParams(-1,-2);dueLp.topMargin=h.dp(10);dueLp.bottomMargin=h.dp(10);form.addView(dueCard,dueLp);
        EditText amount=h.input(form,"Amount paid — FCFA",FinanceDisplay.money(outstanding),true);h.formatManualAmount(amount);
        TextView guide=h.label("Prefilled with the outstanding as a guide — type the actual. Part-payment is allowed; overpayment is blocked.",13,FinanceHubState.GREEN,true);form.addView(guide);
        Spinner method=new Spinner(h);h.styleManualAccountPicker(method,Arrays.asList("Bank transfer","Mobile money","Cash"));h.field(form,"Method",method);
        EditText ref=h.input(form,"Reference","",false);
        LinearLayout dateAccount=new LinearLayout(h);dateAccount.setOrientation(LinearLayout.HORIZONTAL);LinearLayout leftDate=new LinearLayout(h);leftDate.setOrientation(LinearLayout.VERTICAL);LinearLayout rightAccount=new LinearLayout(h);rightAccount.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams half=new LinearLayout.LayoutParams(0,-2,1);half.rightMargin=h.dp(8);dateAccount.addView(leftDate,half);dateAccount.addView(rightAccount,new LinearLayout.LayoutParams(0,-2,1));TextView date=h.dateField(leftDate,"Value date");
        List<String> accountLabels=new ArrayList<>(),accountCodes=new ArrayList<>();for(AccountEntity a:accounts)if(a.active&&(a.code.startsWith("521")||"571".equals(a.code))){accountCodes.add(a.code);accountLabels.add(("571".equals(a.code)?"Cash":"Bank")+" — "+a.code+(a.label.isEmpty()?"":" · "+a.label));}
        if(accountCodes.isEmpty()){accountCodes.add("521");accountLabels.add("Bank — 521");accountCodes.add("571");accountLabels.add("Cash — 571");}
        Spinner paidFrom=new Spinner(h);h.styleManualAccountPicker(paidFrom,accountLabels);h.field(rightAccount,"Paid from",paidFrom);form.addView(dateAccount);
        h.evidenceField(form,"Evidence");if(h.evidencePicker!=null&&h.evidencePicker.getParent() instanceof android.view.ViewGroup){android.view.View tag=((android.view.ViewGroup)h.evidencePicker.getParent()).findViewWithTag("attachment_optional");if(tag instanceof TextView){tag.setTag("attachment_required");((TextView)tag).setText("REQUIRED");((TextView)tag).setTextColor(0xffb3402a);}}
        android.widget.FrameLayout postingCard=new android.widget.FrameLayout(h);android.graphics.drawable.GradientDrawable postingSurface=new android.graphics.drawable.GradientDrawable();postingSurface.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);postingSurface.setColor(0xfff6f1e7);postingSurface.setCornerRadius(h.dp(16));postingSurface.setStroke(h.dp(1),0xffe9e1cf);postingCard.setBackground(postingSurface);postingCard.setClipToOutline(true);postingCard.setPadding(h.dp(16),h.dp(14),h.dp(16),h.dp(14));postingCard.setMinimumHeight(h.dp(96));LinearLayout posting=new LinearLayout(h);posting.setOrientation(LinearLayout.VERTICAL);postingCard.addView(posting,new android.widget.FrameLayout.LayoutParams(-1,-2));
        posting.addView(h.label("On save this posts Dr 401 Fournisseurs / Cr 521 Banques or 571 Caisse, balanced, and updates the expense balance. Cash payments need a voucher number — there is no petty cash until the NDC is operating.",13,FinanceHubState.INK,true));LinearLayout.LayoutParams postingLp=new LinearLayout.LayoutParams(-1,-2);postingLp.topMargin=h.dp(16);form.addView(postingCard,postingLp);
        h.showForm("Record payment",form,"Record payment",()->{
            long value=h.parseAmount(amount.getText().toString());if(value<=0||value>outstanding){Toast.makeText(h,"Payment cannot exceed the outstanding "+FinanceDisplay.money(outstanding)+" FCFA.",Toast.LENGTH_LONG).show();return false;}
            if(ref.getText().toString().trim().isEmpty()){Toast.makeText(h,"Enter the bank reference, transaction ID or cash voucher number.",Toast.LENGTH_LONG).show();return false;}
            if(h.pendingEvidence==null){Toast.makeText(h,"Attach bank advice, mobile-money confirmation or a signed voucher before recording payment.",Toast.LENGTH_LONG).show();return false;}
            String[] methods={"BANK","MOBILE_MONEY","CASH"};String m=methods[method.getSelectedItemPosition()];String accountCode=accountCodes.get(Math.max(0,Math.min(paidFrom.getSelectedItemPosition(),accountCodes.size()-1)));if("CASH".equals(m)&&!"571".equals(accountCode)){Toast.makeText(h,"Choose Cash — 571 as the payment account.",Toast.LENGTH_LONG).show();return false;}if(!"CASH".equals(m)&&"571".equals(accountCode)){Toast.makeText(h,"Choose a Bank — 521… account for this method.",Toast.LENGTH_LONG).show();return false;}
            ExpensePaymentEntity p=new ExpensePaymentEntity();p.id=UUID.randomUUID().toString();p.farmId=h.farm;p.expenseId=e.id;p.expenseRecorderUid=e.recorderUid;p.supplierId=e.supplierId;p.payeeName=e.payeeName;p.amount=value;p.method=m;p.reference=ref.getText().toString().trim();p.valueDate=String.valueOf(date.getTag());p.recordedByUid=new SessionManager(h).getUserUid();p.recordedByCapacity=h.capacity;p.accountCode=accountCode;p.createdAt=System.currentTimeMillis();p.updatedAt=p.createdAt;p.simulation=e.simulation;com.google.gson.JsonArray refs=new com.google.gson.JsonArray();com.google.gson.JsonObject attachment=new com.google.gson.JsonObject();attachment.addProperty("localPath",h.pendingEvidence.getAbsolutePath());attachment.addProperty("name",h.pendingEvidenceName);attachment.addProperty("path","farms/"+h.farm+"/documents/finance/payments/"+p.id+"/"+h.pendingEvidence.getName());refs.add(attachment);p.attachmentRefsJson=refs.toString();
            new Thread(()->{
                AppDatabase db=AppDatabase.getInstance(h);db.expensePaymentDao().save(p);
                AccountingCore.Entry entry=new AccountingCore.Entry();entry.journal="CASH".equals(m)?"CAI":"BAN";entry.date=LocalDate.parse(p.valueDate).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();entry.sourceId="EXPENSE_PAYMENT:"+p.id;entry.sourceKind="EXPENSE_PAYMENT";entry.simulation=p.simulation;entry.narration="Payment · "+e.payeeName+" · "+p.reference;
                entry.lines.add(line("401","We owe suppliers","Fournisseurs · "+e.payeeName,value,0,e));entry.lines.add(line(p.accountCode,"Bank / cash","Payment account",0,value,e));new AccountingCore(h,h.farm).postAutomatic(entry);p.journalEntryId=entry.id;db.expensePaymentDao().save(p);db.syncDao().insert(new SyncEntity("expense_payment",p.id,String.valueOf(h.farm),SyncEntity.SyncAction.CREATE));SyncManager.getInstance(h).triggerAutoSync();h.runOnUiThread(()->{Toast.makeText(h,"Payment saved on this device — not yet synced.",Toast.LENGTH_LONG).show();ExpensesScreen.refresh(h);});
            }).start();return true;
        },false);
    }
    private static JsonObject line(String code,String name,String label,long debit,long credit,ExpenseRecordEntity e){JsonObject o=new JsonObject();o.addProperty("code",code);o.addProperty("name",name);o.addProperty("label",label);o.addProperty("debit",debit);o.addProperty("credit",credit);o.addProperty("subledgerRef",e.supplierId.isEmpty()?e.payeeName:e.supplierId);return o;}
}
