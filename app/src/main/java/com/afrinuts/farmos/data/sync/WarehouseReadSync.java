package com.afrinuts.farmos.data.sync;

import android.util.Log;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.*;
import com.google.firebase.firestore.*;
import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Read-only warehouse snapshots, started with the authenticated farm session. */
final class WarehouseReadSync {
    private final FirebaseFirestore firestore;
    private final AppDatabase database;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<ListenerRegistration> listeners = new ArrayList<>();
    private final Gson gson = new Gson();

    WarehouseReadSync(FirebaseFirestore firestore, AppDatabase database) {
        this.firestore = firestore;
        this.database = database;
    }

    void start(String farm) {
        stop();
        for (String collection : new String[]{"warehouse_locations", "warehouse_parts", "location_moves"}) {
            listeners.add(firestore.collection("farms").document(farm).collection(collection)
                .addSnapshotListener(MetadataChanges.INCLUDE, new EventListener<QuerySnapshot>() {
                    private boolean receivedServer;
                    @Override public void onEvent(QuerySnapshot snapshot, FirebaseFirestoreException error) {
                    if (error != null) { Log.w("WarehouseReadSync", collection, error); return; }
                    if (snapshot == null || snapshot.getMetadata().isFromCache() || snapshot.getMetadata().hasPendingWrites()) return;
                    if ("warehouse_locations".equals(collection))
                        com.google.firebase.FirebaseApp.getInstance().getApplicationContext()
                            .getSharedPreferences("warehouse_read",android.content.Context.MODE_PRIVATE)
                            .edit().putLong("locations_"+farm,System.currentTimeMillis()).apply();
                    List<DocumentChange> changes = receivedServer
                            ? snapshot.getDocumentChanges() : snapshot.getDocumentChanges(MetadataChanges.INCLUDE);
                    if (!receivedServer) {
                        receivedServer = true;
                        // A cached initial snapshot may already have reported documents as added.
                        List<DocumentSnapshot> docs = snapshot.getDocuments();
                        io.execute(() -> {
                            for (DocumentSnapshot doc : docs) {
                                try { applyDocument(collection, doc, Long.parseLong(farm)); }
                                catch (RuntimeException e) { Log.w("WarehouseReadSync", "Invalid " + collection + " record", e); }
                            }
                        });
                        return;
                    }
                    io.execute(() -> {
                        for (DocumentChange change : changes) {
                            try { apply(collection, change, Long.parseLong(farm)); }
                            catch (RuntimeException e) { Log.w("WarehouseReadSync", "Invalid " + collection + " record", e); }
                        }
                    });
                    }
                }));
        }
    }

    void stop() {
        for (ListenerRegistration listener : listeners) listener.remove();
        listeners.clear();
    }

    private void apply(String collection, DocumentChange change, long farm) {
        DocumentSnapshot doc = change.getDocument();
        String id = doc.getId();
        Map<String,Object> m = doc.getData();
        if (change.getType() == DocumentChange.Type.REMOVED) {
            if ("warehouse_locations".equals(collection)) database.warehouseDao().deleteEmptyLocation(id);
            if ("warehouse_parts".equals(collection) && !pendingPart(id)) database.warehouseDao().deletePart(id);
            return;
        }
        applyDocument(collection, doc, farm);
    }

    private boolean pendingPart(String id) {
        SyncEntity queue=database.syncDao().getSyncItemByStringId("warehouse_parts",id);
        return queue!=null && queue.getStatus()!=SyncEntity.SyncStatus.COMPLETED;
    }

    private void applyDocument(String collection, DocumentSnapshot doc, long farm) {
        String id = doc.getId();
        Map<String,Object> m = doc.getData();
        if (m == null) return;
        if ("warehouse_locations".equals(collection)) {
            WarehouseLocationMerge.apply(database, doc, farm);
        } else if ("warehouse_parts".equals(collection)) {
            // An older server snapshot must not undo a locally confirmed part
            // while its write is waiting in the sync queue.
            if (pendingPart(id)) return;
            WarehousePartEntity part = gson.fromJson(gson.toJson(m), WarehousePartEntity.class);
            if (part != null && part.id != null && part.code != null) database.warehouseDao().putPart(part);
        } else {
            database.warehouseDao().addMove(new WarehouseMoveEntity(id, farm,
                number(m.get("batchId")).longValue(), (String)m.get("fromCode"), (String)m.get("toCode"),
                (String)m.get("reason"), (String)m.get("movedBy"), (String)m.getOrDefault("shift", "Shift A"),
                number(m.get("movedAt")).longValue(), true));
        }
    }

    private Number number(Object value) { return value instanceof Number ? (Number)value : 0; }
}
