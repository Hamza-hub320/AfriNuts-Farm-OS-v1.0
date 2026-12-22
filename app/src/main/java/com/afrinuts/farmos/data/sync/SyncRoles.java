package com.afrinuts.farmos.data.sync;

import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;

/** Roles permitted by the existing supplier and trace rules. */
public final class SyncRoles {
    private SyncRoles() {}
    public static boolean internal(UserRole role) {
        return role==UserRole.OWNER||role==UserRole.CEO||role==UserRole.MANAGER||role==UserRole.COMPLIANCE_OFFICER;
    }
    public static boolean traceCreator(UserRole role) { return internal(role)||role==UserRole.QC_OFFICER; }
}
