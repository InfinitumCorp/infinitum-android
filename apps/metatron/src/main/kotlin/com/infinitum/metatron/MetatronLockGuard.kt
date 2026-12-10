package com.infinitum.metatron

import com.infinitum.core.session.SessionLock

/**
 * Process-wide owner of Metatron's idle/background [SessionLock].
 *
 * The lock used to live in the activity and was restarted whenever the activity saw the signed-in
 * state, so a dark-mode, locale or font-scale change recreated the activity and reset the idle clock
 * with no touch at all; the idle limit could be postponed forever. Here the clock starts only on a
 * real transition into the signed-in state (sign-in, unlock, or the first look at a restored
 * session in a new process), and survives activity recreation.
 */
class MetatronLockGuard(val lock: SessionLock = SessionLock()) {

    private var armed = false

    /** Feed every auth state the activity observes. Returns true when the lock clock was (re)started. */
    fun onAuthState(signedIn: Boolean, now: Long): Boolean {
        val started = signedIn && !armed
        if (started) lock.start(now)
        armed = signedIn
        return started
    }
}
