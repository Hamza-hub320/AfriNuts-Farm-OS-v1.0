package com.afrinuts.farmos.data.sync;

/** A row may be retried once per authorized sign-in or Sync Center opening. */
final class JourneyRecoveryPolicy {
    static boolean canClaim(String generation,String previous) {
        return generation!=null&&!generation.isEmpty()&&!generation.equals(previous);
    }
    private JourneyRecoveryPolicy(){}
}
