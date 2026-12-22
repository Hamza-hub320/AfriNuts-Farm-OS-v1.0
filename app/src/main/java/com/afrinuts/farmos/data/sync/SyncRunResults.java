package com.afrinuts.farmos.data.sync;

/** Counts only failures from uploads attempted by this worker run. */
final class SyncRunResults {
    private int failed, deferred;
    private String reason;
    void deferred(){deferred++;}
    int deferredCount(){return deferred;}
    void attempted(boolean success,String message){if(!success)failed(message);}
    private void failed(String message) {
        failed++;
        if(reason==null&&message!=null&&!message.trim().isEmpty())reason=message;
    }
    int failedCount(){return failed;}
    String failureReason(){return reason==null?"One or more records could not be synced":reason;}
}
