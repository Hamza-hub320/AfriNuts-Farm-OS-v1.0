package com.afrinuts.farmos.ui.plant;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.utils.SessionManager;
import com.afrinuts.farmos.utils.TraceabilityAutoCreator;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Derived Plant stock view. Inventory states come from batches and stage records. */
public class InventoryFragment extends Fragment {
    public interface Listener { void onInventoryLotSelected(String batchId, String kind); }
    private LinearLayout content;
    private SessionManager session;
    private UserEntity user;
    private UserEntity.UserRole role;
    private Set<String> activeOffers = new HashSet<>();
    private Map<String, Boolean> received = new HashMap<>();
    private boolean offerCheckFailed;

    @Nullable @Override public View onCreateView(@NonNull android.view.LayoutInflater inflater,
                                                 @Nullable ViewGroup parent, @Nullable Bundle state) {
        session = new SessionManager(requireContext());
        role = session.getUserRole();
        ScrollView scroll = new ScrollView(requireContext());
        scroll.setFillViewport(true);
        content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        int side = getResources().getConfiguration().smallestScreenWidthDp >= 600 ? dp(12) : 0;
        content.setPadding(side, dp(14), side, dp(112));
        scroll.addView(content);
        refresh();
        return scroll;
    }

    @Override public void onResume() { super.onResume(); refresh(); }
    public void refresh() {
        if (!isAdded() || content == null) return;
        long farmId = 1;
        String uid = session.getUserUid();
        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(requireContext().getApplicationContext());
            UserEntity loadedUser = db.userDao().getUserByUid(uid);
            long fid = loadedUser == null ? farmId : loadedUser.getFarmId();
            if (loadedUser != null) user = loadedUser;
            new TraceabilityAutoCreator(requireContext().getApplicationContext(), fid).createMissingTraceabilities();
            List<QualityBatchEntity> batches = db.qualityBatchDao().getBatchesByFarmId(fid);
            List<StageRecordEntity> allStages = db.stageRecordDao().getAll();
            Map<String, List<StageRecordEntity>> stages = new HashMap<>();
            for (StageRecordEntity record : allStages) stages.computeIfAbsent(record.getBatchId(), k -> new ArrayList<>()).add(record);
            Map<Long, SupplierEntity> suppliers = new HashMap<>();
            for (QualityBatchEntity batch : batches) if (batch.getSupplierId() != null) {
                SupplierEntity supplier = db.supplierDao().getSupplierById(batch.getSupplierId());
                if (supplier != null) suppliers.put(batch.getSupplierId(), supplier);
            }
            batches.sort(Comparator.comparingLong(QualityBatchEntity::getProcessingDate));
            List<QualityBatchEntity> raw = new ArrayList<>(), wip = new ArrayList<>(), packed = new ArrayList<>();
            for (QualityBatchEntity b : batches) {
                if (Boolean.TRUE.equals(received.get(b.getBatchNumber()))) continue;
                List<StageRecordEntity> records = stages.getOrDefault(String.valueOf(b.getId()), new ArrayList<>());
                records.sort(Comparator.comparingInt(StageRecordEntity::getStage).thenComparingLong(StageRecordEntity::getDate));
                if (records.stream().anyMatch(s -> s.getStage() == 9)) { packed.add(b); continue; }
                if (!records.isEmpty()) { wip.add(b); continue; }
                if (b.isRcn() && b.isSaleable() && db.revenueDao().getRevenuesByBatchId(b.getId()).isEmpty()
                        && db.batchTraceabilityDao().getByQualityBatchId(b.getId()) != null) raw.add(b);
            }
            // FIFO age order is processing date for raw and WIP; packed order is stage-9 date.
            packed.sort(Comparator.comparingLong(b -> stages.get(String.valueOf(b.getId())).stream()
                    .filter(s -> s.getStage() == 9).mapToLong(StageRecordEntity::getDate).min().orElse(Long.MAX_VALUE)));
            loadOfferAndReceiptStatus(() -> {
                if (!isAdded() || content == null) return;
                render(raw, wip, packed, stages, suppliers);
            });
        }).start();
    }

    private void loadOfferAndReceiptStatus(Runnable done) {
        new PortalApiClient().listSaleOffers(new PortalApiClient.SaleOffersCallback() {
            @Override public void onSuccess(List<PortalApiClient.SaleOfferBatch> offers) {
                activeOffers.clear(); offerCheckFailed = false;
                if (offers != null) for (PortalApiClient.SaleOfferBatch o : offers) if (active(o.status)) activeOffers.add(o.batchId);
                new PortalApiClient().listBatchReceiptStatus(new PortalApiClient.BatchAvailabilityCallback() {
                    @Override public void onSuccess(Map<String, Boolean> map) { received = map == null ? new HashMap<>() : map; done.run(); }
                    @Override public void onError(String message) { received = new HashMap<>(); done.run(); }
                });
            }
            @Override public void onError(String message) { offerCheckFailed = true; done.run(); }
        });
    }

    private boolean active(String status) {
        if (status == null) return true;
        String s = status.trim().toUpperCase(Locale.ROOT);
        return !s.equals("REJECTED") && !s.equals("CANCELLED") && !s.equals("CANCELED") && !s.equals("EXPIRED");
    }

    private void render(List<QualityBatchEntity> raw, List<QualityBatchEntity> wip, List<QualityBatchEntity> packed,
                        Map<String, List<StageRecordEntity>> stages, Map<Long, SupplierEntity> suppliers) {
        content.removeAllViews();
        boolean operator = role == UserEntity.UserRole.OPERATOR;
        boolean qc = role == UserEntity.UserRole.QC_OFFICER;
        boolean compliance = role == UserEntity.UserRole.COMPLIANCE_OFFICER;
        if (operator) {
            title("Showing your stage only", null);
            int assigned = user == null || user.getPlantStage() == null ? 0 : user.getPlantStage();
            if (assigned == 0) { empty("No stage assigned yet."); return; }
            wip.removeIf(b -> latestStage(stages.get(String.valueOf(b.getId()))) + 1 != assigned);
        }
        raw.removeIf(b -> activeOffers.contains(String.valueOf(b.getId())) || activeOffers.contains(b.getBatchNumber()));
        Set<Long> breachedIds = new HashSet<>();
        if (!operator && !qc && !offerCheckFailed) breachedIds = renderFifo(raw, wip, stages);
        else if (offerCheckFailed && !operator && !qc) {
            View warning = card(); warning.setBackground(round(0xFFF7ECCE, 20));
            addText((ViewGroup) warning, "Could not check sale offers. Connect to the internet to view RCN inventory safely.", 15, 0xFF6B4D14, true);
            content.addView(warning, margins(-1, -2, 0, 0, 0, dp(16)));
        }
        if (!operator) renderSection("RCN", offerCheckFailed ? new ArrayList<>() : raw, stages, suppliers, "RCN", compliance, qc, breachedIds);
        renderSection("Work-in-progress", wip, stages, suppliers, "WIP", compliance, qc, breachedIds);
        if (!operator) renderSection("Finished kernels", packed, stages, suppliers, "PACKED", compliance, qc, breachedIds);
    }

    static Set<Long> breachedRawIds(List<QualityBatchEntity> raw, List<QualityBatchEntity> allBatches,
                                    List<QualityBatchEntity> inProcess, Map<String, List<StageRecordEntity>> stages) {
        Set<Long> result = new HashSet<>();
        for (QualityBatchEntity candidate : raw) {
            for (QualityBatchEntity newer : allBatches) {
                boolean alreadyOnLine = !stages.getOrDefault(String.valueOf(newer.getId()), new ArrayList<>()).isEmpty();
                if (newer.getProcessingDate() > candidate.getProcessingDate() && alreadyOnLine) {
                    result.add(candidate.getId());
                    break;
                }
            }
            if (!result.contains(candidate.getId())) for (QualityBatchEntity newer : inProcess) {
                if (newer.getProcessingDate() > candidate.getProcessingDate()) { result.add(candidate.getId()); break; }
            }
        }
        return result;
    }

    private Set<Long> renderFifo(List<QualityBatchEntity> raw, List<QualityBatchEntity> wip, Map<String, List<StageRecordEntity>> stages) {
        List<QualityBatchEntity> breached = new ArrayList<>();
        long oldestBreached = Long.MAX_VALUE;
        Set<Long> breachedIds = breachedRawIds(raw, raw, wip, stages);
        for (QualityBatchEntity candidate : raw) if (breachedIds.contains(candidate.getId())) { breached.add(candidate); oldestBreached = Math.min(oldestBreached, candidate.getProcessingDate()); }
        LinearLayout box = card(); box.setPadding(dp(16), dp(13), dp(16), dp(13)); box.setBackground(round(0xFFF7ECCE, 20));
        LinearLayout head = new LinearLayout(requireContext()); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = text("FIFO — oldest first", 16, 0xFF1C1B1A, true);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(0, -2, 1f);
        head.addView(heading, headingParams);
        TextView count = text(breached.size() + " BREACH" + (breached.size() == 1 ? "" : "ES"), 12, 0xFFB3402A, true);
        count.setBackground(round(0xFFF8E4DD, 999)); count.setPadding(dp(10), dp(5), dp(10), dp(5));
        head.addView(count, new LinearLayout.LayoutParams(-2, -2)); box.addView(head);
        TextView summary = text("RCN and finished kernels are listed oldest first.", 14, 0xFF3D3A35, false);
        summary.setIncludeFontPadding(false);
        LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(-1, -2); summaryParams.topMargin = dp(5); box.addView(summary, summaryParams);
        if (!breached.isEmpty()) {
            QualityBatchEntity first = breached.get(0);
            for (QualityBatchEntity candidate : raw) if (candidate.getProcessingDate() == oldestBreached) { first = candidate; break; }
            TextView detail = text("Breach: " + first.getBatchNumber() + " is still in store while newer lots reached the line.", 14, 0xFF3D3A35, false);
            detail.setIncludeFontPadding(false);
            LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2); detailParams.topMargin = dp(3); box.addView(detail, detailParams);
        }
        content.addView(box, margins(-1, -2, dp(12), 0, dp(12), 0));
        Set<Long> ids = new HashSet<>(); for (QualityBatchEntity batch : breached) ids.add(batch.getId()); return ids;
    }

    private void renderSection(String name, List<QualityBatchEntity> rows, Map<String, List<StageRecordEntity>> stages,
                               Map<Long, SupplierEntity> suppliers, String kind, boolean compliance, boolean qualityOnly, Set<Long> breachedIds) {
        double total = 0; for (QualityBatchEntity b : rows) {
            List<StageRecordEntity> records = stages.getOrDefault(String.valueOf(b.getId()), new ArrayList<>());
            StageRecordEntity packedRecord = records.stream().filter(s -> s.getStage() == 9).findFirst().orElse(null);
            StageRecordEntity latestRecord = records.stream().max(Comparator.comparingInt(StageRecordEntity::getStage)).orElse(null);
            total += packedRecord != null ? packedRecord.getOutputWeightKg() : latestRecord != null ? latestRecord.getOutputWeightKg() : b.getWeightKg();
        }
        title(name, qualityOnly || compliance ? null : rows.size() + " lots · " + number(total) + " kg");
        if (rows.isEmpty()) {
            empty("RCN".equals(kind) ? "No raw cashew in store" : "WIP".equals(kind) ? "Nothing in process" : "No packed kernels in store");
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            QualityBatchEntity batch = rows.get(i);
            List<StageRecordEntity> records = stages.getOrDefault(String.valueOf(batch.getId()), new ArrayList<>());
            StageRecordEntity latest = records.isEmpty() ? null : records.get(records.size() - 1);
            StageRecordEntity packed = records.stream().filter(r -> r.getStage() == 9).findFirst().orElse(null);
            LinearLayout c = card(); c.setOnClickListener(v -> {
                if (getActivity() instanceof Listener) ((Listener) getActivity()).onInventoryLotSelected(String.valueOf(batch.getId()), kind);
            });
            LinearLayout head = new LinearLayout(requireContext()); head.setGravity(Gravity.CENTER_VERTICAL);
            if (!qualityOnly && !compliance) {
                TextView pos = text(String.valueOf(i + 1), 13, 0xFF7A5F22, true); pos.setGravity(Gravity.CENTER);
                pos.setBackground(round(0xFFF3EAD8, 999)); head.addView(pos, new LinearLayout.LayoutParams(dp(24), dp(24)));
            }
            TextView lot = text(batch.getBatchNumber(), 16, 0xFF1C1B1A, true); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1); lp.leftMargin = dp(8); head.addView(lot, lp);
            boolean breached = "RCN".equals(kind) && breachedIds.contains(batch.getId());
            String badge = breached ? "FIFO BREACH" : "RCN".equals(kind) ? batch.getQualityGrade().getDisplayName().toUpperCase(Locale.ROOT)
                    : "WIP".equals(kind) ? "Stage " + (latest == null ? 0 : latest.getStage()) : "PACKED";
            pill(head, badge, breached ? 0xFFF8E4DD : "PACKED".equals(kind) ? 0xFFF3EAD8 : 0xFFE3F0E7, breached ? 0xFFB3402A : "PACKED".equals(kind) ? 0xFF7A5F22 : 0xFF0A5530);
            c.addView(head);
            SupplierEntity supplier = batch.getSupplierId() == null ? null : suppliers.get(batch.getSupplierId());
            String source = supplier == null ? "—" : supplier.getName() + (supplier.getRegion() == null || supplier.getRegion().isEmpty() ? "" : " · " + supplier.getRegion());
            if ("WIP".equals(kind)) source = latest == null ? "—" : latest.getMachine() + " · Stage " + latest.getStage() + " of 9 — " + stageName(latest.getStage());
            if ("PACKED".equals(kind)) source += " · packed " + date(packed == null ? batch.getProcessingDate() : packed.getDate());
            TextView sourceLine = text(source, 14, 0xFF59544C, false); LinearLayout.LayoutParams sourceParams = new LinearLayout.LayoutParams(-1, -2); sourceParams.topMargin = dp(6); c.addView(sourceLine, sourceParams);
            if (!qualityOnly && !compliance) {
                View divider = new View(requireContext()); divider.setBackgroundColor(0xFFECE2D0); LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, dp(1)); dividerParams.topMargin=dp(12); c.addView(divider,dividerParams);
                LinearLayout metrics = new LinearLayout(requireContext()); metrics.setPadding(0, dp(12), 0, 0);
                addMetric(metrics, "WEIGHT", number(packed == null ? latest == null ? batch.getWeightKg() : latest.getOutputWeightKg() : packed.getOutputWeightKg()) + " kg");
                addMetric(metrics, "AGE", age(packed == null ? batch.getProcessingDate() : packed.getDate()));
                addMetric(metrics, "GRADE", "PACKED".equals(kind) ? kernelGrade(records) : batch.getQualityGrade().getDisplayName());
                c.addView(metrics);
            } else if (qualityOnly) {
                String quality = "RCN".equals(kind) ? "Moisture " + batch.getMoistureContent() + "%" : "WIP".equals(kind) ? "Stage " + (latest == null ? 0 : latest.getStage()) : "Kernel QC " + batch.getKernelQcVerdict();
                addText(c, quality, 14, 0xFF59544C, false);
            }
            content.addView(c, margins(-1, -2, 0, 0, 0, dp(12)));
        }
    }

    private String kernelGrade(List<StageRecordEntity> records) { return "—"; }
    private int latestStage(List<StageRecordEntity> records) { int value = 0; if (records != null) for (StageRecordEntity r : records) value = Math.max(value, r.getStage()); return value; }
    private String stageName(int n) { String[] names={"","Intake / storage","Calibration","Steaming / roasting","Shelling / cutting","Borma drying","Humidification","Peeling","Grading / colour sorting","Packing / metal detection"};return n>=0&&n<names.length?names[n]:"Processing"; }
    private String number(double n) { return NumberFormat.getIntegerInstance(Locale.US).format(Math.round(n)); }
    private String age(long date) { long days = Math.max(0, (Calendar.getInstance().getTimeInMillis() - date) / 86400000L); return days == 0 ? "Today" : days + (days == 1 ? " day" : " days"); }
    private String date(long date) { return new java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(date); }
    private void title(String value, String detail) { LinearLayout row = new LinearLayout(requireContext()); row.setGravity(Gravity.CENTER_VERTICAL); TextView t = text(value, 17, 0xFF0E6B3C, true); row.addView(t, new LinearLayout.LayoutParams(0,-2,1)); if(detail!=null) {TextView d=text(detail,12.5f,0xFF59544C,true);d.setGravity(Gravity.END);row.addView(d);} LinearLayout.LayoutParams p=margins(-1,-2,0,dp(20),0,dp(10));content.addView(row,p); }
    private void empty(String value) { TextView t=text(value,14,0xFF777168,false);t.setPadding(dp(4),dp(4),dp(4),dp(12));content.addView(t); }
    private LinearLayout card() { LinearLayout l=new LinearLayout(requireContext());l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(16),dp(16),dp(16),dp(16));l.setBackground(round(0xFFFFFFFF,20));return l; }
    private void addMetric(LinearLayout row,String label,String value){LinearLayout c=new LinearLayout(requireContext());c.setOrientation(LinearLayout.VERTICAL);c.addView(text(label,12,0xFF59544C,true));c.addView(text(value,16,0xFF1C1B1A,true));row.addView(c,new LinearLayout.LayoutParams(0,-2,1));}
    private void pill(LinearLayout row,String label,int bg,int fg){TextView t=text(label,11,fg,true);t.setPadding(dp(9),dp(5),dp(9),dp(5));t.setBackground(round(bg,999));row.addView(t);}
    private void addText(ViewGroup group,String value,int size,int color,boolean bold){group.addView(text(value,size,color,bold),new LinearLayout.LayoutParams(-1,-2));}
    private TextView text(String value,float size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(value==null?"—":value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setPadding(0,dp(3),0,dp(3));return t;}
    private TextView text(String value,int size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(value==null?"—":value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setPadding(0,dp(3),0,dp(3));return t;}
    private GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private LinearLayout.LayoutParams margins(int w,int h,int left,int top,int right,int bottom){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h);p.setMargins(left,top,right,bottom);return p;}
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
}
