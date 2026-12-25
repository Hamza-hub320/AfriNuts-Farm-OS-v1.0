package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.TaskEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;

import java.util.Locale;

/** One area visibility rule shared by task and crew screens. */
public final class TaskAreaScope {
    private TaskAreaScope() { }

    public static boolean canView(UserRole role, String businessRoles, TaskEntity task) {
        return task != null && canViewArea(role, businessRoles, task.getWorkArea());
    }

    public static boolean canViewArea(UserRole role, String businessRoles, String taskArea) {
        if (role != UserRole.SUPERVISOR) return true;
        String ownArea = AccessMap.supervisorArea(role, businessRoles);
        String normalizedTaskArea = normalize(taskArea);
        return ownArea != null && !normalizedTaskArea.isEmpty() && ownArea.equals(normalizedTaskArea);
    }

    public static String normalize(String area) {
        if (area == null) return "";
        String normalized = area.trim().toUpperCase(Locale.ROOT);
        return "FIELD".equals(normalized) || "NDC".equals(normalized) ? normalized : "";
    }
}
