package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.entity.IntegrityFindingEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.remote.EntityMapper;
import com.google.firebase.firestore.DocumentSnapshot;
import java.util.Arrays;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class IntegritySyncTest {
    @Test public void assignmentRoundTripsAndNullsAreExplicit() {
        IntegrityFindingEntity finding = new IntegrityFindingEntity();
        finding.setId(23); finding.setFarmId(1); finding.setOwnerId("supervisor");
        finding.setOwnerName("Name"); finding.setAssignedBy("ceo"); finding.setAssignedAt(123L);
        Map<String,Object> payload = EntityMapper.integrityFindingToMap(finding);
        DocumentSnapshot doc = mock(DocumentSnapshot.class);
        when(doc.exists()).thenReturn(true);
        when(doc.get(anyString())).thenAnswer(call -> payload.get(call.getArgument(0)));
        when(doc.getString(anyString())).thenAnswer(call -> (String) payload.get(call.getArgument(0)));
        when(doc.contains(anyString())).thenAnswer(call -> payload.containsKey(call.getArgument(0)));
        IntegrityFindingEntity restored = EntityMapper.mapToIntegrityFinding(doc);
        assertNotNull(restored);
        assertEquals("supervisor", restored.getOwnerId());
        assertEquals("Name", restored.getOwnerName());
        assertEquals("ceo", restored.getAssignedBy());
        assertEquals(Long.valueOf(123), restored.getAssignedAt());
        finding.setOwnerId(null);
        assertTrue(EntityMapper.integrityFindingToMap(finding).containsKey("ownerId"));
        assertNull(EntityMapper.integrityFindingToMap(finding).get("ownerId"));
        assertEquals("integrity_findings", SyncCollectionNames.integrity());
    }
    @Test public void countsUseFarmSnapshotBeforeFilteringRows() {
        SyncEntity failed = new SyncEntity("integrity_finding", 1, "1", SyncEntity.SyncAction.CREATE);
        failed.setStatus(SyncEntity.SyncStatus.FAILED);
        SyncEntity waiting = new SyncEntity("batch_traceability", 2, "1", SyncEntity.SyncAction.CREATE);
        SyncEntity other = new SyncEntity("integrity_finding", 3, "2", SyncEntity.SyncAction.CREATE);
        other.setStatus(SyncEntity.SyncStatus.FAILED);
        SyncQueueCounts counts = new SyncQueueCounts(Arrays.asList(failed, waiting, other), "1");
        assertEquals(1, counts.failed);
        assertEquals(1, counts.waiting);
    }
}
