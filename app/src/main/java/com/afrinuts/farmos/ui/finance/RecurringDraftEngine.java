package com.afrinuts.farmos.ui.finance;

import android.widget.Toast;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.local.entity.RecurringTemplateEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.remote.ExpenseFirestoreMapper;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Creates one deterministic draft from a due template in its current role holder's session. */
public final class RecurringDraftEngine {
    private static final List<String> FREQUENCIES = Arrays.asList("Weekly", "Every 2 weeks", "Monthly", "Every 2 months", "Quarterly", "Every 6 months", "Yearly");
    private RecurringDraftEngine() {}

    public static LocalDate dueDate(RecurringTemplateEntity template, LocalDate today) {
        if (template == null || !"ACTIVE".equals(template.status) || template.firstDueDate == null || template.firstDueDate.isEmpty()) return null;
        try {
            LocalDate due = template.lastDraftDueDate == null || template.lastDraftDueDate.isEmpty()
                    ? LocalDate.parse(template.nextDueDate.isEmpty() ? template.firstDueDate : template.nextDueDate)
                    : advance(LocalDate.parse(template.lastDraftDueDate), template.frequency);
            LocalDate end = template.endDate == null || template.endDate.isEmpty() ? null : LocalDate.parse(template.endDate);
            return !due.isAfter(today) && (end == null || !due.isAfter(end)) ? due : null;
        } catch (RuntimeException error) { return null; }
    }

    public static LocalDate nextDueDate(RecurringTemplateEntity template) {
        if (template == null || template.firstDueDate == null || template.firstDueDate.isEmpty()) return null;
        try {
            if (template.lastDraftDueDate == null || template.lastDraftDueDate.isEmpty())
                return LocalDate.parse(template.nextDueDate.isEmpty() ? template.firstDueDate : template.nextDueDate);
            return advance(LocalDate.parse(template.lastDraftDueDate), template.frequency);
        } catch (RuntimeException error) { return null; }
    }

    public static String draftId(String templateId, LocalDate due) { return templateId + "_" + due; }

    private static LocalDate advance(LocalDate due, String frequency) {
        switch (frequency) {
            case "Weekly": return due.plusWeeks(1);
            case "Every 2 weeks": return due.plusWeeks(2);
            case "Every 2 months": return due.plusMonths(2);
            case "Quarterly": return due.plusMonths(3);
            case "Every 6 months": return due.plusMonths(6);
            case "Yearly": return due.plusYears(1);
            default: return due.plusMonths(1);
        }
    }

    public static void open(FinanceHubActivity h, RecurringTemplateEntity template, boolean dueOnly) {
        SessionManager session = new SessionManager(h);
        if (session.getUserRole() == UserEntity.UserRole.OWNER || !h.capacity.equals(template.recorderCapacity)) {
            Toast.makeText(h, "This draft belongs to the " + RecurringRecorderRoles.label(template.recorderCapacity)
                    + " role. Open it in that role holder’s own session.", Toast.LENGTH_LONG).show();
            return;
        }
        new Thread(() -> {
            try {
                AppDatabase db = AppDatabase.getInstance(h);
                RecurringTemplateEntity current = db.recurringTemplateDao().get(h.farm, template.id);
                if (current == null) { message(h, "This template is not synced on this device yet."); return; }
                ExpenseCategoryEntity category=db.expenseCategoryDao().get(h.farm,current.categoryKey);
                if(category==null){message(h,"The category for this template is unavailable on this device. Sync Categories & thresholds, then try again.");return;}
                if(!RecurringRecorderRoles.isChief(current.recorderCapacity)&&!RecurringRecorderRoles.forCategory(category).contains(current.recorderCapacity)){message(h,"The "+RecurringRecorderRoles.label(current.recorderCapacity)+" role is no longer in scope for "+category.name+". A chief must edit the template or widen the category scope.");return;}
                LocalDate due = dueDate(current, LocalDate.now());
                if (due == null && dueOnly) { message(h, "There is no due draft for this template yet."); return; }
                if (due == null) due = LocalDate.now();
                ExpenseRecordEntity draft = createOnServer(h, current, due, session.getUserUid(), dueOnly);
                if (draft == null) { message(h, "A draft for this due date already exists, or the template changed on the server. Refresh and try again; ask a chief if the template needs updating."); return; }
                db.expenseRecordDao().save(draft);
                db.recurringTemplateDao().save(current);
                h.runOnUiThread(() -> {
                    if (h.isFinishing()) return;
                    ExpensesScreen.refreshVisible(h.farm);
                    RecordExpenseDialog.show(h, draft);
                });
            } catch (Exception error) {
                android.util.Log.w("RecurringDraftEngine", "Could not create recurring expense draft", error);
                String detail=String.valueOf(error.getMessage()==null?"":error.getMessage()).toLowerCase(java.util.Locale.ROOT);message(h,detail.contains("permission_denied")||detail.contains("permission denied")?"The server refused to open this due draft. Check the template recorder and category scope, then ask a chief to update it.":"Could not open the due draft because sync did not finish. Nothing was changed — check the connection and retry.");
            }
        }, "recurring-draft-create").start();
    }

