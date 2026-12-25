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
import androidx.core.content.res.ResourcesCompat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.StageRecordEntity;
import com.afrinuts.farmos.data.local.entity.SupplierEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.utils.SessionManager;
import com.afrinuts.farmos.utils.TraceabilityAutoCreator;
import com.afrinuts.farmos.utils.BatchNumberGenerator;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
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
    public interface Listener { void onInventoryLotSelected(String batchId, String kind); default void onPutawayBatchSelected(String batchId) {} }
    interface QueueStatusCallback { void onLoaded(QueueStatuses statuses); }
    static final class QueueStatuses {
        final Set<String> activeOffers = new HashSet<>();
        Map<String, Boolean> received = new HashMap<>();
        boolean offersKnown, receiptsKnown;
        long loadedAt;
        String error;
        boolean isKnown() { return offersKnown && receiptsKnown; }
    }
    private static volatile QueueStatuses lastSuccessfulQueueStatuses;
    private static final long QUEUE_STATUS_CACHE_MAX_AGE_MS = 120_000L;
    static final class RcnQueue {
        final List<QualityBatchEntity> lots;
        final Set<Long> breachedIds;
        RcnQueue(List<QualityBatchEntity> lots, Set<Long> breachedIds) { this.lots=lots; this.breachedIds=breachedIds; }
        int position(long id) { for (int i=0;i<lots.size();i++) if(lots.get(i).getId()==id)return i+1; return -1; }
        QualityBatchEntity oldestAhead(long id) { int pos=position(id); return pos>1?lots.get(0):null; }
        boolean contains(long id) { return position(id)>0; }
    }
    private LinearLayout content;
    private SessionManager session;
    private UserEntity user;
    private UserEntity.UserRole role;
    private volatile Map<Long,List<com.afrinuts.farmos.data.local.entity.WarehousePartEntity>> locationParts=Collections.emptyMap();
    private volatile List<com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity> stockBins=Collections.emptyList();
    private Set<String> displayOffers=Collections.emptySet();
    private boolean offered(QualityBatchEntity b){return displayOffers.contains(String.valueOf(b.getId()))||displayOffers.contains(b.getBatchNumber());}
    private boolean offerCheckFailed;
    private boolean tablet;
    private String selectedBatchId, selectedKind;
    private final List<TabletRowRef> tabletRows = new ArrayList<>();
    private int tabletRowsRemaining;
    private static class TabletRowRef {
        final String batchId, kind; final LinearLayout row; final View divider;
        TabletRowRef(String batchId, String kind, LinearLayout row, View divider) { this.batchId=batchId; this.kind=kind; this.row=row; this.divider=divider; }
    }

    @Nullable @Override public View onCreateView(@NonNull android.view.LayoutInflater inflater,
                                                 @Nullable ViewGroup parent, @Nullable Bundle state) {
        session = new SessionManager(requireContext());
        role = session.getUserRole();
        ScrollView scroll = new ScrollView(requireContext());
        scroll.setFillViewport(true);
        content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        tablet = getResources().getConfiguration().smallestScreenWidthDp >= 600;
        int side = tablet ? dp(10) : 0;
        content.setPadding(side, dp(tablet ? 10 : 14), side, dp(tablet ? 84 : 112));
        if (tablet) { scroll.setClipChildren(false); scroll.setClipToPadding(false); content.setClipChildren(false); content.setClipToPadding(false); }
        scroll.addView(content);
        refresh();
        return scroll;
    }

    @Override public void onResume() { super.onResume(); refresh(); }
    public void setSelectedLot(String batchId, String kind) {
        selectedBatchId = batchId; selectedKind = kind;
        for (TabletRowRef ref : tabletRows) applyTabletSelection(ref);
    }
    public void refresh() {
        if (!isAdded() || content == null) return;
        long farmId = 1;
        String uid = session.getUserUid();
        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(requireContext().getApplicationContext());
            UserEntity loadedUser = db.userDao().getUserByUid(uid);
            long fid = loadedUser == null ? farmId : loadedUser.getFarmId();
            if (loadedUser != null) user = loadedUser;
            new TraceabilityAutoCreator(requireContext().getApplicationContext(), fid).createMissingTraceabilitiesNow();
            List<QualityBatchEntity> batches = db.qualityBatchDao().getActiveBatchesByFarmId(fid);
            Map<Long,List<com.afrinuts.farmos.data.local.entity.WarehousePartEntity>> loadedParts=new HashMap<>();
            for(com.afrinuts.farmos.data.local.entity.WarehousePartEntity part:db.warehouseDao().parts(fid))
                loadedParts.computeIfAbsent(part.batchId,k->new ArrayList<>()).add(part);
            locationParts=loadedParts;
            stockBins=db.warehouseDao().locations(fid);
            List<com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity> stockMoves=db.warehouseDao().moves(fid);
            List<StageRecordEntity> allStages = db.stageRecordDao().getAll();
            Map<String, List<StageRecordEntity>> stages = new HashMap<>();
            for (StageRecordEntity record : allStages) stages.computeIfAbsent(record.getBatchId(), k -> new ArrayList<>()).add(record);
            Map<Long, SupplierEntity> suppliers = new HashMap<>();
            for (QualityBatchEntity batch : batches) if (batch.getSupplierId() != null) {
                SupplierEntity supplier = db.supplierDao().getSupplierById(batch.getSupplierId());
                if (supplier != null) suppliers.put(batch.getSupplierId(), supplier);
            }
            Set<Long> revenueIds = new HashSet<>(), traceIds = new HashSet<>(), exportedIds = new HashSet<>();
            for (QualityBatchEntity batch : batches) {
                if (!db.revenueDao().getRevenuesByBatchId(batch.getId()).isEmpty()) revenueIds.add(batch.getId());
                com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity trace = db.batchTraceabilityDao().getByQualityBatchId(batch.getId());
                if (trace != null) traceIds.add(batch.getId());
                if(WarehouseLocationDisplay.dispatched(batch.getId(),stockMoves))exportedIds.add(batch.getId());
                List<StageRecordEntity> records=stages.get(String.valueOf(batch.getId()));
                if(records!=null)records.sort(Comparator.comparingInt(StageRecordEntity::getStage).thenComparingLong(StageRecordEntity::getDate));
            }
            QueueStatusCallback renderStatuses = statuses -> {
                android.app.Activity activity=getActivity();
                if(activity==null)return;
                activity.runOnUiThread(()->{
                if (statuses.isKnown()) cacheQueueStatuses(statuses);
                if (!isAdded() || content == null) return;
                offerCheckFailed = !statuses.isKnown();
                displayOffers=new HashSet<>(statuses.activeOffers);
                RcnQueue queue = buildRcnQueue(batches, stages, revenueIds, traceIds, exportedIds,
                        statuses.activeOffers, statuses.received);
                // Offered raw lots remain visible in inventory while excluded from the processing FIFO.
                for(QualityBatchEntity b:batches)if(!disposedRecords(stages.get(String.valueOf(b.getId())))&&b.isRcn()&&!exportedIds.contains(b.getId())
                        &&stages.getOrDefault(String.valueOf(b.getId()),Collections.emptyList()).isEmpty()
                        &&offered(b)&&!queue.contains(b.getId())
                        &&!Boolean.TRUE.equals(statuses.received.get(b.getBatchNumber())))queue.lots.add(b);
                List<QualityBatchEntity> wip = new ArrayList<>(), packed = new ArrayList<>(), held = new ArrayList<>();
                for (QualityBatchEntity batch : batches) {
                    if (exportedIds.contains(batch.getId()) || disposedRecords(stages.get(String.valueOf(batch.getId()))) || Boolean.TRUE.equals(statuses.received.get(batch.getBatchNumber()))) continue;
                    List<StageRecordEntity> records=stages.getOrDefault(String.valueOf(batch.getId()),new ArrayList<>());
                    if(records.stream().anyMatch(s->s.getStage()==9)) {
                        if ("FAIL".equalsIgnoreCase(batch.getKernelQcVerdict())) held.add(batch);
                        else packed.add(batch);
                    }
                    else if(!records.isEmpty())wip.add(batch);
                }
                wip.sort(Comparator.comparingLong(QualityBatchEntity::getProcessingDate)
                        .thenComparing(b -> b.getBatchNumber() == null ? "" : b.getBatchNumber())
                        .thenComparingLong(QualityBatchEntity::getId));
                packed.sort(Comparator.comparingLong(b -> stages.get(String.valueOf(b.getId())).stream()
                        .filter(s -> s.getStage() == 9).mapToLong(StageRecordEntity::getDate).min().orElse(Long.MAX_VALUE)));
                held.sort(Comparator.comparingLong(b -> stages.get(String.valueOf(b.getId())).stream()
                        .filter(s -> s.getStage() == 9).mapToLong(StageRecordEntity::getDate).min().orElse(Long.MAX_VALUE)));
                if (!statuses.isKnown()) queue = new RcnQueue(new ArrayList<>(), new HashSet<>());
                render(queue.lots, wip, packed, held, stages, suppliers, queue.breachedIds);
                });
            };
            if (role == UserEntity.UserRole.QC_OFFICER || role == UserEntity.UserRole.OPERATOR
                    || role == UserEntity.UserRole.FORKLIFT_OPERATOR || new com.afrinuts.farmos.utils.SessionManager(requireContext()).isNdcSupervisor()) {
                QueueStatuses local = new QueueStatuses();
                local.offersKnown = true;
                local.receiptsKnown = true;
                renderStatuses.onLoaded(local);
            } else loadQueueStatuses(renderStatuses);
        }).start();
    }

    static void loadQueueStatuses(QueueStatusCallback callback) {
        QueueStatuses result = new QueueStatuses();
        new PortalApiClient().processingQueueStatus(new PortalApiClient.ProcessingQueueCallback() {
            @Override public void onSuccess(Set<String> active, Map<String, Boolean> received) {
                result.activeOffers.addAll(active);
                result.received.putAll(received);
                result.offersKnown = true;
                result.receiptsKnown = true;
                callback.onLoaded(result);
            }
            @Override public void onError(String message) {
                result.error = message;
                callback.onLoaded(result);
            }
        });
    }

    static void cacheQueueStatuses(QueueStatuses statuses) {
        if (statuses == null || !statuses.isKnown()) return;
        QueueStatuses cached = new QueueStatuses();
        cached.activeOffers.addAll(statuses.activeOffers);
        cached.received = new HashMap<>(statuses.received);
        cached.offersKnown = true;
        cached.receiptsKnown = true;
        cached.loadedAt = System.currentTimeMillis();
        lastSuccessfulQueueStatuses = cached;
    }

    static QueueStatuses getCachedQueueStatuses() {
        QueueStatuses cached = lastSuccessfulQueueStatuses;
        if (cached == null || !cached.isKnown()
                || System.currentTimeMillis() - cached.loadedAt > QUEUE_STATUS_CACHE_MAX_AGE_MS) return null;
        QueueStatuses copy = new QueueStatuses();
        copy.activeOffers.addAll(cached.activeOffers);
        copy.received = new HashMap<>(cached.received);
        copy.offersKnown = true;
        copy.receiptsKnown = true;
        copy.loadedAt = cached.loadedAt;
        return copy;
    }

    private static void loadReceiptStatuses(QueueStatuses result, QueueStatusCallback callback) {
        new PortalApiClient().listBatchReceiptStatus(new PortalApiClient.BatchAvailabilityCallback() {
            @Override public void onSuccess(Map<String, Boolean> map) { result.received = map == null ? new HashMap<>() : map; result.receiptsKnown = true; callback.onLoaded(result); }
            @Override public void onError(String message) { result.received = new HashMap<>(); result.receiptsKnown = false; callback.onLoaded(result); }
        });
    }

    private static boolean isActiveOffer(String status) {
        if (status == null) return true;
        String s = status.trim().toUpperCase(Locale.ROOT);
        return !s.equals("REJECTED") && !s.equals("CANCELLED") && !s.equals("CANCELED") && !s.equals("EXPIRED");
    }

    static RcnQueue buildRcnQueue(List<QualityBatchEntity> batches, Map<String, List<StageRecordEntity>> stageMap,
                                  Set<Long> revenueIds, Set<Long> traceIds, Set<Long> exportedIds,
                                  Set<String> activeOffers, Map<String, Boolean> received) {
        List<QualityBatchEntity> queue = new ArrayList<>();
        Comparator<QualityBatchEntity> order = Comparator.comparingLong(QualityBatchEntity::getProcessingDate)
                .thenComparing(b -> b.getBatchNumber() == null ? "" : b.getBatchNumber())
                .thenComparingLong(QualityBatchEntity::getId);
        for (QualityBatchEntity batch : batches) {
            String batchId=String.valueOf(batch.getId());
            List<StageRecordEntity> records=stageMap.getOrDefault(batchId,new ArrayList<>());
            boolean active=activeOffers.contains(batchId)||activeOffers.contains(batch.getBatchNumber());
            if (batch.isRcn() && batch.isSaleable() && traceIds.contains(batch.getId())
                    && !exportedIds.contains(batch.getId()) && records.isEmpty()
                    && !revenueIds.contains(batch.getId()) && !Boolean.TRUE.equals(received.get(batch.getBatchNumber()))
                    && !active) queue.add(batch);
        }
        queue.sort(order);
        Set<Long> breached = new HashSet<>();
        for (QualityBatchEntity candidate : queue) for (QualityBatchEntity advanced : batches) {
            if (!stageMap.getOrDefault(String.valueOf(advanced.getId()),new ArrayList<>()).isEmpty()
                    && order.compare(advanced,candidate)>0) { breached.add(candidate.getId()); break; }
        }
        return new RcnQueue(queue,breached);
    }

    private void render(List<QualityBatchEntity> raw, List<QualityBatchEntity> wip, List<QualityBatchEntity> packed, List<QualityBatchEntity> held,
                        Map<String, List<StageRecordEntity>> stages, Map<Long, SupplierEntity> suppliers, Set<Long> breachedIds) {
        content.removeAllViews();
        boolean operator = role == UserEntity.UserRole.OPERATOR;
        boolean qc = role == UserEntity.UserRole.QC_OFFICER;
        boolean compliance = role == UserEntity.UserRole.COMPLIANCE_OFFICER;
        if (operator) {
            boolean all = com.afrinuts.farmos.utils.PlantAssignment.stages(user).isEmpty();
            if (!tablet) title(all ? "Showing your line" : "Showing your stages", null);
            else tabletGroupTitle(all ? "SHOWING YOUR LINE" : "SHOWING YOUR STAGES");
            if (user == null) { if (tablet) tabletEmpty("Operator assignment unavailable."); else empty("Operator assignment unavailable."); return; }
            wip.removeIf(b -> !com.afrinuts.farmos.utils.PlantAssignment.allows(user, latestStage(stages.get(String.valueOf(b.getId()))) + 1));
        }
        if (tablet) {
            if (offerCheckFailed && !operator) tabletOfferWarning();
            tabletRows.clear();
            tabletRowsRemaining = operator ? wip.size() : (offerCheckFailed ? 0 : raw.size()) + wip.size() + packed.size() + held.size();
            if (!operator && !offerCheckFailed) renderTabletSection("RCN", raw, stages, suppliers, compliance, qc, breachedIds);
            renderTabletSection("WIP", wip, stages, suppliers, compliance, qc, breachedIds);
            if (!operator) renderTabletSection("PACKED", packed, stages, suppliers, compliance, qc, breachedIds);
            if (!operator) renderTabletSection("HELD", held, stages, suppliers, compliance, qc, breachedIds);
            return;
        }
        if (offerCheckFailed && !operator) {
            View warning = card(); warning.setBackground(round(0xFFF7ECCE, 20));
            addText((ViewGroup) warning, "Could not check sale offers, so RCN inventory is hidden. Reconnect and reopen Inventory.", 15, 0xFF6B4D14, true);
            content.addView(warning, margins(-1, -2, 0, 0, 0, 0));
        }
        if (!offerCheckFailed && !operator && !qc) renderFifo(raw, breachedIds);
        if (!operator && !offerCheckFailed) renderSection("RCN", raw, stages, suppliers, "RCN", compliance, qc, breachedIds);
        renderSection("Work-in-progress", wip, stages, suppliers, "WIP", compliance, qc, breachedIds);
        if (!operator) renderSection("Finished kernels", packed, stages, suppliers, "PACKED", compliance, qc, breachedIds);
        if (!operator) renderSection("Held — quality investigation", held, stages, suppliers, "HELD", compliance, qc, breachedIds);
    }

    private void renderFifo(List<QualityBatchEntity> raw, Set<Long> breachedIds) {
        List<QualityBatchEntity> breached = new ArrayList<>();
        for (QualityBatchEntity candidate : raw) if (breachedIds.contains(candidate.getId())) breached.add(candidate);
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
            TextView detail = text("Breach: " + com.afrinuts.farmos.utils.LotDisplay.shortId(first.getBatchNumber(),WarehouseProgramme.of(first)) + " is still in store while newer lots reached the line.", 14, 0xFF3D3A35, false);
            detail.setIncludeFontPadding(false);
            LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2); detailParams.topMargin = dp(3); box.addView(detail, detailParams);
        }
        content.addView(box, margins(-1, -2, 0, 0, 0, 0));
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
            empty("RCN".equals(kind) ? "No raw cashew in store" : "WIP".equals(kind) ? "Nothing in process" : "HELD".equals(kind) ? "No held kernels" : "No ready kernels in store");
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
            TextView lot = text(com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),WarehouseProgramme.of(batch)), 16, 0xFF1C1B1A, true); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1); lp.leftMargin = dp(8); head.addView(lot, lp);
            boolean breached = !qualityOnly && "RCN".equals(kind) && breachedIds.contains(batch.getId());
            boolean fifoOverride = "WIP".equals(kind) && hasFifoOverride(records);
            String badge = breached ? "FIFO BREACH" : fifoOverride ? "FIFO OVERRIDE" : "RCN".equals(kind) ? (offered(batch)?"SALE OFFERED":BatchGradeDisplay.quality(batch).toUpperCase(Locale.ROOT))
                    : "WIP".equals(kind) ? "Stage " + (latest == null ? 0 : latest.getStage()) : "HELD".equals(kind) ? (isDisposed(packed) ? "DISPOSED" : "HELD — FAIL") : offered(batch)?"SALE OFFERED":"PACKED";
            pill(head, badge, breached || "HELD".equals(kind) ? 0xFFF8E4DD : fifoOverride || "PACKED".equals(kind) ? 0xFFF3EAD8 : 0xFFE3F0E7, breached || "HELD".equals(kind) ? 0xFFB3402A : fifoOverride || "PACKED".equals(kind) ? 0xFF7A5F22 : 0xFF0A5530);
            c.addView(head);
            SupplierEntity supplier = batch.getSupplierId() == null ? null : suppliers.get(batch.getSupplierId());
            String source = supplier == null ? "—" : supplier.getName() + (supplier.getRegion() == null || supplier.getRegion().isEmpty() ? "" : " · " + supplier.getRegion());
            if ("WIP".equals(kind)) source = latest == null ? "—" : latest.getMachine() + " · Stage " + latest.getStage() + " of 9 — " + stageName(latest.getStage());
            if ("PACKED".equals(kind) || "HELD".equals(kind)) source += " · packed " + date(packed == null ? batch.getProcessingDate() : packed.getDate());
            TextView sourceLine = text(source, 14, 0xFF59544C, false); LinearLayout.LayoutParams sourceParams = new LinearLayout.LayoutParams(-1, -2); sourceParams.topMargin = dp(6); c.addView(sourceLine, sourceParams);
            String code=WarehouseLocationDisplay.stockLocation(batch,locationParts.get(batch.getId()),stockBins,"PACKED".equals(kind)||"HELD".equals(kind),false);String locationLabel=code==null?("WIP".equals(kind)&&latest!=null&&latest.getStage()>=1&&latest.getStage()<=8?"Calibration infeed · in process":"No location · Putaway"):"Location · "+code;
            TextView locationLine=text(locationLabel,12,0xFF0E6B3C,true);locationLine.setPadding(0,dp(4),0,dp(2));c.addView(locationLine,new LinearLayout.LayoutParams(-1,-2));
            if(locationLabel.startsWith("No location")&&(role==UserEntity.UserRole.FORKLIFT_OPERATOR||role==UserEntity.UserRole.OPERATOR||new com.afrinuts.farmos.utils.SessionManager(requireContext()).isNdcSupervisor()||role==UserEntity.UserRole.MANAGER||role==UserEntity.UserRole.CEO||role==UserEntity.UserRole.OWNER))locationLine.setOnClickListener(v->{if(getActivity() instanceof Listener)((Listener)getActivity()).onPutawayBatchSelected(String.valueOf(batch.getId()));});
            if (!qualityOnly && !compliance) {
                View divider = new View(requireContext()); divider.setBackgroundColor(0xFFECE2D0); LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, dp(1)); dividerParams.topMargin=dp(12); c.addView(divider,dividerParams);
                LinearLayout metrics = new LinearLayout(requireContext()); metrics.setPadding(0, dp(12), 0, 0);
                addMetric(metrics, "WEIGHT", number(packed == null ? latest == null ? batch.getWeightKg() : latest.getOutputWeightKg() : packed.getOutputWeightKg()) + " kg");
                addMetric(metrics, "AGE", age(packed == null ? batch.getProcessingDate() : packed.getDate()));
                addMetric(metrics, "GRADE", "PACKED".equals(kind)||"HELD".equals(kind) ? kernelGrade(records) : BatchGradeDisplay.quality(batch));
                c.addView(metrics);
            } else if (qualityOnly) {
                String quality = "RCN".equals(kind) ? "Moisture " + batch.getMoistureContent() + "%" : "WIP".equals(kind) ? "Stage " + (latest == null ? 0 : latest.getStage()) : "Kernel QC " + batch.getKernelQcVerdict();
                addText(c, quality, 14, 0xFF59544C, false);
            }
            content.addView(c, margins(-1, -2, 0, 0, 0, dp(12)));
        }
    }


    private void tabletOfferWarning() {
        TextView warning = tabletText("Could not check sale offers, so RCN inventory is hidden. Reconnect and reopen Inventory.", 13, 0xFF5C430E, true, com.afrinuts.farmos.R.font.manrope_bold);
        warning.setBackground(round(0xFFF6ECD2, 14)); warning.setPadding(dp(13), dp(11), dp(13), dp(11));
        content.addView(warning, margins(-1, -2, 0, 0, 0, dp(16)));
    }

    private void renderTabletSection(String kind, List<QualityBatchEntity> rows, Map<String, List<StageRecordEntity>> stages,
                                     Map<Long, SupplierEntity> suppliers, boolean compliance, boolean qualityOnly, Set<Long> breachedIds) {
        String heading = "RCN".equals(kind) ? "RCN — OLDEST FIRST" : "WIP".equals(kind) ? "WORK-IN-PROGRESS" : "HELD".equals(kind) ? "HELD — QUALITY INVESTIGATION" : "FINISHED KERNELS — READY · OLDEST FIRST";
        tabletGroupTitle(heading);
        if (rows.isEmpty()) {
            tabletEmpty("RCN".equals(kind) ? "No raw cashew in store" : "WIP".equals(kind) ? "Nothing in process" : "HELD".equals(kind) ? "No held kernels" : "No ready kernels in store");
            return;
        }
        for (int i=0;i<rows.size();i++) {
            QualityBatchEntity batch=rows.get(i);
            List<StageRecordEntity> records=stages.getOrDefault(String.valueOf(batch.getId()),new ArrayList<>());
            StageRecordEntity latest=records.isEmpty()?null:records.get(records.size()-1);
            StageRecordEntity packed=records.stream().filter(r->r.getStage()==9).findFirst().orElse(null);
            SupplierEntity supplier=batch.getSupplierId()==null?null:suppliers.get(batch.getSupplierId());
            String supplierRegion=supplier==null?"—":supplier.getName()+(supplier.getRegion()==null||supplier.getRegion().trim().isEmpty()?"":" · "+supplier.getRegion());
            boolean breach=!qualityOnly&&"RCN".equals(kind)&&breachedIds.contains(batch.getId());
            String tag, meta, side="";
            if ("RCN".equals(kind)) {
                tag=breach?"FIFO BREACH":offered(batch)?"SALE OFFERED":BatchGradeDisplay.quality(batch).toUpperCase(Locale.ROOT);
                meta=(qualityOnly||compliance)?supplierRegion:supplierRegion+" · "+age(batch.getProcessingDate()).toLowerCase(Locale.ROOT);
                if(!qualityOnly&&!compliance) side=number(batch.getWeightKg())+" kg"+(breach?" · "+BatchGradeDisplay.quality(batch):"");
                else if(qualityOnly) side="Moisture "+batch.getMoistureContent()+"%";
            } else if ("WIP".equals(kind)) {
                int stage=latest==null?0:latest.getStage(); String machine=latest==null?"":latest.getMachine();
                if(machine==null||machine.trim().isEmpty()) machine=stageName(stage);
                meta=machine+" · Stage "+stage+" of 9"+((qualityOnly||compliance)?"":" · "+age(batch.getProcessingDate()).toLowerCase(Locale.ROOT));
                tag=hasFifoOverride(records)?"FIFO OVERRIDE":tabletStageShort(stage);
                if(!qualityOnly&&!compliance) side=number(latest==null?batch.getWeightKg():latest.getOutputWeightKg())+" kg · "+BatchGradeDisplay.quality(batch);
                else if(qualityOnly) side="Stage "+stage+" of 9";
            } else {
                tag=tabletMainGrade(records);
                long packDate=packed==null?batch.getProcessingDate():packed.getDate();
                String packedAge=age(packDate);
                String packedMeta="Today".equals(packedAge)?"packed today":packedAge+" since packing";
                meta=(qualityOnly||compliance)?supplierRegion:supplierRegion+" · "+packedMeta;
                if ("HELD".equals(kind)) tag=isDisposed(packed)?"DISPOSED":"HELD — FAIL";
                else if(offered(batch))tag="SALE OFFERED";
                if(!qualityOnly&&!compliance) side=number(packed==null?batch.getWeightKg():packed.getOutputWeightKg())+" kg";
                else if(qualityOnly) { String verdict=batch.getKernelQcVerdict(); side="Kernel QC "+(verdict==null||verdict.trim().isEmpty()?"Not yet tested":verdict); }
            }
            String title;
            if(qualityOnly||compliance||"WIP".equals(kind)) title=com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),WarehouseProgramme.of(batch));
            else title=(i+1)+" · "+com.afrinuts.farmos.utils.LotDisplay.shortId(batch.getBatchNumber(),WarehouseProgramme.of(batch));
            if(qualityOnly&&"WIP".equals(kind)) meta=(latest==null||latest.getMachine()==null||latest.getMachine().trim().isEmpty()?stageName(latest==null?0:latest.getStage()):latest.getMachine())+" · Stage "+(latest==null?0:latest.getStage())+" of 9";
            if(qualityOnly&&"RCN".equals(kind)||qualityOnly&&"PACKED".equals(kind)) meta=supplierRegion;
            int tagBg=breach||"HELD".equals(kind)?0xFFF8E4DD:("PACKED".equals(kind)||tag.startsWith("FIFO OVERRIDE")||"RCN".equals(kind)&&"STANDARD".equals(tag)?0xFFF3EAD8:0xFFE3F0E7);
            int tagFg=breach||"HELD".equals(kind)?0xFFB3402A:(tagBg==0xFFF3EAD8?0xFF7A5F22:0xFF0A5530);
            boolean last=tabletRowsRemaining<=1; tabletRowsRemaining--;
            addTabletRow(batch,kind,title,meta,tag,tagBg,tagFg,side,last);
        }
    }

    private void addTabletRow(QualityBatchEntity batch,String kind,String title,String meta,String tag,int tagBg,int tagFg,String side,boolean last) {
        LinearLayout row=new LinearLayout(requireContext()); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(4),dp(16),dp(4),dp(16)); row.setClickable(true); row.setFocusable(true); row.setContentDescription(batch.getBatchNumber());
        LinearLayout left=new LinearLayout(requireContext()); left.setOrientation(LinearLayout.VERTICAL); left.setMinimumWidth(0);
        TextView name=tabletText(title,15,0xFF1C1B1A,true); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); name.setLineHeight(dp(22)); name.setContentDescription(batch.getBatchNumber()); left.addView(name,new LinearLayout.LayoutParams(-1,-2));
        TextView detail=tabletText(meta,12.5f,0xFF59544C,false); detail.setSingleLine(true); detail.setEllipsize(android.text.TextUtils.TruncateAt.END); detail.setLineHeight(dp(18)); LinearLayout.LayoutParams dpms=new LinearLayout.LayoutParams(-1,-2); dpms.topMargin=dp(4); left.addView(detail,dpms);
        String code=WarehouseLocationDisplay.stockLocation(batch,locationParts.get(batch.getId()),stockBins,"PACKED".equals(kind)||"HELD".equals(kind),false);String locationText=code==null?("WIP".equals(kind)?"Calibration infeed · in process":"No location · Putaway"):"Location · "+code;TextView loc=tabletText(locationText,11,0xFF0E6B3C,true);left.addView(loc,new LinearLayout.LayoutParams(-1,-2));if(locationText.startsWith("No location")&&(role==UserEntity.UserRole.FORKLIFT_OPERATOR||role==UserEntity.UserRole.OPERATOR||new com.afrinuts.farmos.utils.SessionManager(requireContext()).isNdcSupervisor()||role==UserEntity.UserRole.MANAGER||role==UserEntity.UserRole.CEO||role==UserEntity.UserRole.OWNER))loc.setOnClickListener(v->{if(getActivity() instanceof Listener)((Listener)getActivity()).onPutawayBatchSelected(String.valueOf(batch.getId()));});
        row.addView(left,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout right=new LinearLayout(requireContext()); right.setOrientation(LinearLayout.VERTICAL); right.setGravity(Gravity.END|Gravity.CENTER_VERTICAL); LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-2,-2);rp.leftMargin=dp(14);row.addView(right,rp);
        TextView badge=tabletText(tag,10.5f,tagFg,true); badge.setLetterSpacing(.04f); badge.setPadding(dp(9),dp(3),dp(9),dp(3)); badge.setGravity(Gravity.CENTER); badge.setBackground(round(tagBg,999)); LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);bp.topMargin=dp(4);right.addView(badge,bp);
        if(side!=null&&!side.isEmpty()){TextView extra=tabletText(side,11.5f,0xFF59544C,true,com.afrinuts.farmos.R.font.manrope_bold); extra.setSingleLine(true);extra.setEllipsize(android.text.TextUtils.TruncateAt.END);extra.setGravity(Gravity.END);extra.setLineHeight(dp(16));LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(-2,-2);ep.topMargin=dp(6);right.addView(extra,ep);}
        View divider=new View(requireContext()); divider.setBackgroundColor(0xFFE9E1CF); LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));
        LinearLayout.LayoutParams rowLp=margins(-1,-2,0,0,0,0);
        content.addView(row,rowLp); if(!last) content.addView(divider,lp);
        TabletRowRef ref=new TabletRowRef(String.valueOf(batch.getId()),kind,row,last?null:divider);tabletRows.add(ref);
        applyTabletSelection(ref);
        row.setOnClickListener(v->{setSelectedLot(ref.batchId,ref.kind);if(getActivity() instanceof Listener)((Listener)getActivity()).onInventoryLotSelected(ref.batchId,ref.kind);});
    }

    private void applyTabletSelection(TabletRowRef ref) {
        boolean selected=ref.batchId.equals(selectedBatchId)&&ref.kind.equals(selectedKind);
        ref.row.setSelected(selected); ref.row.setPadding(selected?dp(10):dp(4),dp(16),selected?dp(10):dp(4),dp(16));
        LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)ref.row.getLayoutParams(); if(p!=null){p.setMargins(selected?-dp(10):0,0,selected?-dp(10):0,0);ref.row.setLayoutParams(p);}
        ref.row.setBackground(selected?round(0xFFE3F0E7,16):null);
        if(ref.divider!=null)ref.divider.setBackgroundColor(selected?0x00000000:0xFFE9E1CF);
    }

    private void tabletGroupTitle(String value) {
        TextView t=tabletText(value,12,0xFF0E6B3C,true);t.setLetterSpacing(.06f);
        LinearLayout.LayoutParams p=margins(-1,-2,dp(2),content.getChildCount()==0?0:dp(18),dp(2),dp(4));content.addView(t,p);
    }
    private void tabletEmpty(String value) {TextView t=tabletText(value,12.5f,0xFF777168,false);t.setPadding(dp(4),dp(12),dp(4),dp(12));content.addView(t);}
    private TextView tabletText(String value,float size,int color,boolean bold){return tabletText(value,size,color,bold,bold?com.afrinuts.farmos.R.font.manrope_extrabold:com.afrinuts.farmos.R.font.manrope_semibold);}
    private TextView tabletText(String value,float size,int color,boolean bold,int fontRes){TextView t=new TextView(requireContext());t.setText(value==null?"—":value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(ResourcesCompat.getFont(requireContext(),fontRes));t.setIncludeFontPadding(false);return t;}
    private String tabletStageShort(int n){String[] names={"","INTAKE","CALIBRATION","STEAMING","SHELLING","BORMA DRYING","HUMIDIFICATION","PEELING","GRADING","PACKING"};return n>0&&n<names.length?names[n]:"PROCESSING";}
    private String tabletMainGrade(List<StageRecordEntity> records){
        return BatchGradeDisplay.mainKernelGrade(records).toUpperCase(Locale.ROOT);
    }

    private String kernelGrade(List<StageRecordEntity> records) { return BatchGradeDisplay.mainKernelGrade(records); }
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
    private boolean hasFifoOverride(StageRecordEntity stage){if(stage==null||stage.getFifoOverrideJson()==null||stage.getFifoOverrideJson().trim().isEmpty()||"{}".equals(stage.getFifoOverrideJson().trim()))return false;try{return JsonParser.parseString(stage.getFifoOverrideJson()).isJsonObject()&&JsonParser.parseString(stage.getFifoOverrideJson()).getAsJsonObject().has("reason");}catch(Exception ignored){return false;}}
    private boolean hasFifoOverride(List<StageRecordEntity> records){if(records==null)return false;for(StageRecordEntity stage:records)if(hasFifoOverride(stage))return true;return false;}
    private static boolean disposedRecords(List<StageRecordEntity> records){
        if(records!=null)for(StageRecordEntity stage:records)if(DisposalExits.disposal(stage)!=null)return true;
        return false;
    }
    private boolean isDisposed(StageRecordEntity stage){if(stage==null)return false;try{com.google.gson.JsonArray events=JsonParser.parseString(stage.getCorrectionsJson()).getAsJsonArray();for(int i=0;i<events.size();i++){JsonObject event=events.get(i).getAsJsonObject();if(event.has("event")&&"DISPOSED".equals(event.get("event").getAsString()))return true;}}catch(Exception ignored){}return false;}
    private void addText(ViewGroup group,String value,int size,int color,boolean bold){group.addView(text(value,size,color,bold),new LinearLayout.LayoutParams(-1,-2));}
    private TextView text(String value,float size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(value==null?"—":value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setPadding(0,dp(3),0,dp(3));return t;}
    private TextView text(String value,int size,int color,boolean bold){TextView t=new TextView(requireContext());t.setText(value==null?"—":value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setPadding(0,dp(3),0,dp(3));return t;}
    private GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private LinearLayout.LayoutParams margins(int w,int h,int left,int top,int right,int bottom){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h);p.setMargins(left,top,right,bottom);return p;}
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
}
