package com.afrinuts.farmos.data.notifications;

/** Driver notices are directed by the server, regardless of destination zone or unit. */
public final class WarehouseNoticePolicy {
    private WarehouseNoticePolicy() {}
    public static boolean driverCanSee(String state, String recipient, String type) {
        if (!"OPEN".equals(state) || !"FORKLIFT_OPERATOR".equals(recipient)) return false;
        return "PUTAWAY".equals(type) || "PICK".equals(type)
                || "DISPATCH".equals(type) || "EXIT".equals(type);
    }
}
