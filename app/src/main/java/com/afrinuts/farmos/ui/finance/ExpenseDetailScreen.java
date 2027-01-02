package com.afrinuts.farmos.ui.finance;

import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.utils.FinanceDisplay;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Screen 3: expense detail with role and state limited actions. */
public final class ExpenseDetailScreen {
    private ExpenseDetailScreen() {}

    public static void show(FinanceHubActivity h, ExpenseRecordEntity expense, ExpenseCategoryEntity category) {
        new Thread(() -> {
            AppDatabase db=AppDatabase.getInstance(h);
            ExpenseCategoryEntity detailCategory=category==null?db.expenseCategoryDao().get(h.farm,expense.categoryKey):category;
            boolean own = new SessionManager(h).getUserUid().equals(expense.recorderUid);
            if (!h.chief() && !own) { android.util.Log.w("ExpenseDetail", "Blocked scoped detail for another recorder's expense " + expense.id); return; }
            List<ExpensePaymentEntity> payments=db.expensePaymentDao().forExpense(h.farm, expense.id);
            Map<String,Boolean> paymentQueueOpen=new HashMap<>();for(ExpensePaymentEntity payment:payments){boolean open=false;for(com.afrinuts.farmos.data.local.entity.SyncEntity queued:db.syncDao().getByStringEntity("expense_payment",payment.id))if(queued.getStatus()!=com.afrinuts.farmos.data.local.entity.SyncEntity.SyncStatus.COMPLETED){open=true;break;}paymentQueueOpen.put(payment.id,open);}
            long paid=0; for(ExpensePaymentEntity payment:payments) if(!payment.simulation) paid+=payment.amount;
            Map<String,String> names=new HashMap<>();
            Map<String,String> linkedExpenses=new HashMap<>(),paymentJournalNumbers=new HashMap<>();
            for(String relatedId:new String[]{expense.correctionOfId,expense.reversalOfId,expense.reversedById})if(relatedId!=null&&!relatedId.isEmpty()){ExpenseRecordEntity linked=db.expenseRecordDao().get(h.farm,relatedId);if(linked!=null){ExpenseCategoryEntity linkedCategory=db.expenseCategoryDao().get(h.farm,linked.categoryKey);linkedExpenses.put(relatedId,ExpensePolicy.label(linked.categoryKey,linkedCategory)+" · "+empty(linked.payeeName,"Payee not recorded")+" · "+FinanceDisplay.money(linked.amountTtc)+" FCFA · "+empty(linked.incurredDate,"date not recorded"));}}
            addUserName(db,names,expense.recorderUid);
            for(ExpensePaymentEntity payment:payments){addUserName(db,names,payment.recordedByUid);if(!payment.journalEntryId.isEmpty()){com.afrinuts.farmos.data.local.entity.JournalEntryEntity linkedJournal=db.accountingDao().entry(h.farm,payment.journalEntryId);if(linkedJournal!=null&&!linkedJournal.number.isEmpty())paymentJournalNumbers.put(payment.journalEntryId,linkedJournal.number);}}
            JsonArray approvals=parseArray(expense.approvalsJson);
            for(JsonElement item:approvals)if(item.isJsonObject())addUserName(db,names,str(item.getAsJsonObject(),"uid"));
            for(JsonElement item:ExpenseHistory.parse(expense.historyJson))if(item.isJsonObject())addUserName(db,names,str(item.getAsJsonObject(),"uid"));
            List<com.afrinuts.farmos.data.local.entity.JournalEntryEntity> reversalEntries=new ArrayList<>();com.afrinuts.farmos.data.local.entity.JournalEntryEntity reversal=db.accountingDao().bySource(h.farm,"EXPENSE_REVERSAL:"+expense.id);if(reversal!=null)reversalEntries.add(reversal);for(ExpensePaymentEntity payment:payments){com.afrinuts.farmos.data.local.entity.JournalEntryEntity paymentReversal=db.accountingDao().bySource(h.farm,"EXPENSE_PAYMENT_REVERSAL:"+payment.id);if(paymentReversal!=null)reversalEntries.add(paymentReversal);}
            boolean hasRefs=!parseArray(expense.attachmentRefsJson).isEmpty();
            boolean uploaded=hasRefs&&com.afrinuts.farmos.data.sync.ExpenseAttachmentVerifier.allUploaded(h,h.farm,expense);
            long paidAmount=paid;
            h.runOnUiThread(() -> bind(h, expense, detailCategory, payments, paidAmount, uploaded, names,reversalEntries,linkedExpenses,paymentJournalNumbers,paymentQueueOpen));
        }, "finance-expense-detail").start();
    }

    private static void addUserName(AppDatabase db,Map<String,String> names,String uid){
        if(uid==null||uid.isEmpty()||names.containsKey(uid))return;
        try{UserEntity user=db.userDao().getUserByUid(uid);if(user!=null&&user.getName()!=null&&!user.getName().trim().isEmpty())names.put(uid,user.getName().trim());}catch(Exception ignored){}
    }

