package com.afrinuts.farmos.ui.finance;

import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.utils.FinanceDisplay;
import com.afrinuts.farmos.utils.SessionManager;
import java.util.List;

/** Screen 3: expense record detail sheet, with actions limited by recorder and state. */
public final class ExpenseDetailScreen {
    private ExpenseDetailScreen() {}

    public static void show(FinanceHubActivity h, ExpenseRecordEntity expense, ExpenseCategoryEntity category) {
        new Thread(() -> {
            boolean own = new SessionManager(h).getUserUid().equals(expense.recorderUid);
            if (!h.chief() && !own) { android.util.Log.w("ExpenseDetail", "Blocked scoped detail for another recorder's expense " + expense.id); return; }
            List<ExpensePaymentEntity> payments = AppDatabase.getInstance(h).expensePaymentDao().forExpense(h.farm, expense.id);
            long paid = 0; for (ExpensePaymentEntity payment : payments) if (!payment.simulation) paid += payment.amount;
            long amountPaid = paid;
            boolean hasRefs=expense.attachmentRefsJson!=null&&!expense.attachmentRefsJson.trim().isEmpty()&&!"[]".equals(expense.attachmentRefsJson);
            boolean uploaded=hasRefs&&com.afrinuts.farmos.data.sync.ExpenseAttachmentVerifier.allUploaded(h,h.farm,expense);
            h.runOnUiThread(() -> bind(h, expense, category, amountPaid, uploaded));
        }, "finance-expense-detail").start();
    }

    private static void bind(FinanceHubActivity h, ExpenseRecordEntity e, ExpenseCategoryEntity category, long paid, boolean receiptUploaded) {
        if (h.isFinishing()) return;
        String name = category == null ? e.categoryKey : category.name;
        boolean own = new SessionManager(h).getUserUid().equals(e.recorderUid);
        long outstanding = Math.max(0, e.amountTtc - paid);
        LinearLayout form = new LinearLayout(h); form.setOrientation(LinearLayout.VERTICAL); form.setPadding(h.dp(2), 0, h.dp(2), h.dp(10));
        LinearLayout hero = detailCard(h, Color.WHITE); LinearLayout line = new LinearLayout(h); line.setGravity(Gravity.CENTER_VERTICAL); hero.addView(line);
        LinearLayout copy = new LinearLayout(h); copy.setOrientation(LinearLayout.VERTICAL); line.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        copy.addView(h.label(name, 18, FinanceHubState.INK, true)); copy.addView(h.label(e.payeeName.isEmpty() ? "Payee not recorded" : e.payeeName, 13, FinanceHubState.MUTED, false));
        TextView amount = h.label(FinanceDisplay.money(e.amountTtc) + " FCFA", 22, FinanceHubState.GREEN, true); amount.setGravity(Gravity.RIGHT); line.addView(amount);
        TextView state = detailPill(h, displayState(e.state), e.simulation); LinearLayout.LayoutParams stateLp = new LinearLayout.LayoutParams(-2, -2); stateLp.topMargin = h.dp(10); hero.addView(state, stateLp);
        if (e.simulation) { TextView sim = detailPill(h, "SIM · excluded from totals", true); LinearLayout.LayoutParams simLp = new LinearLayout.LayoutParams(-2, -2); simLp.topMargin = h.dp(7); hero.addView(sim, simLp); }
        form.addView(hero);

        LinearLayout totals = detailCard(h, Color.WHITE); totals.addView(section(h, "Amounts")); addDetailRow(h, totals, "Expense total", FinanceDisplay.money(e.amountTtc) + " FCFA"); addDetailRow(h, totals, "Paid", FinanceDisplay.money(paid) + " FCFA"); addDetailRow(h, totals, "Outstanding", FinanceDisplay.money(outstanding) + " FCFA"); form.addView(spaced(h, totals));
        boolean hasReceiptRefs=e.attachmentRefsJson!=null&&!e.attachmentRefsJson.trim().isEmpty()&&!"[]".equals(e.attachmentRefsJson);
        String receiptText=!hasReceiptRefs?(e.noReceiptDeclared?"No receipt declared":"No attachment"):(receiptUploaded?"Receipt attached":(own?"Receipt upload pending — will retry":"Receipt not yet uploaded"));
        LinearLayout details = detailCard(h, Color.WHITE); details.addView(section(h, "Expense details")); addDetailRow(h, details, "Reference", empty(e.reference, "Not assigned")); addDetailRow(h, details, "Incurred", e.incurredDate); addDetailRow(h, details, "Due", e.dueDate); addDetailRow(h, details, "Allocation", allocation(e)); addDetailRow(h, details, "Description", empty(e.description, "No description")); addDetailRow(h, details, "Receipt", receiptText); if (!e.returnNote.isEmpty()) addDetailRow(h, details, "Returned with", e.returnNote); if (!e.rejectionReason.isEmpty()) addDetailRow(h, details, "Rejected because", e.rejectionReason); if (!e.journalEntryId.isEmpty()) addDetailRow(h, details, "Journal entry", e.journalEntryId); form.addView(spaced(h, details));
        LinearLayout timeline = detailCard(h, 0xfffbf8f1); timeline.addView(section(h, "Timeline")); addDetailRow(h, timeline, "Recorded", dateTime(e.createdAt)); if (e.submittedAt > 0) addDetailRow(h, timeline, "Submitted", dateTime(e.submittedAt)); if (e.autoApproved) addDetailRow(h, timeline, "Approval", "Auto-approved · chief review pending"); else if ("APPROVED".equals(e.state)) addDetailRow(h, timeline, "Approval", "Approved by chief"); form.addView(spaced(h, timeline));

        TextView actionHeading = section(h, "Available actions"); form.addView(actionHeading);
        if (("DRAFT".equals(e.state) || "RETURNED".equals(e.state)) && own) {
            action(h, form, "Edit expense", FinanceHubState.BUTTON_SAND, FinanceHubState.INK, () -> RecordExpenseDialog.show(h, e));
            action(h, form, "Submit expense", FinanceHubState.GREEN, Color.WHITE, () -> ExpenseLifecycle.submit(h, h.farm, e, false, message -> h.runOnUiThread(() -> { Toast.makeText(h, message, Toast.LENGTH_LONG).show(); ExpensesScreen.refresh(h); })));
        } else if ("SUBMITTED".equals(e.state) && h.chief() && !own) {
            if(e.amountTtc>25000&&!receiptUploaded) addDetailRow(h,form,"Approval","Receipt not yet uploaded — approval waits for the receipt");
            else action(h, form, "Approve expense", FinanceHubState.GREEN, Color.WHITE, () -> ExpenseLifecycle.approve(h, h.farm, e, message -> h.runOnUiThread(() -> { Toast.makeText(h, message, Toast.LENGTH_LONG).show(); ExpensesScreen.refresh(h); })));
            TextView note = h.label("Return and reject with a reason will be available when the approval workflow is delivered.", 12, FinanceHubState.MUTED, false); form.addView(note);
        } else if ("SUBMITTED".equals(e.state) && own) {
            addDetailRow(h, form, "Approval", "Waiting for a chief. You cannot approve your own expense.");
        } else if ("APPROVED".equals(e.state) && h.chief()) {
            action(h, form, "Record payment", FinanceHubState.GREEN, Color.WHITE, () -> RecordPaymentDialog.show(h, e));
        } else {
            addDetailRow(h, form, "Next step", "Follow this expense to Paid. Payment and approval controls are not available for this role or state.");
        }
        h.showForm("Expense detail", form, "Close", () -> true, false);
    }

