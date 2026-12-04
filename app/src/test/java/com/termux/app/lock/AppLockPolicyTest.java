package com.termux.app.lock;

import org.junit.Test;

import static org.junit.Assert.*;

public class AppLockPolicyTest {
    @Test public void offNeverLocks() {
        assertFalse(AppLockPolicy.shouldLock(-1, 1, 10_000_000, false));
    }
    @Test public void locksOnFirstStartWhenEnabled() {
        assertTrue(AppLockPolicy.shouldLock(5, 0, 1000, false));
    }
    @Test public void immediateLocksAfterAnyHide() {
        assertTrue(AppLockPolicy.shouldLock(0, 1000, 1000, true));
    }
    @Test public void respectsTimeout() {
        assertFalse(AppLockPolicy.shouldLock(5, 1000, 1000 + 4 * 60_000, true));
        assertTrue(AppLockPolicy.shouldLock(5, 1000, 1000 + 5 * 60_000, true));
    }
    @Test public void notHiddenDoesNotLock() {
        assertFalse(AppLockPolicy.shouldLock(0, 0, 5000, true));
    }
    @Test public void indexFallsBackToOff() {
        assertEquals(3, AppLockPolicy.indexOf(5));
        assertEquals(0, AppLockPolicy.indexOf(42));
    }
}
