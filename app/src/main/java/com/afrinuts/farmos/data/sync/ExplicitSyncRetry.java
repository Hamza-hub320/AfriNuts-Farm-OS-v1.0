package com.afrinuts.farmos.data.sync;

/** Coordinates a user-requested retry without changing automatic sync's permission deferral. */
final class ExplicitSyncRetry {
    interface Queue {
        int retryPermissionFailures(String farmId);
        int getPendingCount();
    }

    static final class Result {
        final boolean online;
        final boolean farmReady;
        final int pendingCount;

        Result(boolean online, boolean farmReady, int pendingCount) {
            this.online = online;
            this.farmReady = farmReady;
            this.pendingCount = pendingCount;
        }
    }

    private ExplicitSyncRetry() {}

    static Result run(long farmId, boolean online, boolean syncWhenEmpty,
                      Queue queue, Runnable sync) {
        boolean farmReady = farmId > 0;
        if (online && farmReady) queue.retryPermissionFailures(String.valueOf(farmId));
        int pendingCount = queue.getPendingCount();
        if (online && farmReady && (syncWhenEmpty || pendingCount > 0)) sync.run();
        return new Result(online, farmReady, pendingCount);
    }
}
