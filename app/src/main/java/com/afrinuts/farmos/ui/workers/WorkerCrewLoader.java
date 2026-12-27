package com.afrinuts.farmos.ui.workers;

import com.afrinuts.farmos.data.local.dao.TaskDao;
import com.afrinuts.farmos.data.local.entity.TaskAssignmentHistoryEntity;
import com.afrinuts.farmos.data.local.entity.TaskEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;
import com.afrinuts.farmos.utils.TaskAreaScope;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/** Builds Crew from local assignments and task rows on a worker executor. */
final class WorkerCrewLoader {
    interface Callback {
        void onLoaded(List<WorkerPerformance> workers);
        void onError(RuntimeException error);
    }

    static void load(Executor executor, TaskDao taskDao, List<TaskAssignmentHistoryEntity> assignments,
                     UserRole role, String businessRoles, Callback callback) {
        executor.execute(() -> {
            try {
                Map<String, WorkerPerformance> workers = new LinkedHashMap<>();
                Map<Long, TaskEntity> tasks = new LinkedHashMap<>();
                if (assignments != null) {
                    for (TaskAssignmentHistoryEntity assignment : assignments) {
                        if (assignment == null || assignment.getAssignedTo() == null
                                || assignment.getAssignedTo().trim().isEmpty()) continue;
                        TaskEntity task = tasks.get(assignment.getTaskId());
                        if (!tasks.containsKey(assignment.getTaskId())) {
                            task = taskDao.getTaskById(assignment.getTaskId());
                            tasks.put(assignment.getTaskId(), task);
                        }
                        if (role == UserRole.SUPERVISOR
                                && !TaskAreaScope.canView(role, businessRoles, task)) continue;

                        WorkerPerformance worker = workers.computeIfAbsent(
                                assignment.getAssignedTo(), WorkerPerformance::new);
                        worker.addAssignment(assignment);
                        if (task != null && task.getType() != null
                                && !worker.getTaskTypes().contains(task.getType().getDisplayName())) {
                            worker.getTaskTypes().add(task.getType().getDisplayName());
                        }
                    }
                }
                List<WorkerPerformance> result = new ArrayList<>(workers.values());
                Collections.sort(result, (left, right) ->
                        Integer.compare(right.getCompletedTasks(), left.getCompletedTasks()));
                callback.onLoaded(result);
            } catch (RuntimeException error) {
                callback.onError(error);
            }
        });
    }

    private WorkerCrewLoader() { }
}
