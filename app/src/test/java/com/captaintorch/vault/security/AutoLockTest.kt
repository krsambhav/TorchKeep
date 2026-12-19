package com.captaintorch.vault.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoLockTest {
    @Test fun savedChoiceDefaultsToImmediatelyAndRoundTripsValidNames() {
        for (invalid in listOf(null, "", "unknown")) {
            assertEquals(AutoLock.IMMEDIATELY, AutoLock.fromName(invalid))
        }
        for (choice in AutoLock.values()) {
            assertEquals(choice, AutoLock.fromName(choice.name))
        }
    }

    @Test fun immediateLocksOnExitButAllowsExternalGrace() {
        assertEquals(0L, AutoLock.IMMEDIATELY.delayMs(false))
        assertTrue(AutoLock.IMMEDIATELY.isExpired(0L, false))
        checkDeadline(AutoLock.IMMEDIATELY, 120_000L, true)
    }

    @Test fun timedChoicesUseTheSameDeadlineForEveryExit() {
        for (external in listOf(false, true)) {
            checkDeadline(AutoLock.AFTER_1_MINUTE, 60_000L, external)
            checkDeadline(AutoLock.AFTER_5_MINUTES, 300_000L, external)
            checkDeadline(AutoLock.AFTER_15_MINUTES, 900_000L, external)
        }
    }

    @Test fun deviceOnlyNeverExpiresFromTimeAway() {
        for (external in listOf(false, true)) {
            assertNull(AutoLock.WHEN_DEVICE_LOCKS.delayMs(external))
            assertFalse(AutoLock.WHEN_DEVICE_LOCKS.isExpired(Long.MAX_VALUE, external))
        }
    }

    private fun checkDeadline(choice: AutoLock, deadline: Long, external: Boolean) {
        assertEquals(deadline, choice.delayMs(external))
        assertFalse(choice.isExpired(deadline - 1, external))
        assertTrue(choice.isExpired(deadline, external))
    }
}