    private static ExpenseRecordEntity createOnServer(FinanceHubActivity h, RecurringTemplateEntity local,
                                                       LocalDate requestedDue, String uid, boolean dueOnly) throws Exception {
        FirebaseFirestore fs = FirebaseFirestore.getInstance();
        String farm = String.valueOf(h.farm);
        DocumentReference templateRef = fs.collection("farms").document(farm).collection("recurring_expenses").document(local.id);
        String draftId = draftId(local.id, requestedDue);
        DocumentReference expenseRef = fs.collection("farms").document(farm).collection("expense_records").document(draftId);
        final DocumentReference[] targetRef = {expenseRef};
        final boolean[] reopenedDiscarded = {false};
        ExpenseCategoryEntity category = AppDatabase.getInstance(h).expenseCategoryDao().get(h.farm, local.categoryKey);
        if (category == null) throw new IllegalStateException("Template category is unavailable");
        long now = System.currentTimeMillis();
        ExpenseRecordEntity draft = new ExpenseRecordEntity();
        draft.id = draftId; draft.farmId = h.farm; draft.categoryKey = local.categoryKey; draft.accountCode = category.accountCode;
        draft.payeeName = local.payeeName; draft.amountHt = local.guideAmount; draft.amountTtc = local.guideAmount;
        draft.incurredDate = requestedDue.toString(); draft.dueDate = requestedDue.toString(); draft.state = "DRAFT";
        draft.recorderUid = uid; draft.recorderCapacity = local.recorderCapacity; draft.recurringTemplateId = local.id;
        draft.allocationKind = "Farm-wide".equalsIgnoreCase(local.allocation) ? "FARM_WIDE" : "NONE";
        String note=local.guideNote==null?"":local.guideNote.trim();if(note.matches("[0-9\\s,._-]+"))note="";String encodedNote=note.isEmpty()?"":java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(note.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        draft.autoApprovalRuleVersion = (local.evidenceRequired ? "RECURRING|e=1|rg=" : "RECURRING|e=0|rg=")+local.guideAmount+(encodedNote.isEmpty()?"":"|rn="+encodedNote);
        draft.description = local.title + " — " + requestedDue.format(DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH))
                + (local.authorisationRef.isEmpty() ? "" : " · " + local.authorisationRef)
                + " · Guide: " + com.afrinuts.farmos.utils.FinanceDisplay.money(local.guideAmount) + " FCFA"
                + (local.guideNote.isEmpty()||local.guideNote.trim().matches("[0-9\\s,._-]+") ? "" : " · " + local.guideNote) + " — confirm the actual amount";
        draft.createdAt = now; draft.updatedAt = now; draft.synced = true;
        List<String> history = parseHistory(local.historyJson);
        String historyRow = "Draft created · " + RecurringRecorderRoles.label(local.recorderCapacity) + " · " + requestedDue;
        final ExpenseRecordEntity result = Tasks.await(fs.runTransaction(transaction -> {
            targetRef[0] = expenseRef; reopenedDiscarded[0] = false; draft.id = draftId;
            com.google.firebase.firestore.DocumentSnapshot remoteTemplate = transaction.get(templateRef);
            com.google.firebase.firestore.DocumentSnapshot remoteDraft = transaction.get(expenseRef);
            if (remoteDraft.exists()) {
                if ("DISCARDED".equals(remoteDraft.getString("state"))) {
                    String replacementId = draftId + "_" + UUID.randomUUID();
                    DocumentReference replacementRef = fs.collection("farms").document(farm).collection("expense_records").document(replacementId);
                    if (transaction.get(replacementRef).exists()) return null;
                    targetRef[0] = replacementRef; reopenedDiscarded[0] = true;
                    draft.id = replacementId;
                } else {
                String existingUid = remoteDraft.getString("recorderUid");
                return uid.equals(existingUid) ? ExpenseFirestoreMapper.record(remoteDraft, h.farm) : null;
                }
            }
            if (!remoteTemplate.exists() || !"ACTIVE".equals(remoteTemplate.getString("status"))
                    || !local.recorderCapacity.equals(remoteTemplate.getString("recorderCapacity"))
                    || !local.categoryKey.equals(remoteTemplate.getString("categoryKey"))) return null;
            String lastDraft = remoteTemplate.getString("lastDraftDueDate");
            if (lastDraft != null && !lastDraft.isEmpty() && !requestedDue.isAfter(LocalDate.parse(lastDraft))
                    && !(reopenedDiscarded[0] && requestedDue.equals(LocalDate.parse(lastDraft)))) return null;
            String start = remoteTemplate.getString("nextDueDate");
            if (start == null || start.isEmpty()) start = remoteTemplate.getString("firstDueDate");
            LocalDate currentDue = lastDraft == null || lastDraft.isEmpty() ? LocalDate.parse(start) : advance(LocalDate.parse(lastDraft), remoteTemplate.getString("frequency"));
            if (dueOnly && ((!currentDue.equals(requestedDue) && !reopenedDiscarded[0]) || currentDue.isAfter(LocalDate.now()) && !reopenedDiscarded[0])) return null;
            String end = remoteTemplate.getString("endDate");
            if (end != null && !end.isEmpty() && requestedDue.isAfter(LocalDate.parse(end))) return null;
            Map<String,Object> expense = expensePayload(draft);
            transaction.set(targetRef[0], expense);
            if (!reopenedDiscarded[0]) {
                List<String> appended = new ArrayList<>();
                Object old = remoteTemplate.get("history");
                if (old instanceof List) for (Object item : (List<?>) old) if (item instanceof String) appended.add((String) item);
                appended.add(historyRow);
                Map<String,Object> update = new HashMap<>(); update.put("lastDraftDueDate", requestedDue.toString());
                update.put("updatedAt", now); update.put("history", appended);
                transaction.update(templateRef, update);
            }
            return draft;
        }), 30, TimeUnit.SECONDS);
        if (result == null) return null;
        if (result.recorderUid == null || result.recorderUid.isEmpty()) result.recorderUid = uid;
        if (result.recorderCapacity == null || result.recorderCapacity.isEmpty()) result.recorderCapacity = local.recorderCapacity;
        if (result.recurringTemplateId == null || result.recurringTemplateId.isEmpty()) result.recurringTemplateId = local.id;
        if (!reopenedDiscarded[0]) { local.lastDraftDueDate = requestedDue.toString(); local.updatedAt = now;
            history.add(historyRow); local.historyJson = new com.google.gson.Gson().toJson(history); }
        return result;
    }