    private static void bind(FinanceHubActivity h, ExpenseRecordEntity e, ExpenseCategoryEntity category,
                             List<ExpensePaymentEntity> payments,long paid,boolean receiptUploaded,Map<String,String> names,List<com.afrinuts.farmos.data.local.entity.JournalEntryEntity> reversalEntries,Map<String,String> linkedExpenses,Map<String,String> paymentJournalNumbers,Map<String,Boolean> paymentQueueOpen) {
        if (h.isFinishing()) return;
        String name=ExpensePolicy.label(e.categoryKey,category);
        boolean own=new SessionManager(h).getUserUid().equals(e.recorderUid), chief=h.chief();
        long outstanding=java.util.Arrays.asList("REVERSED","REJECTED","DISCARDED").contains(e.state)?0:Math.max(0,e.amountTtc-paid);
        LinearLayout form=new LinearLayout(h);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(h.dp(2),0,h.dp(2),h.dp(18));

        LinearLayout hero=detailCard(h,Color.WHITE);hero.setPadding(h.dp(20),h.dp(18),h.dp(20),h.dp(18));
        LinearLayout line=new LinearLayout(h);line.setGravity(Gravity.CENTER_VERTICAL);hero.addView(line);
        ImageView icon=new ImageView(h);icon.setImageResource(ExpensesScreen.expenseIcon(e.categoryKey));ExpensesScreen.styleExpenseIcon(h,icon,e.categoryKey,99);icon.setPadding(h.dp(12),h.dp(12),h.dp(12),h.dp(12));line.addView(icon,new LinearLayout.LayoutParams(h.dp(54),h.dp(54)));
        LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams copyLp=new LinearLayout.LayoutParams(0,-2,1);copyLp.leftMargin=h.dp(14);line.addView(copy,copyLp);
        copy.addView(h.label(name,21,FinanceHubState.INK,true));
        String subtitle=(e.reference==null||e.reference.trim().isEmpty()?"No reference yet — assigned on approval":e.reference)+" · "+empty(e.payeeName,"Payee not recorded");
        TextView sub=h.label(subtitle,14,FinanceHubState.MUTED,false);copy.addView(sub);
        LinearLayout pills=new LinearLayout(h);pills.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams pillsLp=new LinearLayout.LayoutParams(-1,-2);pillsLp.topMargin=h.dp(15);hero.addView(pills,pillsLp);
        TextView statePill=h.label("",11,FinanceHubState.GREEN,true);statePill.setPadding(h.dp(10),h.dp(5),h.dp(10),h.dp(5));ExpenseStatePill.apply(statePill,ExpenseStatePill.forRecord(e,paid),24);pills.addView(statePill);
        if(e.simulation){TextView sim=detailPill(h,"SIM · excluded from totals",true);LinearLayout.LayoutParams simLp=new LinearLayout.LayoutParams(-2,-2);simLp.leftMargin=h.dp(8);pills.addView(sim,simLp);}
        boolean hasRefs=!parseArray(e.attachmentRefsJson).isEmpty();
        if(hasRefs||e.noReceiptDeclared){TextView receiptPill=detailPill(h,hasRefs?(receiptUploaded?"Receipt attached":"Receipt upload pending"):"No receipt declared",false);receiptPill.setBackground(h.bg(Color.WHITE,24));android.graphics.drawable.GradientDrawable receiptBg=h.bg(Color.WHITE,24);receiptBg.setStroke(h.dp(1),0xffe9e1cf);receiptPill.setBackground(receiptBg);LinearLayout.LayoutParams receiptLp=new LinearLayout.LayoutParams(-2,-2);receiptLp.topMargin=h.dp(8);hero.addView(receiptPill,receiptLp);if(receiptUploaded)receiptPill.setOnClickListener(v->openReceipt(h,e));}
        form.addView(hero);
        if("APPROVED".equals(e.state)&&outstanding>0){LinearLayout liability=detailCard(h,0xfffbf8f1);liability.addView(h.label("Approved · unpaid — AfriNuts owes "+empty(e.payeeName,"the supplier")+" "+FinanceDisplay.money(outstanding)+" FCFA, due "+empty(e.dueDate,"date not recorded"),14,FinanceHubState.INK,true));form.addView(spaced(h,liability));}

        LinearLayout totals=new LinearLayout(h);totals.setOrientation(LinearLayout.HORIZONTAL);
        addStat(h,totals,"Amount",e.amountTtc);addStat(h,totals,"Paid",paid);addStat(h,totals,"Outstanding",outstanding);
        form.addView(spaced(h,totals));
        boolean paymentNotSynced=false,evidenceNotUploaded=false,openPaymentQueue=false;for(ExpensePaymentEntity payment:payments)if(!payment.simulation){paymentNotSynced|=!payment.synced;evidenceNotUploaded|=paymentEvidencePending(payment);openPaymentQueue|=Boolean.TRUE.equals(paymentQueueOpen.get(payment.id));}
        if(paymentNotSynced||evidenceNotUploaded){LinearLayout syncNote=detailCard(h,0xfff6f1e7);String note=paymentNotSynced?"Saved on this device — not yet synced":"Payment recorded · evidence not yet uploaded";addDetailRow(h,syncNote,"Payment sync",note);if(chief&&openPaymentQueue){TextView retry=h.label("Retry sync",14,FinanceHubState.GREEN,true);retry.setGravity(Gravity.CENTER);retry.setMinHeight(h.dp(48));retry.setPadding(h.dp(14),h.dp(4),h.dp(14),h.dp(4));retry.setBackground(h.bg(Color.WHITE,24));retry.setOnClickListener(v->{com.afrinuts.farmos.data.sync.SyncManager.getInstance(h).retryExpensePayment(firstOpenPaymentId(payments,paymentQueueOpen));Toast.makeText(h,"Payment sync retried.",Toast.LENGTH_SHORT).show();});syncNote.addView(retry);}form.addView(spaced(h,syncNote));}

        JsonArray approvals=parseArray(e.approvalsJson);
        LinearLayout timeline=detailCard(h,Color.WHITE);timeline.addView(section(h,"State"));
        boolean approved="APPROVED".equals(e.state)||"PAID".equals(e.state);
        addTimelineStep(h,timeline,1,"Recorded",actorName(names,e.recorderUid,e.recorderCapacity)+" · "+dateTime(e.createdAt),true,false,false);
        String route=approvalRoute(e,approvals,names,receiptUploaded);
        if("RETURNED".equals(e.state))addTimelineStep(h,timeline,2,"Returned",actorFromLast(approvals,names,"RETURNED")+" · "+empty(e.returnNote,"No note recorded"),false,true,true);
        else if("REJECTED".equals(e.state))addTimelineStep(h,timeline,2,"Rejected",actorFromLast(approvals,names,"REJECTED")+" · "+empty(e.rejectionReason,"No reason recorded"),false,true,true);
        else if("DISCARDED".equals(e.state))addTimelineStep(h,timeline,2,"Discarded","This draft was never submitted. Nothing was posted.",false,true,true);
        else {
            addTimelineStep(h,timeline,2,"Approved",approved?approvalSummary(e,approvals,names):route,approved,"SUBMITTED".equals(e.state),false);
            if(approved){String paymentPending=outstanding>0?"Due "+empty(e.dueDate,"date not recorded")+" · outstanding "+FinanceDisplay.money(outstanding)+" FCFA":"Payment complete · nothing remains outstanding.";addTimelineStep(h,timeline,3,"Payment",paid>0?paymentsSummary(payments,names):"Payment pending — a chief records payment after approval.",paid>0,outstanding>0,false);if(paid>0)addTimelineStep(h,timeline,4,"Paid",FinanceDisplay.money(paid)+" FCFA paid · "+FinanceDisplay.money(outstanding)+" FCFA outstanding · "+paymentsSummary(payments,names),"PAID".equals(e.state)||outstanding==0,false,true);}
            else addTimelineStep(h,timeline,3,"Payment pending","A chief records payment after approval.",false,false,true);
        }
        form.addView(spaced(h,timeline));

        LinearLayout details=detailCard(h,Color.WHITE);details.addView(section(h,"Details"));
        addDetailRow(h,details,"Category",name+(chief&&!e.accountCode.isEmpty()?" · "+e.accountCode:""));
        addDetailRow(h,details,"Supplier / payee",empty(e.payeeName,"Not recorded"));
        addDetailRow(h,details,"Incurred (work done) / payment due",empty(e.incurredDate,"Not recorded")+" / "+empty(e.dueDate,"Not recorded"));
        addDetailRow(h,details,"Allocation",allocation(e));
        if(!e.correctionOfId.isEmpty())addDetailRow(h,details,"Corrects rejected expense",linkedExpenseLabel(e.correctionOfId,linkedExpenses));
        if(!e.reversalOfId.isEmpty())addDetailRow(h,details,"Replaces reversed expense",linkedExpenseLabel(e.reversalOfId,linkedExpenses));
        if(!e.reversedById.isEmpty())addDetailRow(h,details,"Corrected by",linkedExpenseLabel(e.reversedById,linkedExpenses));
        if("REVERSED".equals(e.state))addDetailRow(h,details,"Reversal reason",e.reversalReason);
        String receiptText=receiptText(e,own,receiptUploaded);
        TextView receipt=addDetailRow(h,details,"Receipt",receiptText);
        if(receiptUploaded){receipt.setTextColor(FinanceHubState.GREEN);receipt.setOnClickListener(v->openReceipt(h,e));receipt.setContentDescription("Open attached receipt");}
        else if(own&&receiptMayBeRetried(e.state)&&!parseArray(e.attachmentRefsJson).isEmpty()){receipt.setTextColor(FinanceHubState.GREEN);receipt.setOnClickListener(v->retryReceipt(h,e,name,category));receipt.setContentDescription("Retry receipt upload");}
        if(!e.description.isEmpty())addDetailRow(h,details,"Description",e.description);
        form.addView(spaced(h,details));

        if(chief){LinearLayout journal=detailCard(h,Color.WHITE);LinearLayout journalHeader=new LinearLayout(h);journalHeader.setGravity(Gravity.CENTER_VERTICAL);journalHeader.addView(section(h,"Journal"),new LinearLayout.LayoutParams(0,-2,1));
        boolean posted=!empty(e.journalEntryId,"").isEmpty();if(chief&&posted){TextView open=h.label("Open entry",14,FinanceHubState.GREEN,true);journalHeader.addView(open);open.setOnClickListener(v->openJournal(h,e.id,e.journalEntryId));}
        journal.addView(journalHeader);
        String account=empty(e.accountCode,"category account");
        addJournalRow(h,journal,posted?"ACH · posted":"On approval — not posted yet","Dr "+account+" / Cr 401 Fournisseurs",FinanceDisplay.money(e.amountTtc),posted);
        long paymentJournalAmount=paid;
        addJournalRow(h,journal,"On payment","Dr 401 Fournisseurs / Cr 521 Banques",paymentJournalAmount>0?FinanceDisplay.money(paymentJournalAmount):"not yet",paymentJournalAmount>0&&payments.stream().anyMatch(p->!p.simulation&&!p.journalEntryId.isEmpty()));
        for(ExpensePaymentEntity payment:payments)if(chief&&!payment.simulation&&!payment.journalEntryId.isEmpty())addLinkedRow(h,journal,"Payment entry · "+empty(paymentJournalNumbers.get(payment.journalEntryId),"Payment entry"),payment.journalEntryId,()->openJournal(h,e.id,payment.journalEntryId));
        for(com.afrinuts.farmos.data.local.entity.JournalEntryEntity reversal:reversalEntries)if(chief)addLinkedRow(h,journal,"Mirror entry · "+reversal.number,reversal.id,()->openJournal(h,e.id,reversal.id));
        form.addView(spaced(h,journal));}

        if(e.simulation){LinearLayout simNote=detailCard(h,FinanceHubState.AMBER);addDetailRow(h,simNote,"SIM expense",chief?"Its journal is SIM-tagged and excluded from the books, lot margin and every total.":"SIM expense — excluded from the books, lot margin and every total.");form.addView(spaced(h,simNote));}

        LinearLayout history=detailCard(h,Color.WHITE);history.addView(section(h,"History"));addHistory(h,history,e,names);form.addView(spaced(h,history));

        TextView actionHeading=section(h,"Available actions");LinearLayout actions=detailCard(h,Color.WHITE);actions.addView(actionHeading);LinearLayout actionButtons=new LinearLayout(h);actionButtons.setOrientation(LinearLayout.VERTICAL);
        if(("DRAFT".equals(e.state)||"RETURNED".equals(e.state))&&own){
            actionPair(h,actionButtons,"Edit expense",FinanceHubState.BUTTON_SAND,FinanceHubState.INK,()->RecordExpenseDialog.show(h,e),"Submit expense",FinanceHubState.GREEN,Color.WHITE,()->ExpenseLifecycle.submit(h,h.farm,e,false,message->h.runOnUiThread(()->actionResult(h,message))));
            receiptAction(h,e,actionButtons,receiptUploaded,name,category);
            if("DRAFT".equals(e.state)){if(e.synced&&canDiscardLocally(e))action(h,actionButtons,"Discard draft",0xfff7e2dc,0xff9b3b2b,()->discardDialog(h,e,category,name));else if(!e.synced)action(h,actionButtons,"Delete draft",FinanceHubState.BUTTON_SAND,FinanceHubState.INK,()->confirmDeleteDraft(h,e));}
        }else if("DRAFT".equals(e.state)&&e.synced&&chief&&canDiscardLocally(e)){
            action(h,actionButtons,"Discard draft",0xfff7e2dc,0xff9b3b2b,()->discardDialog(h,e,category,name));
        }else if("DISCARDED".equals(e.state)&&(own||chief)){
            addDetailRow(h,actions,"Available actions","Discarded — this draft was never submitted. Nothing was posted.");
        }else if("SUBMITTED".equals(e.state)&&chief&&!own){
            if(e.amountTtc>25000&&!receiptUploaded)addDetailRow(h,actions,"Approval","Receipt not yet uploaded — "+actorName(names,e.recorderUid,e.recorderCapacity)+" must retry or re-attach it from their expense detail. Approval unlocks when it arrives.");
            else action(h,actionButtons,"Approve expense",FinanceHubState.GREEN,Color.WHITE,()->ExpenseLifecycle.approve(h,h.farm,e,message->h.runOnUiThread(()->actionResult(h,message))));
            actionPair(h,actionButtons,"Return with a note",FinanceHubState.BUTTON_SAND,FinanceHubState.INK,()->reasonDialog(h,e,false),"Reject with a reason",0xfff7e2dc,0xff9b3b2b,()->reasonDialog(h,e,true));
        }else if("SUBMITTED".equals(e.state)&&own){addDetailRow(h,actions,"Approval","Waiting for a chief. You cannot approve your own expense.");receiptAction(h,e,actionButtons,receiptUploaded,name,category);if(!e.autoApproved&&approvals.isEmpty()&&empty(e.journalEntryId,"").isEmpty())action(h,actionButtons,"Withdraw to draft",FinanceHubState.BUTTON_SAND,FinanceHubState.INK,()->withdrawDialog(h,e,category));}
        else if(("APPROVED".equals(e.state)||"PAID".equals(e.state))&&own){addDetailRow(h,actions,"Next step","Follow this expense to Paid · "+FinanceDisplay.money(paid)+" FCFA paid · "+FinanceDisplay.money(outstanding)+" FCFA outstanding.");}
        else if("APPROVED".equals(e.state)&&chief){if(outstanding>0)action(h,actionButtons,"Record payment",FinanceHubState.GREEN,Color.WHITE,()->RecordPaymentDialog.show(h,e));else addDetailRow(h,actions,"Payment","This expense is fully paid.");action(h,actionButtons,"Reverse expense",FinanceHubState.BUTTON_SAND,FinanceHubState.INK,()->reverseDialog(h,e));}
        else if("PAID".equals(e.state)&&chief)action(h,actionButtons,"Reverse expense",FinanceHubState.BUTTON_SAND,FinanceHubState.INK,()->reverseDialog(h,e));
        else if("REJECTED".equals(e.state)&&own)action(h,actionButtons,"Record corrected copy",FinanceHubState.BUTTON_SAND,FinanceHubState.INK,()->RecordExpenseDialog.showCorrection(h,e));
        else if("REVERSED".equals(e.state)&&(own||chief))action(h,actionButtons,"Record corrected expense",FinanceHubState.BUTTON_SAND,FinanceHubState.INK,()->RecordExpenseDialog.showCorrection(h,e));
        else addDetailRow(h,actions,"Next step","No action is available for this role or expense state.");
        form.addView(spaced(h,actions));
        if(actionButtons.getChildCount()>0)form.addView(spaced(h,actionButtons));
        LinearLayout root=new LinearLayout(h);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(h.dp(18),h.dp(8),h.dp(18),0);root.setBackgroundColor(0xfff7f3eb);
        LinearLayout header=new LinearLayout(h);header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back=h.circleIcon(R.drawable.ic_finance_back_chevron,"Back to expenses");back.setOnClickListener(v->h.closeDetail());header.addView(back,new LinearLayout.LayoutParams(h.dp(44),h.dp(44)));
        TextView pageTitle=h.label("Expense",20,FinanceHubState.INK,true);pageTitle.setGravity(Gravity.CENTER);header.addView(pageTitle,new LinearLayout.LayoutParams(0,-2,1));
        ImageView more=h.circleIcon(R.drawable.ic_more_horiz,"Expense actions");more.setOnClickListener(v->expenseMenu(h,more,e,own,receiptUploaded));header.addView(more,new LinearLayout.LayoutParams(h.dp(44),h.dp(44)));
        header.setPadding(0,0,0,h.dp(8));root.addView(header);
        android.widget.ScrollView scroll=new android.widget.ScrollView(h);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.addView(form);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        h.beginDetail("expense");h.presentDetail(root);
    }

