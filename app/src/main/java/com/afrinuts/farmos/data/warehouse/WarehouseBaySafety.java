package com.afrinuts.farmos.data.warehouse;

import com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity;
import com.afrinuts.farmos.data.local.entity.WarehousePartEntity;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.*;
import java.util.*;

/** Checks physical stock and open work before retiring a bay. */
public final class WarehouseBaySafety {
    private WarehouseBaySafety() {}
    public static String localBlock(String bay, List<WarehouseLocationEntity> bins,
                                    List<WarehousePartEntity> parts, Set<String> open) {
        if (bins.isEmpty()) return "Bay " + bay + " no longer exists.";
        Set<String> codes = new HashSet<>();
        for (WarehouseLocationEntity bin : bins) {
            codes.add(bin.getCode());
            if (bin.getCurrentBatchId() != null) return "Bay " + bay + " cannot be deleted: " + bin.getCode() + " holds a batch.";
        }
        for (WarehousePartEntity part : parts)
            if (codes.contains(part.code)) return "Bay " + bay + " cannot be deleted: " + part.code + " holds a warehouse part.";
        for (String code : codes)
            if (open.contains(code)) return "Bay " + bay + " cannot be deleted: " + code + " has an open warehouse task.";
        return null;
    }

    /** Server reads fail closed, including offline. Call off the UI thread. */
    public static Set<String> remoteTargets(DocumentReference farm, Collection<String> codes) throws Exception {
        Set<String> wanted = new HashSet<>(codes), found = new HashSet<>();
        Query events = farm.collection("warehouse_notification_events").whereEqualTo("state", "OPEN");
        for (DocumentSnapshot doc : Tasks.await(events.get(Source.SERVER)).getDocuments()) {
            for (String field : new String[]{"from", "to"})
                if (wanted.contains(doc.getString(field))) found.add(doc.getString(field));
        }
        Query picks = farm.collection("warehouse_processing_picks")
                .whereIn("status", Arrays.asList("PENDING", "BLOCKED"));
        for (DocumentSnapshot doc : Tasks.await(picks.get(Source.SERVER)).getDocuments()) {
            for (String field : new String[]{"sourceBin", "stagingBin"})
                if (wanted.contains(doc.getString(field))) found.add(doc.getString(field));
        }
        List<String> list = new ArrayList<>(wanted);
        for (int i = 0; i < list.size(); i += 10) {
            Query parts = farm.collection("warehouse_parts").whereIn("code", list.subList(i, Math.min(i + 10, list.size())));
            for (DocumentSnapshot doc : Tasks.await(parts.get(Source.SERVER)).getDocuments())
                found.add(doc.getString("code"));
        }
        return found;
    }
}
