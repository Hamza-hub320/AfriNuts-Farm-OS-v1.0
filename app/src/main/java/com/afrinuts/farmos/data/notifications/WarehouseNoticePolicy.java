package com.afrinuts.farmos.data.notifications;

/** Driver notices are directed by the server, regardless of destination zone or unit. */
public final class WarehouseNoticePolicy {
    private WarehouseNoticePolicy() {}
    public static boolean driverCanSee(String state, String recipient, String type) {
        return "FORKLIFT_OPERATOR".equals(recipient) && managementCanSee(state, type);
    }
    public static boolean managementCanSee(String state, String type) {
        return "OPEN".equals(state) && ("PUTAWAY".equals(type) || "PICK".equals(type)
                || "DISPATCH".equals(type) || "EXIT".equals(type));
    }
}