    private static void reasonDialog(FinanceHubActivity h,ExpenseRecordEntity e,boolean reject){
        LinearLayout form=new LinearLayout(h);form.setOrientation(LinearLayout.VERTICAL);TextView hint=h.label(reject?"The recorder will see this reason on the returned expense record.":"The recorder will see this note and can edit and submit it again.",13,FinanceHubState.MUTED,false);form.addView(hint);
        android.widget.EditText reason=h.input(form,reject?"Reason for rejection":"What needs to change?","",false);reason.setMinLines(3);reason.setGravity(Gravity.TOP|Gravity.START);
        h.showForm(reject?"Reject expense":"Return expense",form,reject?"Reject expense":"Return expense",()->{String text=reason.getText().toString().trim();if(text.isEmpty()){Toast.makeText(h,reject?"Enter a reason before rejecting.":"Enter a note before returning.",Toast.LENGTH_LONG).show();return false;}ExpenseLifecycle.returnOrReject(h,h.farm,e,text,reject,message->h.runOnUiThread(()->actionResult(h,message)));return true;});
    }

    private static void reverseDialog(FinanceHubActivity h,ExpenseRecordEntity e){
        LinearLayout form=new LinearLayout(h);form.setOrientation(LinearLayout.VERTICAL);
        form.addView(h.label("This posts mirror journal entries and keeps the original expense visible as Reversed. Recorded payments are reversed in full first. Record the corrected expense separately and send it through approval again.",14,FinanceHubState.MUTED,false));
        android.widget.EditText reason=h.input(form,"Reason for reversal","",false);reason.setMinLines(3);reason.setGravity(Gravity.TOP|Gravity.START);
        h.showForm("Reverse expense",form,"Reverse expense",()->{String why=reason.getText().toString().trim();if(why.isEmpty()){Toast.makeText(h,"Enter a reason before reversing this expense.",Toast.LENGTH_LONG).show();return false;}ExpenseLifecycle.reverse(h,h.farm,e,why,message->h.runOnUiThread(()->actionResult(h,message)));return true;});
    }

