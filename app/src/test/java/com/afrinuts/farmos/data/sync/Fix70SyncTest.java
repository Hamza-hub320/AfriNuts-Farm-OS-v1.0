package com.afrinuts.farmos.data.sync;

import org.junit.Test;
import static org.junit.Assert.*;

public class Fix70SyncTest {
    @Test public void deferredRowsDoNotCauseFailureToast() {
        SyncRunResults run=new SyncRunResults();
        run.deferred(); // pre-existing permission denial
        run.attempted(true,null);
        assertEquals(1,run.deferredCount());
        assertEquals(0,run.failedCount());
        run.attempted(false,"upload failed");
        assertEquals(1,run.failedCount());
        assertEquals("upload failed",run.failureReason());
    }
    @Test public void recoveryCanRearmInNextAuthorizedSession() {
        assertFalse(JourneyRecoveryPolicy.canClaim(null,null));
        assertTrue(JourneyRecoveryPolicy.canClaim("session-1",null));
        assertFalse(JourneyRecoveryPolicy.canClaim("session-1","session-1"));
        assertTrue(JourneyRecoveryPolicy.canClaim("session-2","session-1"));
    }
}
