package com.afrinuts.farmos.ui.integrity;

import android.content.Intent;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.IntegrityFindingEntity;
import com.afrinuts.farmos.data.local.entity.MasterBatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.SupplierCommitmentEntity;
import com.afrinuts.farmos.data.local.entity.SupplierInspectionEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tablet right-pane rendering for the same finding detail and resolution flow as phone. */
public class IntegrityFindingDetailPaneFragment extends Fragment {
    private static final String ARG_ID = "finding_id";
    private static final int WHITE = Color.WHITE, INK = 0xFF1C1B1A, MUTED = 0xFF59544C;
    private static final int GREEN = 0xFF0E6B3C, RED = 0xFFB3402A, GOLD = 0xFF916313;
    private static final int CREAM = 0xFFF6F1E7, PALE_RED = 0xFFF8E4DF, PALE_GREEN = 0xFFE3F0E7, PALE_GOLD = 0xFFF5ECD3;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private AppDatabase db;
    private SessionManager session;
    private Context appContext;
    private long findingId;
    private IntegrityFindingEntity finding;
    private List<LinkedRecord> records = new ArrayList<>();
    private LinearLayout root, actions;
    private EditText notes;
    private TextView resolve, reject, review;
    private boolean creatorBlocked;
    private String assignedByDisplayName;

    public static IntegrityFindingDetailPaneFragment newInstance(long id) {
        IntegrityFindingDetailPaneFragment f = new IntegrityFindingDetailPaneFragment();
        Bundle args = new Bundle(); args.putLong(ARG_ID, id); f.setArguments(args); return f;
    }

