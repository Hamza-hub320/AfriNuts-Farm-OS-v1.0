package com.afrinuts.farmos.utils;

import static org.junit.Assert.*;

import com.afrinuts.farmos.data.local.entity.TaskEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;
import org.junit.Test;

public class TaskAreaScopeTest {
    private TaskEntity task(String area, TaskEntity.TaskType type) {
        TaskEntity task = new TaskEntity(1, null, "Task", null, type, TaskEntity.TaskStatus.PENDING, 1);
        task.setWorkArea(area);
        return task;
    }

    @Test public void supervisorScopeRequiresAnExactKnownArea() {
        assertTrue(TaskAreaScope.canView(UserRole.SUPERVISOR, "FIELD_SUPERVISOR", task("FIELD", TaskEntity.TaskType.HARVEST)));
        assertFalse(TaskAreaScope.canView(UserRole.SUPERVISOR, "FIELD_SUPERVISOR", task("NDC", TaskEntity.TaskType.LOADING)));
        assertFalse(TaskAreaScope.canView(UserRole.SUPERVISOR, "FIELD_SUPERVISOR", task(null, TaskEntity.TaskType.HARVEST)));
        assertFalse(TaskAreaScope.canView(UserRole.SUPERVISOR, "", task("FIELD", TaskEntity.TaskType.HARVEST)));
        assertTrue(TaskAreaScope.canView(UserRole.OWNER, "", task("NDC", TaskEntity.TaskType.LOADING)));
    }

    @Test public void taskTypesAreSeparatedByAreaAndNdcHasNoBlocks() {
        assertTrue(TaskEntity.TaskType.belongsToArea(TaskEntity.TaskType.LOADING, "NDC"));
        assertFalse(TaskEntity.TaskType.belongsToArea(TaskEntity.TaskType.LOADING, "FIELD"));
        assertTrue(TaskEntity.TaskType.belongsToArea(TaskEntity.TaskType.HARVEST, "FIELD"));
        assertFalse(TaskEntity.TaskType.belongsToArea(TaskEntity.TaskType.HARVEST, "NDC"));
        assertEquals("NDC-Wide", task("NDC", TaskEntity.TaskType.CLEANING).getBlockDisplay());
    }
}
