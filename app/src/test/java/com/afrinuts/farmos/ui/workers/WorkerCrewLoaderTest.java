package com.afrinuts.farmos.ui.workers;

import com.afrinuts.farmos.data.local.dao.TaskDao;
import com.afrinuts.farmos.data.local.entity.TaskAssignmentHistoryEntity;
import com.afrinuts.farmos.data.local.entity.TaskEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class WorkerCrewLoaderTest {
    @Test public void supervisorCrewReadsTasksOffMainThreadAndKeepsOnlyOwnArea() throws Exception {
        TaskDao taskDao = mock(TaskDao.class);
        TaskEntity fieldTask = new TaskEntity(1L, null, "Harvest", "", TaskEntity.TaskType.HARVEST,
                TaskEntity.TaskStatus.IN_PROGRESS, 0L);
        fieldTask.setId(11L);
        fieldTask.setWorkArea("FIELD");
        fieldTask.setType(TaskEntity.TaskType.HARVEST);
        TaskEntity ndcTask = new TaskEntity(1L, null, "Loading", "", TaskEntity.TaskType.LOADING,
                TaskEntity.TaskStatus.IN_PROGRESS, 0L);
        ndcTask.setId(12L);
        ndcTask.setWorkArea("NDC");
        ndcTask.setType(TaskEntity.TaskType.LOADING);

        AtomicReference<String> daoThread = new AtomicReference<>();
        when(taskDao.getTaskById(anyLong())).thenAnswer(invocation -> {
            daoThread.set(Thread.currentThread().getName());
            long taskId = invocation.getArgument(0);
            return taskId == 11L ? fieldTask : ndcTask;
        });

        TaskAssignmentHistoryEntity fieldAssignment = assignment(11L, "SIAKA");
        TaskAssignmentHistoryEntity ndcAssignment = assignment(12L, "SIAKA");
        ExecutorService worker = Executors.newSingleThreadExecutor(r -> new Thread(r, "crew-loader-worker"));
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<List<WorkerPerformance>> result = new AtomicReference<>();
        AtomicReference<RuntimeException> error = new AtomicReference<>();
        try {
            WorkerCrewLoader.load(worker, taskDao, Arrays.asList(fieldAssignment, ndcAssignment),
                    UserRole.SUPERVISOR, "FIELD_SUPERVISOR", new WorkerCrewLoader.Callback() {
                        @Override public void onLoaded(List<WorkerPerformance> workers) {
                            result.set(workers);
                            done.countDown();
                        }
                        @Override public void onError(RuntimeException failure) {
                            error.set(failure);
                            done.countDown();
                        }
                    });

            assertTrue("Crew load callback completed", done.await(2, TimeUnit.SECONDS));
            assertNull(error.get());
            assertEquals("crew-loader-worker", daoThread.get());
            assertEquals(1, result.get().size());
            assertEquals("SIAKA", result.get().get(0).getWorkerName());
            assertEquals(1, result.get().get(0).getAssignments().size());
            assertEquals("Harvest", result.get().get(0).getTaskTypes().get(0));
        } finally {
            worker.shutdownNow();
        }
    }

    private static TaskAssignmentHistoryEntity assignment(long taskId, String worker) {
        TaskAssignmentHistoryEntity assignment = new TaskAssignmentHistoryEntity();
        assignment.setTaskId(taskId);
        assignment.setAssignedTo(worker);
        assignment.setAssignedAt(1L);
        assignment.setWorkArea(taskId == 11L ? "FIELD" : "NDC");
        return assignment;
    }
}