    @Nullable @Override public View onCreateView(@NonNull android.view.LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        findingId = requireArguments().getLong(ARG_ID);
        session = new SessionManager(requireContext());
        appContext = requireContext().getApplicationContext();
        db = AppDatabase.getInstance(appContext);
        ScrollView scroll = new ScrollView(requireContext()); scroll.setFillViewport(true); scroll.setBackgroundColor(Color.TRANSPARENT);
        root = new LinearLayout(requireContext()); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(24), dp(22), dp(24), dp(24)); scroll.addView(root);
        loadFinding();
        return scroll;
    }

    private void loadFinding() {
        io.execute(() -> {
            IntegrityFindingEntity loaded = db.integrityFindingDao().getById(findingId);
            boolean blocked = loaded != null && currentUserCreatedSource(loaded);
            List<LinkedRecord> loadedRecords = loaded == null ? new ArrayList<>() : loadLinkedRecords(loaded);
            UserEntity assigner = loaded == null || loaded.getAssignedBy() == null ? null : db.userDao().getUserByUid(loaded.getAssignedBy());
            String assignerName = assigner != null && assigner.getName() != null && !assigner.getName().trim().isEmpty()
                    ? assigner.getName() : loaded == null ? null : loaded.getAssignedBy();
            android.app.Activity host = getActivity();
            if (host == null) return;
            host.runOnUiThread(() -> {
                // The tablet list can update repeatedly during a scan and replace this pane.
                // The background load may finish after that replacement has detached us.
                if (!isAdded() || getView() == null || root == null) return;
                if (loaded == null) { root.addView(text("Finding is no longer available.", 16, MUTED, false)); return; }
                finding = loaded; creatorBlocked = blocked; records = loadedRecords; assignedByDisplayName = assignerName; render();
            });
        });
    }

    private void render() {
        root.removeAllViews();
        root.addView(hero());
        LinearLayout evidence = sectionCard("Expected vs actual", true);
        addRow(evidence, "Expected", safe(finding.getExpectedValue()));
        addRow(evidence, "Actual", safe(finding.getActualValue()));
        String difference = finding.getExpectedNumeric() != null && finding.getActualNumeric() != null
                ? format(Math.abs(finding.getExpectedNumeric() - finding.getActualNumeric()), finding.getExpectedValue()) : "—";
        addRow(evidence, "Difference", difference); addRow(evidence, "Status", displayStatus(finding.getStatus()));
        addRow(evidence, "Detected", dateTime(finding.getDetectedAt()));
        addRow(evidence, "Owner", finding.getOwnerName() == null || finding.getOwnerName().trim().isEmpty() ? "Unassigned" : finding.getOwnerName());
        if (finding.getAssignedBy() != null && !finding.getAssignedBy().trim().isEmpty()) {
            addRow(evidence, "Assigned by", safe(assignedByDisplayName) + " · " + date(finding.getAssignedAt() == null ? 0 : finding.getAssignedAt()));
        }

        LinearLayout records = sectionCard("Records behind this finding", true);
        for (LinkedRecord item : this.records) {
            LinearLayout row = row(item.label, item.value);
            if (item.openable) { row.setClickable(true); row.setFocusable(true); row.setOnClickListener(v -> openRecord(item)); }
            records.addView(row); divider(records);
        }
        if (this.records.stream().anyMatch(item -> item.openable)) records.addView(text("Tap a record to open it.", 15, MUTED, false));
        TextView note = text("No automatic correction. A person resolves this finding with notes — the record is never rewritten by the system.", 16, MUTED, false);
        LinearLayout.LayoutParams noteP = new LinearLayout.LayoutParams(-1, -2); noteP.topMargin = dp(14); root.addView(note, noteP);
        if (creatorBlocked) root.addView(text("You recorded the underlying record. Another authorised person must resolve this finding.", 14, RED, true));
        root.addView(text("Resolution notes — required", 16, INK, true));
        notes = new EditText(requireContext()); notes.setTextSize(16); notes.setTextColor(INK); notes.setGravity(Gravity.TOP | Gravity.START);
        notes.setHint("Enter resolution notes before continuing"); notes.setHintTextColor(0xFF8E887F);
        notes.setMinLines(3); notes.setPadding(dp(16), dp(14), dp(16), dp(14)); notes.setBackground(shape(CREAM, 18, 0xFFE9E1CF));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, dp(118)); np.topMargin = dp(8); root.addView(notes, np);
        root.addView(text("Notes are required before a finding can be resolved or rejected.", 14, MUTED, false));
        actions = horizontal(); LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, dp(54)); ap.topMargin = dp(12); root.addView(actions, ap);
        review = action("Mark under review", PALE_GOLD, INK); resolve = action("Resolve", GREEN, WHITE);
        actions.addView(review, new LinearLayout.LayoutParams(0, -1, 1f)); LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -1, 1f); rp.leftMargin = dp(10); actions.addView(resolve, rp);
        reject = text("Reject finding", 14, RED, true); reject.setGravity(Gravity.CENTER); root.addView(reject);
        notes.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { updateActions(); }
            @Override public void afterTextChanged(Editable e) {}
        });
        review.setOnClickListener(v -> transition("UNDER_REVIEW", ""));
        resolve.setOnClickListener(v -> transition("RESOLVED", notes.getText().toString().trim()));
        reject.setOnClickListener(v -> transition("REJECTED", notes.getText().toString().trim()));
        addHistory(); updateActions();
    }

    private View hero() {
        LinearLayout c = new LinearLayout(requireContext()); c.setOrientation(LinearLayout.VERTICAL); LinearLayout line = horizontal();
        boolean critical = "Critical".equalsIgnoreCase(finding.getSeverity());
        TextView icon = text("⚠", 30, critical ? RED : GOLD, true); icon.setGravity(Gravity.CENTER); icon.setBackground(shape(critical ? PALE_RED : PALE_GOLD, 999, Color.TRANSPARENT));
        line.addView(icon, new LinearLayout.LayoutParams(dp(70), dp(70)));
        LinearLayout details = new LinearLayout(requireContext()); details.setOrientation(LinearLayout.VERTICAL); details.setPadding(dp(14), 0, 0, 0);
        details.addView(text(finding.getRuleCode() + " — " + finding.getDescription(), 20, INK, true));
        details.addView(text("Detected " + date(finding.getDetectedAt()) + " · Rule " + finding.getRuleCode() + " · Severity " + finding.getSeverity(), 14, MUTED, false));
        line.addView(details, new LinearLayout.LayoutParams(0, -2, 1f)); c.addView(line);
        LinearLayout pills = horizontal(); LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, dp(32)); pp.topMargin = dp(12); c.addView(pills, pp);
        pills.addView(pill(finding.getSeverity().toUpperCase(Locale.ROOT), critical ? PALE_RED : PALE_GOLD, critical ? RED : GOLD));
        TextView status = pill(finding.getStatus().replace('_', ' '), statusBg(finding.getStatus()), statusColor(finding.getStatus()));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -1); sp.leftMargin = dp(8); pills.addView(status, sp);
        return c;
    }

    private LinearLayout sectionCard(String title, boolean attach) {
        LinearLayout c = new LinearLayout(requireContext()); c.setOrientation(LinearLayout.VERTICAL);
        c.addView(text(title, 20, INK, true));
        if (attach) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(18); root.addView(c, p); }
        return c;
    }

    private List<LinkedRecord> loadLinkedRecords(IntegrityFindingEntity target) {
        List<LinkedRecord> out = new ArrayList<>();
        if ("master_batch".equals(target.getEntityType())) {
            MasterBatchTraceabilityEntity master = db.masterTraceabilityDao().getByMasterBatchNumber(target.getEntityId());
            if (master != null) {
                out.add(new LinkedRecord("Master batch", master.getMasterBatchNumber() + " · " + format(master.getTotalWeightKg(), "kg"), "master", master.getId()));
                for (BatchTraceabilityEntity child : db.batchTraceabilityDao().getChildrenOfMaster(master.getMasterBatchNumber())) {
                    QualityBatchEntity batch = db.qualityBatchDao().getBatchByNumber(child.getBatchNumber());
                    out.add(new LinkedRecord("Child batch", child.getBatchNumber() + " · " + format(child.getWeightKg(), "kg"), batch == null ? null : "batch", batch == null ? 0 : batch.getId()));
                }
            }
        } else if ("quality_batch".equals(target.getEntityType()) || "quality".equals(target.getEntityType())) {
            QualityBatchEntity batch = db.qualityBatchDao().getBatchById(parseId(target.getEntityId()));
            if (batch == null) batch = db.qualityBatchDao().getBatchByNumber(target.getEntityId());
            if (batch != null) out.add(new LinkedRecord("Batch", batch.getBatchNumber() + " · " + format(batch.getWeightKg(), "kg"), "batch", batch.getId()));
        } else if ("supplier".equals(target.getEntityType())) {
            long id = parseId(target.getEntityId()); com.afrinuts.farmos.data.local.entity.SupplierEntity s = db.supplierDao().getSupplierById(id);
            if (s != null) out.add(new LinkedRecord("Supplier", s.getName(), "supplier", id));
        } else if ("block".equals(target.getEntityType())) {
            long id = parseId(target.getEntityId());
            com.afrinuts.farmos.data.local.entity.BlockEntity b = db.blockDao().getBlockById(id);
            out.add(new LinkedRecord("Block", b == null ? target.getEntityId() : b.getBlockName(), "block", id));
        } else if ("revenue".equals(target.getEntityType())) {
            long id = parseId(target.getEntityId());
            com.afrinuts.farmos.data.local.entity.RevenueEntity revenue = db.revenueDao().getRevenueById(id);
            if (revenue != null) out.add(new LinkedRecord("Revenue", safe(revenue.getInvoiceNumber()) + " · " + format(revenue.getTotalAmount(), "FCFA"), "revenue", id));
        } else if ("expense".equals(target.getEntityType())) {
            long id = parseId(target.getEntityId());
            com.afrinuts.farmos.data.local.entity.ExpenseEntity expense = db.expenseDao().getExpenseById(id);
            if (expense != null) out.add(new LinkedRecord("Expense", safe(expense.getDescription()) + " · " + format(expense.getAmount(), "FCFA"), "expense", id));
        } else if ("task".equals(target.getEntityType())) {
            long id = parseId(target.getEntityId());
            com.afrinuts.farmos.data.local.entity.TaskEntity task = db.taskDao().getTaskById(id);
            if (task != null) out.add(new LinkedRecord("Task", safe(task.getTitle()), "task", id));
        } else if ("task_assignment".equals(target.getEntityType())) {
            com.afrinuts.farmos.data.local.entity.TaskAssignmentHistoryEntity assignment = db.taskAssignmentDao().getAssignmentById(parseId(target.getEntityId()));
            if (assignment != null) {
                com.afrinuts.farmos.data.local.entity.TaskEntity task = db.taskDao().getTaskById(assignment.getTaskId());
                if (task != null) out.add(new LinkedRecord("Task", safe(task.getTitle()), "task", task.getId()));
            }
        } else if ("user".equals(target.getEntityType())) {
            long id = parseId(target.getEntityId());
            UserEntity user = db.userDao().getUserById(id);
            if (user != null) out.add(new LinkedRecord("User", safe(user.getName()), AccessMap.canManageUsers(session.getUserRole()) ? "user" : null, id));
        } else if ("programme".equals(target.getEntityType()) || "certification".equals(target.getEntityType())) {
            out.add(new LinkedRecord("Programme", target.getEntityId(), "programme", target.getEntityId()));
        } else if ("document".equals(target.getEntityType())) {
            out.add(new LinkedRecord("Document", target.getEntityId(), "document", target.getEntityId()));
        } else if ("audit".equals(target.getEntityType()) || "inspection".equals(target.getEntityType())
                || "verification".equals(target.getEntityType())) {
            out.add(new LinkedRecord("Check", target.getEntityId(), "check_" + target.getEntityType(), target.getEntityId()));
        } else if ("batch_traceability".equals(target.getEntityType()) || "traceability".equals(target.getEntityType())) {
            long id = parseId(target.getEntityId()); BatchTraceabilityEntity trace = db.batchTraceabilityDao().getById(id);
            if (trace != null) out.add(new LinkedRecord("Traceability", trace.getBatchNumber(), "traceability", id));
        } else if ("master_traceability".equals(target.getEntityType()) || "bulk".equals(target.getEntityType())) {
            MasterBatchTraceabilityEntity master = db.masterTraceabilityDao().getById(parseId(target.getEntityId()));
            if (master == null) master = db.masterTraceabilityDao().getByMasterBatchNumber(target.getEntityId());
            if (master != null) out.add(new LinkedRecord("Bulk master", master.getMasterBatchNumber(), "master", master.getId()));
        } else if ("report".equals(target.getEntityType())) {
            out.add(new LinkedRecord("Report", target.getEntityId(), "report", target.getEntityId()));
        } else if ("supplier_inspection".equals(target.getEntityType()) || "supplier_commitment".equals(target.getEntityType())) {
            long id = parseId(target.getEntityId()); long supplierId = -1; String label = target.getEntityType();
            if ("supplier_inspection".equals(target.getEntityType())) {
                SupplierInspectionEntity inspection = db.supplierInspectionDao().getById(id);
                if (inspection != null) supplierId = inspection.getSupplierId();
            } else {
                SupplierCommitmentEntity commitment = db.supplierCommitmentDao().getById(id);
                if (commitment != null) supplierId = commitment.getSupplierId();
            }
            if (supplierId > 0) {
                com.afrinuts.farmos.data.local.entity.SupplierEntity supplier = db.supplierDao().getSupplierById(supplierId);
                if (supplier != null) out.add(new LinkedRecord(label, supplier.getName(), "supplier", supplierId));
            }
        } else if ("supplier_score_snapshot".equals(target.getEntityType())) {
            com.afrinuts.farmos.data.local.entity.SupplierScoreSnapshotEntity snapshot = db.supplierScoreSnapshotDao().getById(parseId(target.getEntityId()));
            if (snapshot != null) {
                long supplierId = snapshot.getSupplierId();
                com.afrinuts.farmos.data.local.entity.SupplierEntity supplier = db.supplierDao().getSupplierById(supplierId);
                if (supplier != null) out.add(new LinkedRecord("Supplier", supplier.getName(), "supplier", supplierId));
            }
        }
        if (out.isEmpty()) out.add(new LinkedRecord(target.getEntityType(), target.getEntityId(), null, 0));
        return out;
    }

    private void openRecord(LinkedRecord r) {
        if ("user".equals(r.type) && !AccessMap.canManageUsers(session.getUserRole())) return;
        boolean tablet = getResources().getConfiguration().smallestScreenWidthDp >= 600;
        if (tablet) {
            Intent intent;
            switch (r.type) {
                case "master": intent = new Intent(requireContext(), com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity.class).putExtra(com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity.EXTRA_OPEN_MASTER_ID, r.id); break;
                case "batch": intent = new Intent(requireContext(), com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity.class).putExtra(com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity.EXTRA_OPEN_BATCH_ID, r.id); break;
                case "traceability": intent = new Intent(requireContext(), com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity.class).putExtra(com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity.EXTRA_OPEN_TRACEABILITY_ID, r.id); break;
                case "supplier": intent = new Intent(requireContext(), com.afrinuts.farmos.ui.farm.FarmHubActivity.class).putExtra(com.afrinuts.farmos.ui.farm.FarmHubActivity.EXTRA_OPEN_SUPPLIER_ID, r.id); break;
                case "block": intent = new Intent(requireContext(), com.afrinuts.farmos.ui.farm.FarmHubActivity.class).putExtra(com.afrinuts.farmos.ui.farm.FarmHubActivity.EXTRA_OPEN_BLOCK_ID, r.id); break;
                case "task": intent = new Intent(requireContext(), com.afrinuts.farmos.ui.farm.FarmHubActivity.class).putExtra(com.afrinuts.farmos.ui.farm.FarmHubActivity.EXTRA_OPEN_TASK_ID, r.id); break;
                case "user": intent = new Intent(requireContext(), com.afrinuts.farmos.ui.users.UsersListActivity.class).putExtra(com.afrinuts.farmos.ui.users.UsersListActivity.EXTRA_OPEN_USER_ID, r.id); break;
                case "revenue": case "expense": intent = new Intent(requireContext(), com.afrinuts.farmos.ui.finance.FinanceHubActivity.class).putExtra(com.afrinuts.farmos.ui.finance.FinanceHubActivity.EXTRA_OPEN_RECORD_TYPE, r.type).putExtra(com.afrinuts.farmos.ui.finance.FinanceHubActivity.EXTRA_OPEN_RECORD_ID, r.id); break;
                case "programme": case "document": intent = new Intent(requireContext(), com.afrinuts.farmos.ui.compliance.ComplianceHubActivity.class).putExtra(com.afrinuts.farmos.ui.compliance.ComplianceHubActivity.EXTRA_OPEN_RECORD_TYPE, r.type).putExtra(com.afrinuts.farmos.ui.compliance.ComplianceHubActivity.EXTRA_OPEN_RECORD_ID, r.key); break;
                case "due_audit": case "due_inspection": case "due_document": case "due_certification": intent = new Intent(requireContext(), com.afrinuts.farmos.ui.compliance.ComplianceHubActivity.class).putExtra(com.afrinuts.farmos.ui.compliance.ComplianceHubActivity.EXTRA_OPEN_RECORD_TYPE, r.type).putExtra(com.afrinuts.farmos.ui.compliance.ComplianceHubActivity.EXTRA_OPEN_RECORD_ID, r.key); break;
                case "report": intent = new Intent(requireContext(), com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity.class).putExtra(com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity.EXTRA_OPEN_REPORT_TYPE, r.key); break;
                case "check_audit": case "check_inspection": case "check_verification":
                    intent = new Intent(requireContext(), com.afrinuts.farmos.ui.compliance.ComplianceHubActivity.class).putExtra(com.afrinuts.farmos.ui.compliance.ComplianceHubActivity.EXTRA_OPEN_RECORD_TYPE, r.type.substring("check_".length())).putExtra(com.afrinuts.farmos.ui.compliance.ComplianceHubActivity.EXTRA_OPEN_RECORD_ID, r.key); break;
                default: return;
            }
            startActivity(intent);
            return;
        }
        if ("batch".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.quality.QualityBatchDetailActivity.class).putExtra(com.afrinuts.farmos.ui.quality.QualityBatchDetailActivity.EXTRA_BATCH_ID, r.id));
        else if ("master".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.traceability.MasterTraceabilityDetailActivity.class).putExtra(com.afrinuts.farmos.ui.traceability.MasterTraceabilityDetailActivity.EXTRA_MASTER_ID, r.id));
        else if ("supplier".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.suppliers.SupplierDetailActivity.class).putExtra(com.afrinuts.farmos.ui.suppliers.SupplierDetailActivity.EXTRA_SUPPLIER_ID, r.id));
        else if ("block".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.blocks.BlockDetailActivity.class).putExtra(com.afrinuts.farmos.ui.blocks.BlockDetailActivity.EXTRA_BLOCK_ID, r.id));
        else if ("user".equals(r.type) && AccessMap.canManageUsers(session.getUserRole())) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.users.UserDetailActivity.class).putExtra(com.afrinuts.farmos.ui.users.UserDetailActivity.EXTRA_USER_ID, r.id));
        else if ("revenue".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.revenue.RevenueDetailActivity.class).putExtra(com.afrinuts.farmos.ui.revenue.RevenueDetailActivity.EXTRA_REVENUE_ID, r.id));
        else if ("expense".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.expenses.ExpenseDetailActivity.class).putExtra(com.afrinuts.farmos.ui.expenses.ExpenseDetailActivity.EXTRA_EXPENSE_ID, r.id));
        else if ("task".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.tasks.TaskDetailActivity.class).putExtra(com.afrinuts.farmos.ui.tasks.TaskDetailActivity.EXTRA_TASK_ID, r.id));
        else if ("traceability".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.traceability.TraceabilityDetailActivity.class).putExtra(com.afrinuts.farmos.ui.traceability.TraceabilityDetailActivity.EXTRA_TRACEABILITY_ID, r.id));
        else if ("document".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.compliance.DocumentDetailActivity.class).putExtra(com.afrinuts.farmos.ui.compliance.DocumentDetailActivity.EXTRA_DOCUMENT_ID, r.key));
        else if ("check_audit".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.compliance.AuditDetailActivity.class).putExtra(com.afrinuts.farmos.ui.compliance.AuditDetailActivity.EXTRA_AUDIT_ID, r.key));
        else if ("check_inspection".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.compliance.InspectionDetailActivity.class).putExtra(com.afrinuts.farmos.ui.compliance.InspectionDetailActivity.EXTRA_INSPECTION_ID, r.key));
        else if ("check_verification".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.compliance.VerificationDetailActivity.class).putExtra(com.afrinuts.farmos.ui.compliance.VerificationDetailActivity.EXTRA_VERIFICATION_ID, r.key));
        else if ("programme".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.compliance.CertificationDetailActivity.class).putExtra(com.afrinuts.farmos.ui.compliance.CertificationDetailActivity.EXTRA_CERTIFICATION_ID, r.key));
        else if ("report".equals(r.type)) startActivity(new Intent(requireContext(), com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity.class).putExtra(com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity.EXTRA_OPEN_REPORT_TYPE, r.key));
    }

    private void addHistory() {
        LinearLayout c = sectionCard("History — append-only", true);
        try {
            JsonArray a = JsonParser.parseString(finding.getHistoryJson() == null ? "[]" : finding.getHistoryJson()).getAsJsonArray();
            for (int i=0; i<a.size(); i++) { JsonObject e = a.get(i).getAsJsonObject(); String s=e.has("status")?e.get("status").getAsString():"Event"; long at=e.has("at")?e.get("at").getAsLong():0; String actor=e.has("actor")?e.get("actor").getAsString():"—"; addRow(c, displayStatus(s), dateTime(at)+" · "+actor); }
        } catch (Exception e) { addRow(c, "Detected", dateTime(finding.getDetectedAt())+" · Scan run"); }
        if (!containsStatus("UNDER_REVIEW")) addRow(c, "Under review", "Not yet");
        if (!containsStatus("RESOLVED") && !containsStatus("REJECTED")) addRow(c, "Resolved", "Not yet");
        c.addView(text("Resolving never deletes the fact the finding happened — the history stays on the record.", 15, MUTED, false));
    }

    private void updateActions() {
        if (finding == null || notes == null) return;
        UserEntity.UserRole role = session.getUserRole();
        boolean can = AccessMap.canResolveIntegrityFinding(role) && !creatorBlocked;
        if (role == UserEntity.UserRole.COMPLIANCE_OFFICER && (!isComplianceFinding() || "Critical".equalsIgnoreCase(finding.getSeverity()))) can = false;
        boolean open = "OPEN".equals(finding.getStatus()) || "UNDER_REVIEW".equals(finding.getStatus());
        boolean hasNotes = !notes.getText().toString().trim().isEmpty();
        resolve.setEnabled(can && open && hasNotes); resolve.setAlpha(resolve.isEnabled()?1f:.45f);
        reject.setEnabled(can && open && hasNotes); reject.setAlpha(reject.isEnabled()?1f:.45f);
        review.setEnabled(can && "OPEN".equals(finding.getStatus())); review.setAlpha(review.isEnabled()?1f:.45f);
        if (!can) reject.setVisibility(View.GONE);
    }

    private void transition(String status, String note) {
        UserEntity.UserRole role = session.getUserRole();
        if ("RESOLVED".equals(status) || "REJECTED".equals(status)) {
            if (note.trim().isEmpty()) { Toast.makeText(requireContext(), "Resolution notes are required", Toast.LENGTH_SHORT).show(); return; }
            if (!AccessMap.canResolveIntegrityFinding(role) || creatorBlocked
                    || (role == UserEntity.UserRole.COMPLIANCE_OFFICER && (!isComplianceFinding() || "Critical".equalsIgnoreCase(finding.getSeverity())))) {
                Toast.makeText(requireContext(), "You cannot resolve this finding", Toast.LENGTH_SHORT).show(); return;
            }
        }
        io.execute(() -> {
            long now=System.currentTimeMillis(); JsonArray a;
            try { a=JsonParser.parseString(finding.getHistoryJson()==null?"[]":finding.getHistoryJson()).getAsJsonArray(); } catch(Exception e){ a=new JsonArray(); }
            JsonObject entry=new JsonObject(); entry.addProperty("status",status); entry.addProperty("actor",safe(session.getUserName())); entry.addProperty("at",now); entry.addProperty("notes",note); a.add(entry);
            finding.setHistoryJson(new Gson().toJson(a)); finding.setStatus(status); finding.setUpdatedAt(now); finding.setSynced(false);
            if ("RESOLVED".equals(status)||"REJECTED".equals(status)) { finding.setResolvedAt(now); finding.setResolvedBy(safe(session.getUserName())); finding.setResolutionNotes(note); }
            db.integrityFindingDao().update(finding); SyncManager sync=SyncManager.getInstance(appContext); sync.setSyncCenterContext(finding.getFarmId(),null); sync.queueForSync("integrity_finding",finding.getId(), SyncEntity.SyncAction.UPDATE); sync.triggerAutoSync();
            if (isAdded()) requireActivity().runOnUiThread(() -> { Toast.makeText(requireContext(), "Finding marked " + displayStatus(status).toLowerCase(Locale.ROOT), Toast.LENGTH_SHORT).show(); loadFinding(); });
        });
    }

    private boolean currentUserCreatedSource(IntegrityFindingEntity f) {
        long id=parseId(f.getEntityId()); String by=null;
        if ("supplier_inspection".equals(f.getEntityType())) { SupplierInspectionEntity r=db.supplierInspectionDao().getById(id); if(r!=null) by=r.getCreatedBy(); }
        else if ("supplier_commitments".equals(f.getEntityType())) { SupplierCommitmentEntity r=db.supplierCommitmentDao().getById(id); if(r!=null) by=r.getCreatedBy(); }
        return by!=null && (by.equalsIgnoreCase(String.valueOf(session.getUserName()))||by.equalsIgnoreCase(String.valueOf(session.getUserUid())));
    }
    private boolean isComplianceFinding() { String c=finding.getRuleCode(); return "INT-03".equals(c)||"INT-05".equals(c)||"INT-13".equals(c)||"INT-14".equals(c)||"INT-15".equals(c)||"INT-22".equals(c)||"INT-23".equals(c); }
    private boolean containsStatus(String status) { try { JsonArray a=JsonParser.parseString(finding.getHistoryJson()).getAsJsonArray(); for(int i=0;i<a.size();i++) if(status.equals(a.get(i).getAsJsonObject().get("status").getAsString())) return true; } catch(Exception ignored){} return false; }
    private void addRow(LinearLayout c,String label,String value){ LinearLayout r=row(label,value); c.addView(r); divider(c); }
    private LinearLayout row(String label,String value){ LinearLayout r=horizontal(); TextView l=text(label,15,MUTED,true), v=text(value,16,INK,true); v.setGravity(Gravity.RIGHT); r.addView(l,new LinearLayout.LayoutParams(dp(150),-2)); r.addView(v,new LinearLayout.LayoutParams(0,-2,1f)); return r; }
    private TextView action(String s,int bg,int fg){ TextView v=text(s,15,fg,true); v.setGravity(Gravity.CENTER); v.setBackground(shape(bg,999,Color.TRANSPARENT)); return v; }
    private TextView pill(String s,int bg,int fg){ TextView v=text(s,13,fg,true); v.setGravity(Gravity.CENTER); v.setPadding(dp(12),0,dp(12),0); v.setBackground(shape(bg,999,Color.TRANSPARENT)); return v; }
    private LinearLayout horizontal(){ LinearLayout r=new LinearLayout(requireContext()); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); return r; }
    private TextView text(String s,int sp,int color,boolean bold){ TextView v=new TextView(requireContext()); v.setText(s); v.setTextSize(sp); v.setTextColor(color); if(bold)v.setTypeface(Typeface.create("sans-serif",Typeface.BOLD)); v.setPadding(0,dp(5),0,dp(5)); return v; }
    private void divider(LinearLayout c){ View d=new View(requireContext()); d.setBackgroundColor(0xFFE9E1CF); LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(1)); p.topMargin=dp(7); p.bottomMargin=dp(6); c.addView(d,p); }
    private GradientDrawable shape(int color,int radius,int stroke){ GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(stroke!=Color.TRANSPARENT)d.setStroke(dp(1),stroke);return d; }
    private int statusBg(String s){if("RESOLVED".equals(s))return PALE_GREEN;if("UNDER_REVIEW".equals(s))return PALE_GOLD;if("REJECTED".equals(s))return 0xFFE9E6E0;return PALE_RED;}
    private int statusColor(String s){if("RESOLVED".equals(s))return 0xFF0A5530;if("UNDER_REVIEW".equals(s))return GOLD;if("REJECTED".equals(s))return MUTED;return RED;}
    private String displayStatus(String s){return s.replace('_',' ').toLowerCase(Locale.ROOT).replaceFirst("^.",s.substring(0,1).toUpperCase(Locale.ROOT));}
    private String safe(String s){return s==null||s.trim().isEmpty()?"—":s;}
    private String date(long t){return t<=0?"—":new SimpleDateFormat("d MMM yyyy",Locale.getDefault()).format(new Date(t));}
    private String dateTime(long t){return t<=0?"—":new SimpleDateFormat("d MMM yyyy · HH:mm",Locale.getDefault()).format(new Date(t));}
    private String format(double n,String context){String unit=context!=null&&context.toLowerCase(Locale.ROOT).contains("fcfa")?"FCFA":"kg";return String.format(Locale.getDefault(),"%,.0f %s",n,unit);}
    private long parseId(String id){try{return Long.parseLong(id);}catch(Exception e){return -1;}}
    private int dp(float v){return(int)(v*getResources().getDisplayMetrics().density+.5f);}
    @Override public void onDestroy(){super.onDestroy();io.shutdown();}
    private static final class LinkedRecord { final String label,value,type,key; final long id; final boolean openable; LinkedRecord(String l,String v,String t,long i){this(l,v,t,String.valueOf(i),i);} LinkedRecord(String l,String v,String t,String k){this(l,v,t,k,parseLong(k));} private LinkedRecord(String l,String v,String t,String k,long i){label=l;value=v;type=t;key=k;id=i;openable=t!=null&&(i>0||k!=null&&!k.isEmpty());} private static long parseLong(String k){try{return Long.parseLong(k);}catch(Exception e){return -1;}} }
}
