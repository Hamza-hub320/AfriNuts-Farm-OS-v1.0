package com.afrinuts.farmos.ui.plant;

import android.content.Context;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.*;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.*;

/** Physical removal of disposed pallets. The disposal audit remains the authority. */
public final class DisposalExits {
    static JsonObject disposal(StageRecordEntity stage) {
        if (stage == null || stage.getStage() != 9) return null;
        try {
            JsonArray events = JsonParser.parseString(stage.getCorrectionsJson()).getAsJsonArray();
            for (int i = events.size() - 1; i >= 0; i--) {
                if (!events.get(i).isJsonObject()) continue;
                JsonObject event = events.get(i).getAsJsonObject();
                if (event.has("event") && "DISPOSED".equals(event.get("event").getAsString())) return event;
            }
        } catch (RuntimeException ignored) { }
        return null;
    }

    static List<WarehouseLocationEntity> heldBins(List<WarehouseLocationEntity> locations, long batch) {
        List<WarehouseLocationEntity> bins = new ArrayList<>();
        for (WarehouseLocationEntity bin : locations)
            if ("HELD".equals(bin.getZone()) && Objects.equals(bin.getCurrentBatchId(), batch)) bins.add(bin);
        bins.sort(Comparator.comparing(WarehouseLocationEntity::getCode));
        return bins;
    }

    private static final String PENDING = "Disposal pending · ";

    static boolean pending(WarehousePartEntity part) {
        return part != null && part.reason != null && part.reason.startsWith(PENDING);
    }

    /** Publish only the operational instruction to warehouse-visible part records.
     * The quality audit and its financial details remain in the stage record. */
    static void prepare(Context context, long farm, SessionManager session) {
        if (!AccessMap.canUseFab("WAREHOUSE_CONFIRM", session.getUserRole(), session.getBusinessRoles())) return;
        AppDatabase db = AppDatabase.getInstance(context);
        boolean[] changed = {false};
        db.runInTransaction(() -> {
            List<WarehouseLocationEntity> locations = db.warehouseDao().locations(farm);
            Set<Long> ids = new HashSet<>();
            for (WarehouseLocationEntity bin : locations)
                if ("HELD".equals(bin.getZone()) && bin.getCurrentBatchId() != null) ids.add(bin.getCurrentBatchId());
            for (Long id : ids) {
                JsonObject event = null;
                StageRecordEntity packed = null;
                for (StageRecordEntity stage : db.stageRecordDao().getByBatchId(String.valueOf(id))) {
                    JsonObject candidate = disposal(stage);
                    if (candidate != null) { event = candidate; packed = stage; }
                }
                if (event == null) continue;
                String method = event.has("method") ? event.get("method").getAsString() : "Disposal";
                List<WarehouseLocationEntity> bins = heldBins(locations, id);
                List<WarehousePartEntity> parts = db.warehouseDao().batchParts(farm, id);
                for (int i = 0; i < bins.size(); i++) {
                    String code = bins.get(i).getCode();
                    if (exited(db, farm, id, code)) continue;
                    WarehousePartEntity part = null;
                    for (WarehousePartEntity p : parts) if (code.equals(p.code)) part = p;
                    if (pending(part)) continue;
                    if (part == null) {
                        // Do not replace a conflicting reservation belonging to another batch.
                        boolean conflict = false;
                        for (WarehousePartEntity other : db.warehouseDao().parts(farm))
                            if (code.equals(other.code) && other.batchId != id) conflict = true;
                        if (conflict) continue;
                        // Legacy single-bin records have no part. Do not guess quantities
                        // for an untracked multi-bin lot.
                        int cartons = bins.size() == 1 && packed != null ? WarehouseConsolidation.cartons(packed) : 0;
                        double kg = bins.size() == 1 && packed != null ? packed.getOutputWeightKg() : 0;
                        part = new WarehousePartEntity(UUID.randomUUID().toString(), farm, id, code, i+1,
                                bins.size(), cartons, kg, true, System.currentTimeMillis(), session.getUserName(),
                                WarehouseFragment.currentShift(db, db.qualityBatchDao().getBatchById(id)),
                                code, PENDING + method, 0, null, null);
                        db.warehouseDao().insertPart(part);
                    } else {
                        part.reason = PENDING + method;
                        db.warehouseDao().putPart(part);
                    }
                    queue(db, farm, "warehouse_parts", part.id, SyncEntity.SyncAction.UPDATE);
                    changed[0] = true;
                }
            }
        });
        if (changed[0]) SyncManager.getInstance(context).triggerAutoSync();
    }