    private static LinearLayout detailCard(FinanceHubActivity h, int color) { LinearLayout card = new LinearLayout(h); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(h.dp(14), h.dp(12), h.dp(14), h.dp(12)); android.graphics.drawable.GradientDrawable bg = h.bg(color, 18); bg.setStroke(h.dp(1), 0xffe9e1cf); card.setBackground(bg); return card; }
    private static LinearLayout spaced(FinanceHubActivity h, View view) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = h.dp(9); view.setLayoutParams(p); return (LinearLayout) view; }
    private static TextView section(FinanceHubActivity h, String value) { return h.label(value, 16, FinanceHubState.INK, true); }
    private static void addDetailRow(FinanceHubActivity h, LinearLayout card, String title, String value) { LinearLayout row = new LinearLayout(h); row.setGravity(Gravity.TOP); row.setPadding(0, h.dp(5), 0, h.dp(5)); TextView left = h.label(title, 12, FinanceHubState.MUTED, true); row.addView(left, new LinearLayout.LayoutParams(0, -2, 1)); TextView right = h.label(empty(value, "Not recorded"), 13, FinanceHubState.INK, true); right.setGravity(Gravity.RIGHT); right.setMaxWidth(h.dp(205)); row.addView(right); card.addView(row); }
    private static TextView detailPill(FinanceHubActivity h, String text, boolean sim) { TextView pill = h.label(text, 11, sim ? 0xff765500 : FinanceHubState.GREEN, true); pill.setBackground(h.bg(sim ? FinanceHubState.AMBER : 0xffe2f0e8, 24)); pill.setPadding(h.dp(10), h.dp(5), h.dp(10), h.dp(5)); return pill; }
    private static void action(FinanceHubActivity h, LinearLayout form, String title, int bg, int fg, Runnable run) { TextView button = h.label(title, 14, fg, true); button.setGravity(Gravity.CENTER); button.setPadding(h.dp(12), h.dp(10), h.dp(12), h.dp(10)); button.setBackground(h.bg(bg, 24)); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = h.dp(6); form.addView(button, p); button.setOnClickListener(v -> run.run()); }
    private static String allocation(ExpenseRecordEntity e) { if ("LOT".equals(e.allocationKind)) return "Lot " + e.allocationLotRef; if ("BLOCK".equals(e.allocationKind)) return "Block " + e.allocationBlockId; if ("SPLIT".equals(e.allocationKind)) return e.allocationSplitsJson; return "Farm-wide"; }
    private static String displayState(String state) { return "SUBMITTED".equals(state) ? "Waiting for approval" : "APPROVED".equals(state) ? "Approved" : state; }
    private static String dateTime(long value) { return value <= 0 ? "Not recorded" : new java.text.SimpleDateFormat("d MMM yyyy · HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(value)); }
    private static String empty(String value, String fallback) { return value == null || value.trim().isEmpty() ? fallback : value; }
}