    private static void discardDialog(FinanceHubActivity h,ExpenseRecordEntity e,ExpenseCategoryEntity category,String categoryName){
        LinearLayout form=new LinearLayout(h);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(h.dp(2),0,h.dp(2),0);
        String record=categoryName+" · "+empty(e.payeeName,"Payee not recorded")+" · "+FinanceDisplay.money(e.amountTtc)+" FCFA · "+empty(e.incurredDate,"date not recorded");
        form.addView(h.label(record,15,FinanceHubState.INK,true));
        TextView warning=h.label("This draft was never submitted and nothing is posted. Discarding removes it from Drafts and Needs attention. The record and your reason stay in History for audit. This cannot be undone.",14,FinanceHubState.MUTED,false);
        LinearLayout.LayoutParams warningLp=new LinearLayout.LayoutParams(-1,-2);warningLp.topMargin=h.dp(10);form.addView(warning,warningLp);
        android.widget.EditText reason=h.input(form,"Reason for discarding","",false);reason.setMinLines(3);reason.setGravity(Gravity.TOP|Gravity.START);
        h.showForm("Discard draft?",form,"Discard draft",()->{
            String text=reason.getText().toString().trim();if(text.isEmpty()){reason.setError("Enter a reason before discarding this draft.");return false;}
            ExpenseLifecycle.discard(h,h.farm,e,text,message->h.runOnUiThread(()->{
                Toast.makeText(h,message,Toast.LENGTH_LONG).show();
                if(message.startsWith("Draft discarded")||message.startsWith("Draft discard queued")){ExpensesScreen.refresh(h);ExpenseDetailScreen.show(h,e,category);}
            }));return true;
        });
    }

    private static void withdrawDialog(FinanceHubActivity h,ExpenseRecordEntity e,ExpenseCategoryEntity category){
        LinearLayout form=new LinearLayout(h);form.setOrientation(LinearLayout.VERTICAL);
        LinearLayout note=new LinearLayout(h);note.setOrientation(LinearLayout.VERTICAL);note.setPadding(h.dp(16),h.dp(14),h.dp(16),h.dp(14));android.graphics.drawable.GradientDrawable surface=h.bg(0xfff7f1e5,20);surface.setStroke(h.dp(1),0xffe8dcc6);note.setBackground(surface);
        note.addView(h.label("It returns to Drafts, leaves the approvals queue, and nothing is posted. You can edit and submit it again.",15,FinanceHubState.MUTED,false));
        form.addView(note,new LinearLayout.LayoutParams(-1,-2));
        h.showForm("Withdraw this expense?",form,"Withdraw to draft",()->{ExpenseLifecycle.withdraw(h,h.farm,e,message->h.runOnUiThread(()->{Toast.makeText(h,message,Toast.LENGTH_LONG).show();if(message.startsWith("Expense withdrawn")){ExpensesScreen.refresh(h);show(h,e,category);}}));return true;});
    }