    private static Map<String,Object> expensePayload(ExpenseRecordEntity e) {
        Map<String,Object> d = new HashMap<>();
        d.put("id", e.id); d.put("farmId", e.farmId); d.put("reference", ""); d.put("categoryKey", e.categoryKey);
        d.put("accountCode", e.accountCode); d.put("supplierId", ""); d.put("payeeName", e.payeeName);
        d.put("amountHt", e.amountHt); d.put("vatAmount", 0); d.put("amountTtc", e.amountTtc);
        d.put("currency", "XOF"); d.put("originalAmount", 0); d.put("exchangeRate", 0);
        d.put("incurredDate", e.incurredDate); d.put("dueDate", e.dueDate); d.put("description", e.description);
        d.put("attachmentRefs", Collections.emptyList()); d.put("noReceiptDeclared", false);
        d.put("allocationKind", e.allocationKind == null || e.allocationKind.isEmpty() ? "NONE" : e.allocationKind); d.put("allocationLotRef", ""); d.put("allocationBlockId", "");
        d.put("allocationProgramme", ""); d.put("allocationSplits", Collections.emptyList()); d.put("state", "DRAFT");
        d.put("recorderUid", e.recorderUid); d.put("recorderCapacity", e.recorderCapacity); d.put("submittedAt", 0);
        d.put("approvals", Collections.emptyList()); d.put("autoApproved", false); d.put("autoApprovalRuleVersion", "");
        d.put("autoReviewReviewedAt", 0); d.put("autoReviewReviewedBy", ""); d.put("payOnApproval", false);
        d.put("paymentMethod", "BANK"); d.put("paymentReference", ""); d.put("paymentValueDate", "");
        d.put("capitalTreatment", "EXPENSE"); d.put("rejectionReason", ""); d.put("returnNote", "");
        d.put("journalEntryId", ""); d.put("reversalOfId", ""); d.put("reversedById", ""); d.put("correctionOfId", "");
        d.put("history", Collections.emptyList()); d.put("reversalReason", ""); d.put("reversedByUid", "");
        d.put("reversedAt", 0); d.put("simulation", false); d.put("recurringTemplateId", e.recurringTemplateId);
        d.put("autoApprovalRuleVersion",e.autoApprovalRuleVersion);
        d.put("capitalAssetId", ""); d.put("createdAt", e.createdAt); d.put("updatedAt", e.updatedAt);
        return d;
    }

    private static List<String> parseHistory(String value) {
        try {
            List<String> rows = new com.google.gson.Gson().fromJson(value,
                    new com.google.gson.reflect.TypeToken<List<String>>() {}.getType());
            return rows == null ? new ArrayList<>() : rows;
        } catch (Exception ignored) { return new ArrayList<>(); }
    }

    private static void message(FinanceHubActivity h, String text) {
        h.runOnUiThread(() -> { if (!h.isFinishing()) Toast.makeText(h, text, Toast.LENGTH_LONG).show(); });
    }
}