    public static boolean isDisposed(AppDatabase db, long batch) {
        for (StageRecordEntity stage : db.stageRecordDao().getByBatchId(String.valueOf(batch)))
            if (disposal(stage) != null) return true;
        QualityBatchEntity b = db.qualityBatchDao().getBatchById(batch);
        if (b == null) return false;
        for (WarehousePartEntity part : db.warehouseDao().batchParts(b.getFarmId(), batch))
            if (pending(part)) return true;
        for (WarehouseMoveEntity move : db.warehouseDao().moves(b.getFarmId()))
            if (move.getBatchId() == batch && move.getReason() != null
                    && move.getReason().startsWith("Disposal exit")) return true;
        return false;
    }

    private static boolean exited(AppDatabase db, long farm, long batch, String code) {
        for (WarehouseMoveEntity move : db.warehouseDao().moves(farm))
            if (move.getBatchId() == batch && code.equals(move.getFromCode()) && move.getToCode() == null
                    && move.getReason() != null && move.getReason().startsWith("Disposal exit")) return true;
        return false;
    }

    private static void queue(AppDatabase db, long farm, String type, String id, SyncEntity.SyncAction action) {
        db.syncDao().insert(new SyncEntity(type, id, String.valueOf(farm), action));
    }

    static void confirm(Context context, long farm, long batch, String code, SessionManager session,String override) {
        if(!WarehouseSupervisorOverride.valid(session,override))
            throw new IllegalStateException("Supervisor reason required.");
        if (!AccessMap.canUseFab("WAREHOUSE_CONFIRM", session.getUserRole(), session.getBusinessRoles()))
            throw new IllegalStateException("Warehouse confirmation required.");
        AppDatabase db = AppDatabase.getInstance(context);
        db.runInTransaction(() -> {
            QualityBatchEntity b = db.qualityBatchDao().getBatchById(batch);
            WarehouseLocationEntity bin = db.warehouseDao().location(code);
            if (b == null || b.getFarmId() != farm || bin == null || bin.getFarmId() != farm
                    || !"HELD".equals(bin.getZone()) || !Objects.equals(bin.getCurrentBatchId(), batch))
                throw new IllegalStateException("Bins changed. Refresh and retry.");
            if (exited(db, farm, batch, code)) throw new IllegalStateException("Bins changed. Refresh and retry.");
            int index;
            List<WarehousePartEntity> parts = db.warehouseDao().batchParts(farm, batch);
            WarehousePartEntity part = null;
            for (WarehousePartEntity p : parts) if (code.equals(p.code)) part = p;
            if (!pending(part)) throw new IllegalStateException("Bins changed. Refresh and retry.");
            index = part.partIndex;
            int total = part.totalParts;
            String quantity = part.kg <= 0 ? "" : " · " + part.bags + " cartons · " +
                    String.format(Locale.US, "%.2f kg", part.kg);
            String method = part.reason.substring(PENDING.length());
            String reason = "Disposal exit · " + method + " · " + index + " of " + total + quantity
                    + (WarehouseSupervisorOverride.required(session)?" · "+override:"");
            long now = System.currentTimeMillis();
            if (db.warehouseDao().releaseBatch(code, batch, now) != 1)
                throw new IllegalStateException("Bins changed. Refresh and retry.");
            db.warehouseDao().deletePart(part.id);
            String remaining = null;
            for (WarehouseLocationEntity other : db.warehouseDao().locations(farm))
                if (Objects.equals(other.getCurrentBatchId(), batch)) { remaining = other.getCode(); break; }
            b.setLocationCode(remaining);
            b.setUpdatedAt(now);
            b.setSynced(false);
            db.qualityBatchDao().update(b);
            WarehouseMoveEntity move = new WarehouseMoveEntity(UUID.randomUUID().toString(), farm, batch, code, null,
                    reason, session.getUserName(), WarehouseFragment.currentShift(db, b), now, false);
            db.warehouseDao().addMove(move);
            queue(db, farm, "warehouse_locations", code, SyncEntity.SyncAction.UPDATE);
            queue(db, farm, "location_moves", move.getId(), SyncEntity.SyncAction.UPDATE);
            queue(db, farm, "warehouse_parts", part.id, SyncEntity.SyncAction.DELETE);
            queue(db, farm, "warehouse_batch_location", String.valueOf(batch), SyncEntity.SyncAction.UPDATE);
        });
        SyncManager.getInstance(context).triggerAutoSync();
    }

    private DisposalExits() { }
}
