package com.infinitum.metatron

import com.infinitum.core.session.SessionLock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetatronLockGuardTest {

    private val idle = SessionLock.DEFAULT_IDLE_LOCK_MILLIS

    @Test
    fun recreatedActivitySeeingSignedInAgainDoesNotResetIdleClock() {
        val guard = MetatronLockGuard()
        assertTrue(guard.onAuthState(signedIn = true, now = 0L))
        // Dark-mode change at idle - 1 s: the new activity collects SignedIn again.
        assertFalse(guard.onAuthState(signedIn = true, now = idle - 1_000L))
        assertTrue(guard.lock.isLocked(idle + 1L))
    }

    @Test
    fun signInAfterSignOutStartsAFreshClock() {
        val guard = MetatronLockGuard()
        guard.onAuthState(signedIn = true, now = 0L)
        guard.onAuthState(signedIn = false, now = idle + 1L)
        assertTrue(guard.onAuthState(signedIn = true, now = idle + 2L))
        assertFalse(guard.lock.isLocked(idle + 3L))
    }

    @Test
    fun signedOutStateNeverStartsTheClock() {
        val guard = MetatronLockGuard()
        assertFalse(guard.onAuthState(signedIn = false, now = 0L))
    }
}
