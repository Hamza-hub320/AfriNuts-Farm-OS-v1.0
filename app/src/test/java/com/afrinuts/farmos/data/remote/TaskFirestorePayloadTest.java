package com.afrinuts.farmos.data.remote;

import com.afrinuts.farmos.data.local.entity.TaskEntity;

import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TaskFirestorePayloadTest {
    @Test public void sharedTaskPayloadMatchesSupervisorRulesContract() {
        TaskEntity task = new TaskEntity(1L, null, "Contractor work", "Typed contractor task",
                TaskEntity.TaskType.CONTRACTOR_WORK, TaskEntity.TaskStatus.PENDING, 123L);
        task.setId(32L);
        task.setWorkArea("NDC");
        task.setCreatedByUid("moussa-uid");

        Map<String, Object> payload = EntityMapper.taskToMap(task);

        assertTrue("farmId must be a numeric Firestore value", payload.get("farmId") instanceof Number);
        assertEquals(1L, ((Number) payload.get("farmId")).longValue());
        assertEquals("NDC", payload.get("workArea"));
        assertEquals("moussa-uid", payload.get("createdByUid"));
        assertEquals("CONTRACTOR_WORK", payload.get("type"));
    }
}