    private static void retryReceipt(FinanceHubActivity h,ExpenseRecordEntity e,String name,ExpenseCategoryEntity category){
        JsonArray refs=parseArray(e.attachmentRefsJson);String local=refs.isEmpty()?"":str(refs.get(refs.size()-1).getAsJsonObject(),"localPath");
        if(!local.isEmpty()&&new File(local).exists()){
            Toast.makeText(h,"Retrying the receipt upload for "+name+".",Toast.LENGTH_SHORT).show();
            ExpenseLifecycle.retryReceipt(h,e,name,message->h.runOnUiThread(()->{if(message!=null&&!message.isEmpty())Toast.makeText(h,message,Toast.LENGTH_LONG).show();ExpensesScreen.refresh(h);if(!h.isFinishing())ExpenseDetailScreen.show(h,e,category);}));
        }else receiptAction(h,e,null,false,name,category);
    }

    private static void receiptAction(FinanceHubActivity h,ExpenseRecordEntity e,LinearLayout parent,boolean uploaded,String categoryName,ExpenseCategoryEntity category){
        if(!new SessionManager(h).getUserUid().equals(e.recorderUid)||!receiptMayBeRetried(e.state))return;
        JsonArray refs=parseArray(e.attachmentRefsJson);String local=refs.isEmpty()?"":str(refs.get(refs.size()-1).getAsJsonObject(),"localPath");boolean localExists=!local.isEmpty()&&new File(local).exists();
        String label=refs.isEmpty()||!localExists?"Attach receipt":uploaded?"Replace receipt":"Retry receipt upload";
        Runnable pick=()->h.pickExpenseReceipt(e,null);
        if("Retry receipt upload".equals(label))pick=()->retryReceipt(h,e,categoryName,category);
        if(parent!=null)action(h,parent,label,FinanceHubState.BUTTON_SAND,FinanceHubState.INK,pick);
        else Toast.makeText(h,"Choose the receipt file to attach.",Toast.LENGTH_SHORT).show();
    }

    private static boolean receiptMayBeRetried(String state){return "DRAFT".equals(state)||"SUBMITTED".equals(state)||"RETURNED".equals(state);}

    private static void addHistory(FinanceHubActivity h,LinearLayout card,ExpenseRecordEntity e,Map<String,String> names){
        JsonArray events=ExpenseHistory.parse(e.historyJson);
        if(events.size()==0){addDetailRow(h,card,"Recorded",actorName(names,e.recorderUid,e.recorderCapacity)+" · "+dateTime(e.createdAt));return;}
        for(JsonElement item:events){if(!item.isJsonObject())continue;JsonObject event=item.getAsJsonObject();String type=str(event,"type"),label=historyEventLabel(type);String text=actorName(names,str(event,"uid"),str(event,"capacity"))+" · "+dateTime(num(event,"at"));String description=stripHistoryLabel(str(event,"text"),label);if(historyTextIsHuman(description))text+=" · "+description;String reason=str(event,"reason");if(historyTextIsHuman(reason))text+=" · "+reason;JsonObject changes=event.has("changes")&&event.get("changes").isJsonObject()?event.getAsJsonObject("changes"):new JsonObject();for(Map.Entry<String,JsonElement> change:changes.entrySet()){String readable=historyChange(change.getKey(),change.getValue());if(!readable.isEmpty())text+=" · "+readable;}addDetailRow(h,card,label,text);}
    }

    private static String stripHistoryLabel(String description,String label){String clean=description==null?"":description.trim();if(clean.equalsIgnoreCase(label))return "";if(clean.length()>label.length()&&clean.regionMatches(true,0,label,0,label.length())&&Character.isWhitespace(clean.charAt(label.length())))return clean.substring(label.length()).replaceFirst("^[\\s·:—-]+","").trim();return clean;}

    private static boolean paymentEvidencePending(ExpensePaymentEntity payment){JsonArray refs=parseArray(payment.attachmentRefsJson);for(JsonElement item:refs)if(item.isJsonObject()){JsonObject ref=item.getAsJsonObject();if(ref.has("localPath")&&!ref.get("localPath").getAsString().isEmpty())return true;if(ref.has("uploadState")&&"pending".equalsIgnoreCase(ref.get("uploadState").getAsString()))return true;}return false;}
    private static String firstOpenPaymentId(List<ExpensePaymentEntity> payments,Map<String,Boolean> queue){for(ExpensePaymentEntity payment:payments)if(Boolean.TRUE.equals(queue.get(payment.id)))return payment.id;return "";}

    private static String historyEventLabel(String type){switch(type==null?"":type.toUpperCase(Locale.ROOT)){case "RECORDED":return "Recorded";case "SUBMITTED":return "Submitted";case "RESUBMITTED":return "Resubmitted";case "RECEIPT_ATTACHED":return "Receipt attached";case "RECEIPT_REPLACED":return "Receipt replaced";case "RECEIPT_UPLOADED":case "RECEIPT_VERIFIED":return "Receipt verified";case "AUTO_APPROVED":return "Auto-approved";case "APPROVED":case "APPROVAL_STEP":return "Approved";case "RETURNED":return "Returned";case "REJECTED":return "Rejected";case "WITHDRAWN":return "Withdrawn to draft";case "PAYMENT_RECORDED":return "Payment recorded";case "REVERSED":return "Reversed";case "DISCARDED":return "Discarded";case "CORRECTED":return "Corrected";default:return plainHistoryLabel(type);}}
    private static String plainHistoryLabel(String value){String clean=value==null?"":value.trim().replace('_',' ').replaceAll("\\s+"," ");if(clean.isEmpty()||!historyTextIsHuman(clean))return "Update";return clean.substring(0,1).toUpperCase(Locale.ROOT)+clean.substring(1).toLowerCase(Locale.ROOT);}
    private static boolean historyTextIsHuman(String value){if(value==null||value.trim().isEmpty())return false;String lower=value.toLowerCase(Locale.ROOT);return !lower.matches("(?s).*\\bfix\\s*#?\\d+.*")&&!lower.contains("backfill")&&!lower.contains("autoapprovalruleversion")&&!lower.contains("receiptverified")&&!lower.contains("route:")&&!lower.contains("farms/")&&!lower.contains("storageid")&&!lower.contains("localpath")&&!lower.matches("(?s).*\\bdr\\s+\\d{3}.*")&&!lower.matches("(?s).*\\bcr\\s+\\d{3}.*")&&!lower.matches("(?s).*\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b.*")&&!lower.matches("(?s).*\\bexp-\\d{4}-\\d+\\b.*");}
    private static String historyChange(String key,JsonElement value){if(value==null||value.isJsonNull())return "";String field=key==null?"":key.trim().toLowerCase(Locale.ROOT);String raw;try{raw=value.getAsString();}catch(Exception ignored){return "";}String[] pair=raw.split("\\s+→\\s+",2);String before=pair.length==2?pair[0]:"",after=pair.length==2?pair[1]:raw;switch(field){case "amount":before=historyAmount(before);after=historyAmount(after);return after.isEmpty()?"":before.isEmpty()?"Amount: "+after:"Amount: "+before+" → "+after;case "category":before=ExpensePolicy.label(before);after=ExpensePolicy.label(after);return after.isEmpty()?"":before.isEmpty()?"Category: "+after:"Category: "+before+" → "+after;case "payee":case "incurred date":case "due date":case "description":case "allocation":String title=field.equals("payee")?"Payee":field.equals("incurred date")?"Incurred date":field.equals("due date")?"Due date":field.equals("description")?"Description":"Allocation";if(field.equals("allocation")){before=historyAllocation(before);after=historyAllocation(after);}if(after.isEmpty()||!historyTextIsHuman(after)||!before.isEmpty()&&!historyTextIsHuman(before))return "";return before.isEmpty()?title+": "+after:title+": "+before+" → "+after;default:return "";}}
    private static String historyAmount(String value){try{return FinanceDisplay.money(Long.parseLong(value.trim()))+" FCFA";}catch(Exception ignored){return "";}}
    private static String historyAllocation(String value){String clean=value==null?"":value.trim();switch(clean.toUpperCase(Locale.ROOT)){case "NONE":return "None";case "LOT":return "Lot";case "FARM_WIDE":return "Farm-wide";case "BLOCK":return "One block";case "SPLIT":return "Split";default:return historyTextIsHuman(clean)?clean.replace('_',' '):"";}}

