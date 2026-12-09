package com.infinitum.core.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionLockTest {

    private val idle = 1_000L
    private val background = 500L
    private val config = SessionLock.Config(idleLockMillis = idle, backgroundLockMillis = background)

    @Test
    fun activeSessionIsNotLocked() {
        val lock = SessionLock(config)
        lock.start(0)
        assertFalse(lock.isLocked(999))
        assertEquals(SessionLock.Reason.NONE, lock.lockReason())
    }

    @Test
    fun idleLocksAtThreshold() {
        val lock = SessionLock(config)
        lock.start(0)
        assertTrue(lock.isLocked(1_000))
        assertEquals(SessionLock.Reason.IDLE, lock.lockReason())
    }

    @Test
    fun userActivityResetsIdleClock() {
        val lock = SessionLock(config)
        lock.start(0)
        lock.onUserActivity(900)
        assertFalse(lock.isLocked(1_500))
        assertTrue(lock.isLocked(1_900))
    }

    @Test
    fun idleExpiryIsNotWipedByAShortBackgroundTrip() {
        val lock = SessionLock(config)
        lock.start(0)
        // Idle past the limit with nobody polling isLocked, then Home and back within the background limit.
        lock.onBackground(2_000)
        lock.onForeground(2_100)
        assertTrue(lock.isLocked(2_100))
        assertEquals(SessionLock.Reason.IDLE, lock.lockReason())
    }

    @Test
    fun staleTapAfterIdleLimitDoesNotRefreshTheClock() {
        val lock = SessionLock(config)
        lock.start(0)
        lock.onUserActivity(1_500)
        assertTrue(lock.isLocked(1_501))
        assertEquals(SessionLock.Reason.IDLE, lock.lockReason())
    }

    @Test
    fun lockStaysUntilUnlockEvenIfActivityArrives() {
        val lock = SessionLock(config)
        lock.start(0)
        assertTrue(lock.isLocked(5_000))
        lock.onUserActivity(5_001)
        assertTrue(lock.isLocked(5_002))
        lock.unlock(5_003)
        assertFalse(lock.isLocked(5_004))
    }

    @Test
    fun shortBackgroundDoesNotLock() {
        val lock = SessionLock(config)
        lock.start(0)
        lock.onBackground(100)
        lock.onForeground(599)
        assertFalse(lock.isLocked(599))
    }

    @Test
    fun longBackgroundLocksOnReturn() {
        val lock = SessionLock(config)
        lock.start(0)
        lock.onBackground(100)
        lock.onForeground(600)
        assertTrue(lock.isLocked(600))
        assertEquals(SessionLock.Reason.BACKGROUND, lock.lockReason())
    }

    @Test
    fun idleClockDoesNotRunWhileInBackground() {
        val lock = SessionLock(config)
        lock.start(0)
        lock.onBackground(10)
        // Time spent in background is governed by the background rule, not the idle rule.
        assertFalse(lock.isLocked(900))
        assertEquals(SessionLock.Reason.NONE, lock.lockReason())
        lock.onForeground(900)
        assertTrue(lock.isLocked(900))
        assertEquals(SessionLock.Reason.BACKGROUND, lock.lockReason())
    }

    @Test
    fun clockGoingBackwardsFailsClosed() {
        val lock = SessionLock(config)
        lock.start(10_000)
        assertTrue(lock.isLocked(9_000))
        assertEquals(SessionLock.Reason.IDLE, lock.lockReason())
    }

    @Test
    fun clockGoingBackwardsOnForegroundLocks() {
        val lock = SessionLock(config)
        lock.start(10_000)
        lock.onBackground(10_100)
        lock.onForeground(9_000)
        assertTrue(lock.isLocked(9_000))
    }

    @Test
    fun signOutLocksImmediately() {
        val lock = SessionLock(config)
        lock.start(0)
        lock.signOut()
        assertTrue(lock.isLocked(0))
        assertEquals(SessionLock.Reason.SIGNED_OUT, lock.lockReason())
    }

    @Test
    fun neverStartedIsLocked() {
        val lock = SessionLock(config)
        assertTrue(lock.isLocked(0))
    }

    @Test
    fun neverStartedStaysLockedAfterTapsAndBackgroundTrips() {
        val lock = SessionLock(config)
        lock.onUserActivity(1)
        assertTrue(lock.isLocked(2))
        lock.onBackground(3)
        lock.onForeground(4)
        assertTrue(lock.isLocked(5))
    }

    @Test
    fun backgroundCallsWhileLockedAreIgnored() {
        val lock = SessionLock(config)
        lock.start(0)
        assertTrue(lock.isLocked(2_000))
        lock.onBackground(2_001)
        lock.onForeground(2_002)
        assertEquals(SessionLock.Reason.IDLE, lock.lockReason())
    }

    @Test
    fun activityWhileBackgroundIsIgnored() {
        val lock = SessionLock(config)
        lock.start(0)
        lock.onBackground(100)
        lock.onUserActivity(90_000)
        lock.onForeground(200)
        assertFalse(lock.isLocked(200))
        assertTrue(lock.isLocked(1_200))
    }

    @Test
    fun restartAfterUnlockUsesNewStart() {
        val lock = SessionLock(config)
        lock.start(0)
        assertTrue(lock.isLocked(1_000))
        lock.unlock(1_000)
        assertFalse(lock.isLocked(1_999))
        assertTrue(lock.isLocked(2_000))
    }

    @Test
    fun defaultsAreFiveMinutesIdleAndOneMinuteBackground() {
        val defaults = SessionLock.Config()
        assertEquals(300_000L, defaults.idleLockMillis)
        assertEquals(60_000L, defaults.backgroundLockMillis)
    }

    @Test
    fun nonPositiveDurationsAreRefused() {
        assertThrows(IllegalArgumentException::class.java) {
            SessionLock.Config(idleLockMillis = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SessionLock.Config(backgroundLockMillis = -1)
        }
    }

    @Test
    fun coldStartAfterLongBackgroundIsExpired() {
        val limit = SessionLock.DEFAULT_BACKGROUND_LOCK_MILLIS
        assertFalse(SessionLock.expiredSinceBackground(null, 10_000L))
        assertFalse(SessionLock.expiredSinceBackground(10_000L, 10_000L + limit - 1))
        assertTrue(SessionLock.expiredSinceBackground(10_000L, 10_000L + limit))
        // Clock moved back: fail closed, like the live lock.
        assertTrue(SessionLock.expiredSinceBackground(10_000L, 9_999L))
    }
}
