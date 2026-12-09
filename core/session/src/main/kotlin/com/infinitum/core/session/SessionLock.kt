package com.infinitum.core.session

/**
 * Pure idle and background lock state for Infinitum apps.
 *
 * When the app is locked, the UI must show the Cumulus ID sign-in screen again (core:auth).
 * This class never stores a PIN, passcode or password: unlocking always means a fresh
 * Cumulus ID sign-in, which the caller performs.
 *
 * Rules:
 * - Idle lock: after [Config.idleLockMillis] without user activity in the foreground, the session locks.
 * - Background lock: after [Config.backgroundLockMillis] in the background, the session locks on return.
 * - Once locked, the session stays locked until [unlock] is called.
 * - Clock going backwards (now earlier than the last recorded time) counts as expired.
 *   This fails closed, so moving the device clock back cannot keep a session open.
 *
 * The caller passes every time in. No clock, Android or threading types are used here.
 */
class SessionLock(private val config: Config = Config()) {

    data class Config(
        val idleLockMillis: Long = DEFAULT_IDLE_LOCK_MILLIS,
        val backgroundLockMillis: Long = DEFAULT_BACKGROUND_LOCK_MILLIS,
    ) {
        init {
            require(idleLockMillis > 0) { "idle lock must be positive: $idleLockMillis" }
            require(backgroundLockMillis > 0) { "background lock must be positive: $backgroundLockMillis" }
        }
    }

    enum class Reason { NONE, IDLE, BACKGROUND, SIGNED_OUT }

    private var lastActivityAt: Long? = null
    private var backgroundedAt: Long? = null
    private var inBackground = false
    private var lockedReason: Reason = Reason.NONE

    /** Starts a session at [now]. Call after a successful Cumulus ID sign-in or unlock. */
    fun start(now: Long) {
        lastActivityAt = now
        backgroundedAt = null
        inBackground = false
        lockedReason = Reason.NONE
    }

    /** Records user interaction in the foreground. Ignored while locked or in the background. */
    fun onUserActivity(now: Long) {
        if (lockedReason != Reason.NONE || inBackground) return
        // Never started (no Cumulus ID sign-in yet): a tap must not open the session.
        if (lastActivityAt == null) return
        // A tap after the idle limit must not refresh a clock that has already run out.
        if (recordIdleExpiry(now)) return
        lastActivityAt = now
    }

    /** App moved to the background at [now]. */
    fun onBackground(now: Long) {
        if (inBackground || lockedReason != Reason.NONE) return
        // Never started: a background/foreground round trip must not open the session either.
        if (lastActivityAt == null) return
        // Idle in the foreground past the limit, then a short trip to the background: still IDLE.
        if (recordIdleExpiry(now)) return
        inBackground = true
        backgroundedAt = now
    }

    /** App returned to the foreground at [now]. Locks if the background time was too long. */
    fun onForeground(now: Long) {
        if (!inBackground) return
        inBackground = false
        val since = backgroundedAt
        backgroundedAt = null
        if (lockedReason != Reason.NONE) return
        if (since != null && elapsedOrExpired(since, now, config.backgroundLockMillis)) {
            lockedReason = Reason.BACKGROUND
        } else {
            lastActivityAt = now
        }
    }

    /** Returns true when the session must show sign-in again at [now]. Also records the lock. */
    fun isLocked(now: Long): Boolean {
        if (lockedReason != Reason.NONE) return true
        if (inBackground) return false
        val last = lastActivityAt ?: return true
        if (elapsedOrExpired(last, now, config.idleLockMillis)) {
            lockedReason = Reason.IDLE
            return true
        }
        return false
    }

    /** Why the session is locked right now, or [Reason.NONE]. Does not change state. */
    fun lockReason(): Reason = lockedReason

    /** Locks immediately on sign-out. */
    fun signOut() {
        lockedReason = Reason.SIGNED_OUT
        lastActivityAt = null
        backgroundedAt = null
        inBackground = false
    }

    /** Clears the lock after a fresh Cumulus ID sign-in at [now]. */
    fun unlock(now: Long) = start(now)

    /** Records an IDLE lock when a started, foreground session is past the idle limit at [now]. */
    private fun recordIdleExpiry(now: Long): Boolean {
        val last = lastActivityAt ?: return false
        if (!elapsedOrExpired(last, now, config.idleLockMillis)) return false
        lockedReason = Reason.IDLE
        return true
    }

    private fun elapsedOrExpired(from: Long, now: Long, limit: Long): Boolean {
        if (now < from) return true
        return now - from >= limit
    }

    companion object {
        /**
         * Cold-start check for a session whose in-memory lock was lost (the app was swiped away or
         * the process was killed while in the background). [backgroundedAt] is the persisted time
         * the app last went to the background, or null when none was recorded. Uses the same
         * fail-closed clock rule as the live lock: a clock that went backwards counts as expired.
         */
        fun expiredSinceBackground(backgroundedAt: Long?, now: Long, config: Config = Config()): Boolean {
            if (backgroundedAt == null) return false
            if (now < backgroundedAt) return true
            return now - backgroundedAt >= config.backgroundLockMillis
        }

        const val DEFAULT_IDLE_LOCK_MILLIS: Long = 5L * 60 * 1000
        const val DEFAULT_BACKGROUND_LOCK_MILLIS: Long = 60L * 1000
    }
}
