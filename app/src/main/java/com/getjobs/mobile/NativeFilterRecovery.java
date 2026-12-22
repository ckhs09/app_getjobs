package com.getjobs.mobile;

import java.util.HashSet;
import java.util.Set;

/** Recovery budget for one complete application of the native filter panel. */
final class NativeFilterRecovery {
    private boolean reopenAttempted;
    private boolean reopening;
    private long closeRequestedAt;
    private final Set<Integer> skippedSteps = new HashSet<>();

    void panelOpened() {
        if (!reopening) reset();
        reopening = false;
    }

    boolean requestReopen(long now) {
        if (reopenAttempted) return false;
        reopenAttempted = true;
        reopening = true;
        closeRequestedAt = now;
        return true;
    }

    boolean isReopening() { return reopening; }

    boolean closeTimedOut(long now) {
        return reopening && now - closeRequestedAt >= 8_000L;
    }

    void skip(int step) { skippedSteps.add(step); }

    boolean isSkipped(int step) { return skippedSteps.contains(step); }

    boolean hasSkippedSteps() { return !skippedSteps.isEmpty(); }

    void reset() {
        reopenAttempted = false;
        reopening = false;
        closeRequestedAt = 0L;
        skippedSteps.clear();
    }
}