    private static void actionResult(FinanceHubActivity h,String message){Toast.makeText(h,message,Toast.LENGTH_LONG).show();if(message.startsWith("Submitted")||message.startsWith("Approved")||message.startsWith("Expense returned")||message.startsWith("Expense rejected")){h.closeDetail();ExpensesScreen.refresh(h);}}

    private static void expenseMenu(FinanceHubActivity h,View anchor,ExpenseRecordEntity e,boolean own,boolean receiptUploaded){
        List<String> labels=new ArrayList<>();List<Runnable> actions=new ArrayList<>();
        if(e.reference!=null&&!e.reference.trim().isEmpty()){
            labels.add("Copy expense number");actions.add(()->{android.content.ClipboardManager clipboard=(android.content.ClipboardManager)h.getSystemService(android.content.Context.CLIPBOARD_SERVICE);if(clipboard!=null)clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Expense number",e.reference));Toast.makeText(h,"Expense number copied.",Toast.LENGTH_SHORT).show();});
        }
        if(receiptUploaded){labels.add("Open receipt");actions.add(()->openReceipt(h,e));}
        if(own&&"SUBMITTED".equals(e.state)&&!e.autoApproved&&parseArray(e.approvalsJson).isEmpty()&&empty(e.journalEntryId,"").isEmpty()){labels.add("Withdraw to draft");actions.add(()->withdrawDialog(h,e,null));}
        if(labels.isEmpty()){labels.add("No additional actions");actions.add(()->{});}
        LinearLayout panel=new LinearLayout(h);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(h.dp(6),h.dp(6),h.dp(6),h.dp(6));
        android.graphics.drawable.GradientDrawable surface=h.bg(Color.WHITE,18);surface.setStroke(h.dp(1),0xffe4dac5);panel.setBackground(surface);
        android.widget.PopupWindow popup=new android.widget.PopupWindow(panel,h.dp(210),-2,true);popup.setBackgroundDrawable(surface);popup.setOutsideTouchable(true);popup.setElevation(h.dp(8));
        for(int i=0;i<labels.size();i++){final int index=i;TextView item=h.label(labels.get(i),14,FinanceHubState.INK,false);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(h.dp(14),0,h.dp(14),0);item.setOnClickListener(v->{popup.dismiss();actions.get(index).run();});panel.addView(item,new LinearLayout.LayoutParams(-1,h.dp(46)));}
        popup.showAsDropDown(anchor,anchor.getWidth()-h.dp(210),h.dp(4));
    }

    private static void confirmDeleteDraft(FinanceHubActivity h,ExpenseRecordEntity e){
        android.widget.EditText confirm=new android.widget.EditText(h);confirm.setSingleLine(true);confirm.setHint("Type DELETE to confirm");confirm.setTextSize(15);confirm.setBackground(h.inputSurface());confirm.setPadding(h.dp(12),h.dp(8),h.dp(12),h.dp(8));
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(h).setTitle("Delete draft?").setMessage("This removes only the local draft. A submitted or server-synced expense cannot be deleted.").setView(confirm).setNegativeButton("Cancel",null).setPositiveButton("Delete draft",(dialog,which)->{
            if(!"DELETE".equals(confirm.getText().toString().trim())){Toast.makeText(h,"Type DELETE to confirm.",Toast.LENGTH_LONG).show();return;}
            new Thread(()->{AppDatabase db=AppDatabase.getInstance(h);ExpenseRecordEntity current=db.expenseRecordDao().get(h.farm,e.id);if(current==null||current.synced||db.syncDao().getSyncItemByStringId("expense_record",e.id)!=null||!"DRAFT".equals(current.state)){h.runOnUiThread(()->Toast.makeText(h,"This draft is queued or already on the server. It was not deleted.",Toast.LENGTH_LONG).show());return;}db.expenseRecordDao().deleteById(h.farm,e.id);h.runOnUiThread(()->{Toast.makeText(h,"Draft deleted from this device.",Toast.LENGTH_SHORT).show();ExpensesScreen.refresh(h);});}).start();
        }).show();
    }

    private static String receiptText(ExpenseRecordEntity e,boolean own,boolean uploaded){
        if(parseArray(e.attachmentRefsJson).isEmpty())return e.noReceiptDeclared?"No receipt declared":"No attachment";
        return uploaded?"Receipt attached · tap to open":own?"Receipt upload pending — will retry":"Receipt not yet uploaded";
    }
    private static void addStat(FinanceHubActivity h,LinearLayout row,String title,long amount){
        LinearLayout card=detailCard(h,row.getChildCount()==0?FinanceHubState.GREEN:Color.WHITE);card.setPadding(h.dp(12),h.dp(12),h.dp(12),h.dp(12));
        int titleColor=row.getChildCount()==0?0xffdcece2:FinanceHubState.MUTED;int valueColor=row.getChildCount()==0?Color.WHITE:FinanceHubState.INK;
        card.addView(h.label(title,12,titleColor,true));TextView value=h.label(FinanceDisplay.money(amount),16,valueColor,true);LinearLayout.LayoutParams vp=new LinearLayout.LayoutParams(-1,-2);vp.topMargin=h.dp(5);card.addView(value,vp);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(row.getChildCount()>0)lp.leftMargin=h.dp(8);row.addView(card,lp);
    }
    private static void addTimelineStep(FinanceHubActivity h,LinearLayout card,int number,String title,String description,boolean complete,boolean current,boolean last){
        LinearLayout row=new LinearLayout(h);row.setGravity(Gravity.TOP);LinearLayout track=new LinearLayout(h);track.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);track.setOrientation(LinearLayout.VERTICAL);
        TextView marker=h.label(complete?"✓":Integer.toString(number),12,complete?Color.WHITE:current?0xff946a12:FinanceHubState.MUTED,true);marker.setGravity(Gravity.CENTER);marker.setBackground(h.bg(complete?FinanceHubState.GREEN:current?Color.WHITE:0xfff0ece2,40));
        if(current){android.graphics.drawable.GradientDrawable outline=h.bg(Color.WHITE,40);outline.setStroke(h.dp(2),0xff946a12);marker.setBackground(outline);marker.setTextColor(0xff946a12);}
        track.addView(marker,new LinearLayout.LayoutParams(h.dp(30),h.dp(30)));
        if(!last){View connector=new View(h);connector.setBackgroundColor(complete?FinanceHubState.GREEN:0xffe7decc);track.addView(connector,new LinearLayout.LayoutParams(h.dp(2),0,1f));}
        row.addView(track,new LinearLayout.LayoutParams(h.dp(38),-1));LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);copy.setPadding(0,h.dp(5),0,h.dp(12));TextView heading=h.label(title,15,current?FinanceHubState.INK:complete?FinanceHubState.INK:FinanceHubState.MUTED,true);copy.addView(heading);TextView body=h.label(description,13,FinanceHubState.MUTED,false);LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.topMargin=h.dp(3);copy.addView(body,bp);row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));card.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    private static String approvalRoute(ExpenseRecordEntity e,JsonArray approvals,Map<String,String> names,boolean receiptUploaded){
        if(e.autoApproved)return e.autoReviewReviewedAt>0?"Auto-approved · chief review completed by "+actorName(names,e.autoReviewReviewedBy,"")+" · "+dateTime(e.autoReviewReviewedAt):"Auto-approved · chief review still needed";
        if(approvals.size()>0){JsonElement last=approvals.get(approvals.size()-1);if(last.isJsonObject()){JsonObject a=last.getAsJsonObject();String action=str(a,"action");if("RETURNED".equals(action))return "Returned by "+actorName(names,str(a,"uid"),str(a,"capacity"))+" · "+empty(str(a,"note"),"note not recorded");if("REJECTED".equals(action))return "Rejected by "+actorName(names,str(a,"uid"),str(a,"capacity"))+" · "+empty(str(a,"note"),"reason not recorded");}}
        ExpenseApprovalRoute.Route route=ExpenseApprovalRoute.forExpense(e,receiptUploaded,approvals);
        if(route.kind==ExpenseApprovalRoute.Kind.AUTO)return "Receipt verified — automatic approval is processing.";
        return route.copy.replace("the recorder",actorName(names,e.recorderUid,e.recorderCapacity));
    }
    private static String approvalSummary(ExpenseRecordEntity e,JsonArray approvals,Map<String,String> names){
        if(e.autoApproved)return approvalRoute(e,approvals,names,false);
        if(approvals.isEmpty())return "Approval recorded · reviewer not listed";
        JsonObject a=approvals.get(approvals.size()-1).getAsJsonObject();return actorName(names,str(a,"uid"),str(a,"capacity"))+" · "+dateTime(num(a,"at"));
    }
    private static String actorFromLast(JsonArray approvals,Map<String,String> names,String action){for(int i=approvals.size()-1;i>=0;i--){JsonElement item=approvals.get(i);if(item.isJsonObject()&&action.equals(str(item.getAsJsonObject(),"action")))return actorName(names,str(item.getAsJsonObject(),"uid"),str(item.getAsJsonObject(),"capacity"))+" · "+dateTime(num(item.getAsJsonObject(),"at"));}return "Approval team";}
    private static String paymentsSummary(List<ExpensePaymentEntity> payments,Map<String,String> names){List<String> rows=new ArrayList<>();for(ExpensePaymentEntity p:payments)if(!p.simulation)rows.add(actorName(names,p.recordedByUid,p.recordedByCapacity)+" · "+paymentMethod(p.method)+" · reference "+empty(p.reference,"not recorded")+" · "+dateTime(p.createdAt));return rows.isEmpty()?"Payment recorded":String.join("; ",rows);}
    private static String paymentMethod(String method){if("BANK".equals(method))return "Bank transfer";if("MOBILE_MONEY".equals(method))return "Mobile money";if("CASH".equals(method))return "Cash";return empty(method,"Payment");}
    private static void openReceipt(FinanceHubActivity h,ExpenseRecordEntity e){
        JsonArray refs=parseArray(e.attachmentRefsJson);if(refs.isEmpty())return;JsonObject ref=refs.get(refs.size()-1).getAsJsonObject();String path=str(ref,"path"),local=str(ref,"localPath"),name=empty(str(ref,"name"),"receipt");
        new Thread(()->{try{File file=local.isEmpty()?new File(h.getCacheDir(),"expense-"+e.id+"-"+name):new File(local);if(!file.exists()){if(path.isEmpty())throw new java.io.IOException("Receipt path unavailable");com.google.android.gms.tasks.Tasks.await(com.google.firebase.storage.FirebaseStorage.getInstance().getReference().child(path).getFile(file),60,java.util.concurrent.TimeUnit.SECONDS);}Uri uri=FileProvider.getUriForFile(h,h.getPackageName()+".fileprovider",file);String mime=name.toLowerCase(Locale.ROOT).endsWith(".pdf")?"application/pdf":"image/*";h.runOnUiThread(()->{try{h.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}catch(Exception ex){Toast.makeText(h,"No receipt viewer is available on this device.",Toast.LENGTH_LONG).show();}});}catch(Exception error){android.util.Log.w("ExpenseDetail","Receipt open failed for expense "+e.id,error);h.runOnUiThread(()->Toast.makeText(h,"The receipt could not be opened. Try again when it is online.",Toast.LENGTH_LONG).show());}},"expense-receipt-open").start();
    }

    private static void openJournal(FinanceHubActivity h,String expenseId,String entryId){
        if(entryId==null||entryId.isEmpty())return;
        int accountingIndex=-1;
        if(h.keys!=null)for(int i=0;i<h.keys.length;i++)if("ACCOUNTING".equals(h.keys[i])){accountingIndex=i;break;}
        if(accountingIndex<0){Toast.makeText(h,"Accounting entry is not available for this role.",Toast.LENGTH_LONG).show();return;}
        androidx.fragment.app.Fragment form=h.getSupportFragmentManager().findFragmentByTag("finance-form");
        if(form instanceof FinanceUi.FinanceFormDialog)((FinanceUi.FinanceFormDialog)form).dismiss();
        h.expenseJournalOriginId=expenseId;
        h.expenseJournalOriginScrollY=h.detailOriginScrollY;
        h.selectedEntryId=entryId;
        h.accountingRoute="ENTRY";
        h.suppressDetailOriginReturn=true;
        h.closeDetail();
        if(h.tabs.getSelectedTabPosition()==accountingIndex)h.render();else h.tabs.getTabAt(accountingIndex).select();
    }

    private static LinearLayout detailCard(FinanceHubActivity h,int color){LinearLayout card=new LinearLayout(h);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(h.dp(14),h.dp(12),h.dp(14),h.dp(12));android.graphics.drawable.GradientDrawable bg=h.bg(color,18);bg.setStroke(h.dp(1),0xffe9e1cf);card.setBackground(bg);return card;}
    private static LinearLayout spaced(FinanceHubActivity h,View view){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=h.dp(9);view.setLayoutParams(p);return (LinearLayout)view;}
    private static TextView section(FinanceHubActivity h,String value){return h.label(value,16,FinanceHubState.INK,true);}
    private static TextView addDetailRow(FinanceHubActivity h,LinearLayout card,String title,String value){if(card.getChildCount()>1){View divider=new View(h);divider.setBackgroundColor(0xffe9e1cf);LinearLayout.LayoutParams dividerLp=new LinearLayout.LayoutParams(-1,h.dp(1));dividerLp.topMargin=h.dp(2);dividerLp.bottomMargin=h.dp(2);card.addView(divider,dividerLp);}LinearLayout row=new LinearLayout(h);row.setGravity(Gravity.TOP);row.setPadding(0,h.dp(8),0,h.dp(8));TextView left=h.label(title,14,FinanceHubState.MUTED,false);row.addView(left,new LinearLayout.LayoutParams(0,-2,1));TextView right=h.label(empty(value,"Not recorded"),15,FinanceHubState.INK,true);right.setGravity(Gravity.RIGHT);right.setMaxWidth(h.dp(205));row.addView(right);card.addView(row);return right;}
    private static void addJournalRow(FinanceHubActivity h,LinearLayout card,String title,String detail,String amount,boolean balanced){if(card.getChildCount()>1){View divider=new View(h);divider.setBackgroundColor(0xffe9e1cf);LinearLayout.LayoutParams dl=new LinearLayout.LayoutParams(-1,h.dp(1));dl.topMargin=h.dp(5);dl.bottomMargin=h.dp(5);card.addView(divider,dl);}LinearLayout row=new LinearLayout(h);row.setGravity(Gravity.TOP);row.setPadding(0,h.dp(8),0,h.dp(8));LinearLayout copy=new LinearLayout(h);copy.setOrientation(LinearLayout.VERTICAL);copy.addView(h.label(title,14,FinanceHubState.MUTED,true));TextView details=h.label(detail,14,FinanceHubState.MUTED,false);LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-1,-2);dlp.topMargin=h.dp(3);copy.addView(details,dlp);row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));LinearLayout value=new LinearLayout(h);value.setOrientation(LinearLayout.VERTICAL);value.setGravity(Gravity.RIGHT);value.addView(h.label(amount,16,FinanceHubState.INK,true));if(balanced){TextView check=h.label("✓",16,FinanceHubState.INK,true);check.setGravity(Gravity.RIGHT);value.addView(check);}row.addView(value,new LinearLayout.LayoutParams(-2,-2));card.addView(row);}
    private static void addLinkedRow(FinanceHubActivity h,LinearLayout card,String label,String id,Runnable open){TextView value=addDetailRow(h,card,label,"Open journal entry");value.setTextColor(FinanceHubState.GREEN);value.setOnClickListener(v->open.run());}
    private static TextView detailPill(FinanceHubActivity h,String text,boolean sim){TextView pill=h.label(text,11,sim?0xff765500:FinanceHubState.GREEN,true);pill.setBackground(h.bg(sim?FinanceHubState.AMBER:0xffe2f0e8,24));pill.setPadding(h.dp(10),h.dp(5),h.dp(10),h.dp(5));return pill;}
    private static void action(FinanceHubActivity h,LinearLayout form,String title,int bg,int fg,Runnable run){TextView button=h.label(title,14,fg,true);button.setGravity(Gravity.CENTER);button.setPadding(h.dp(12),h.dp(10),h.dp(12),h.dp(10));button.setBackground(h.bg(bg,24));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=h.dp(6);form.addView(button,p);button.setOnClickListener(v->run.run());}
    private static void actionPair(FinanceHubActivity h,LinearLayout parent,String first,int firstBg,int firstFg,Runnable firstRun,String second,int secondBg,int secondFg,Runnable secondRun){LinearLayout row=new LinearLayout(h);row.setOrientation(LinearLayout.HORIZONTAL);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=h.dp(12);parent.addView(row,rp);TextView a=actionChip(h,first,firstBg,firstFg,firstRun),b=actionChip(h,second,secondBg,secondFg,secondRun);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(0,h.dp(50),1);LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(0,h.dp(50),1);bp.leftMargin=h.dp(10);row.addView(a,ap);row.addView(b,bp);}
    private static TextView actionChip(FinanceHubActivity h,String title,int bg,int fg,Runnable run){TextView button=h.label(title,13,fg,true);button.setGravity(Gravity.CENTER);button.setPadding(h.dp(8),h.dp(6),h.dp(8),h.dp(6));button.setBackground(h.bg(bg,28));button.setOnClickListener(v->run.run());return button;}
    private static String allocation(ExpenseRecordEntity e){if("NONE".equals(e.allocationKind)||e.allocationKind==null||e.allocationKind.isEmpty())return "None — not allocated";if("FARM_WIDE".equals(e.allocationKind))return "Farm-wide";if("NDC_WIDE".equals(e.allocationKind))return "NDC-wide";if("LOT".equals(e.allocationKind))return "Lot "+e.allocationLotRef;if("BLOCK".equals(e.allocationKind))return "Block "+e.allocationBlockId;if("PROGRAMME".equals(e.allocationKind))return "Certification programme · "+empty(e.allocationProgramme,"scope not recorded");if("SPLIT".equals(e.allocationKind))return "Split allocation · "+e.allocationSplitsJson;return e.allocationKind;}
    private static String linkedExpenseLabel(String id,Map<String,String> linked){String value=linked.get(id);return value==null?"Linked expense details are unavailable":"Linked expense · "+value;}
    private static String displayState(String state){return "SUBMITTED".equals(state)?"Waiting for approval":"APPROVED".equals(state)?"Approved · unpaid":"REVERSED".equals(state)?"Reversed":"DISCARDED".equals(state)?"Discarded":state;}
    private static boolean canDiscardLocally(ExpenseRecordEntity e){return "DRAFT".equals(e.state)&&e.submittedAt==0&&ExpenseHistory.parse(e.approvalsJson).isEmpty()&&(e.journalEntryId==null||e.journalEntryId.trim().isEmpty());}
    private static String actorName(Map<String,String> names,String uid,String capacity){String person=names.get(uid);if(person!=null&&!person.isEmpty())return person;if("SYSTEM".equalsIgnoreCase(capacity)||capacity==null||capacity.isEmpty())return "Farm OS";return RecurringRecorderRoles.label(capacity);}
    private static String dateTime(long value){return value<=0?"Not recorded":new java.text.SimpleDateFormat("d MMM yyyy · HH:mm",Locale.getDefault()).format(new java.util.Date(value));}
    private static String empty(String value,String fallback){return value==null||value.trim().isEmpty()?fallback:value;}
    private static JsonArray parseArray(String value){try{JsonElement parsed=JsonParser.parseString(value==null?"[]":value);return parsed.isJsonArray()?parsed.getAsJsonArray():new JsonArray();}catch(Exception e){return new JsonArray();}}
    private static String str(JsonObject object,String key){try{return object.has(key)&&!object.get(key).isJsonNull()?object.get(key).getAsString():"";}catch(Exception e){return "";}}
    private static long num(JsonObject object,String key){try{return object.has(key)?object.get(key).getAsLong():0;}catch(Exception e){return 0;}}
}
