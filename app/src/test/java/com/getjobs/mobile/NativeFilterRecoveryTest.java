package com.getjobs.mobile;

import static org.junit.Assert.*;

import org.junit.Test;

public class NativeFilterRecoveryTest {
    @Test
    public void reopeningPanelDoesNotRefillRecoveryBudget() {
        NativeFilterRecovery recovery = new NativeFilterRecovery();
        recovery.panelOpened();
        assertTrue(recovery.requestReopen(1000L));
        assertTrue(recovery.isReopening());
        recovery.panelOpened();
        assertFalse(recovery.isReopening());
        // This sequence previously reset the flag and reopened the panel forever.
        assertFalse(recovery.requestReopen(2000L));
        recovery.skip(2);
        assertTrue(recovery.isSkipped(2));
        assertFalse(recovery.isSkipped(3));
        assertFalse(recovery.requestReopen(3000L));
        assertTrue(recovery.hasSkippedSteps());
    }

    @Test
    public void closingPanelHasABoundedDeadline() {
        NativeFilterRecovery recovery = new NativeFilterRecovery();
        recovery.panelOpened();
        recovery.requestReopen(1000L);
        assertFalse(recovery.closeTimedOut(8999L));
        assertTrue(recovery.closeTimedOut(9000L));
        recovery.panelOpened();
        assertFalse(recovery.closeTimedOut(10000L));
    }

    @Test
    public void stoppingCancelsRecoveryAndNewOperationGetsOneRetry() {
        NativeFilterRecovery recovery = new NativeFilterRecovery();
        recovery.panelOpened();
        recovery.requestReopen(1000L);
        recovery.skip(2);
        recovery.reset();
        assertFalse(recovery.isReopening());
        assertFalse(recovery.hasSkippedSteps());
        recovery.panelOpened();
        assertTrue(recovery.requestReopen(2000L));
        recovery.panelOpened();
        assertFalse(recovery.requestReopen(3000L));
    }

    @Test
    public void salaryMatchingAcceptsActualBossLabelsWithoutMatchingOtherBands() {
        assertTrue(BossAccessibilityService.filterTextEquals("10-20K", "10-20k"));
        assertTrue(BossAccessibilityService.filterTextEquals("10-20K", " 10 – 20k "));
        assertFalse(BossAccessibilityService.filterTextEquals("10-20K", "20-50k"));
        assertFalse(BossAccessibilityService.filterTextEquals("本科", "大专"));
    }
}
