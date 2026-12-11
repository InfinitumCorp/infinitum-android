package com.infinitum.metatron

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.infinitum.core.auth.AuthState
import com.infinitum.core.designsystem.InfinitumTheme
import com.infinitum.core.session.SessionLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class MetatronActivity : ComponentActivity() {

    private lateinit var container: MetatronContainer

    /** Idle and background re-sign-in rules. Pure state; unlocking always means a fresh Cumulus ID sign-in. */
    private val sessionLock: SessionLock get() = container.lockGuard.lock

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = MetatronContainer.get(this)
        // The live lock below starts fresh with every new process, so a session restored from storage
        // after the app was swiped away or killed in the background is checked against the time the
        // app last went to the background. Past the background limit, Cumulus ID sign-in is required.
        // Runs on process-death restores too (savedInstanceState != null). A rotation never leaves the
        // marker behind, because onStop skips it during a configuration change.
        // An unreadable marker (wrong type from an older build) fails closed: treated as a very old
        // background time, so the lock applies, and the bad value is removed so it cannot crash again.
        val backgroundedAt = try {
            lockPrefs().getLong(KEY_BACKGROUNDED_AT, -1L).takeIf { it >= 0 }
        } catch (_: ClassCastException) {
            lockPrefs().edit().remove(KEY_BACKGROUNDED_AT).apply()
            0L
        }
        if (container.auth.state.value is AuthState.SignedIn &&
            SessionLock.expiredSinceBackground(backgroundedAt, System.currentTimeMillis())
        ) {
            container.auth.signOut()
        }
        setContent {
            InfinitumTheme {
                MetatronRoot(container = container)
            }
        }
        // Start the lock clock on every transition into the signed-in state (sign-in or unlock), but
        // not when a recreated activity merely sees the same signed-in state again.
        lifecycleScope.launch {
            container.auth.state.collect { state ->
                container.lockGuard.onAuthState(state is AuthState.SignedIn, System.currentTimeMillis())
            }
        }
        // The idle lock must also fire while the app stays open and untouched, not only on return
        // from the background.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(IDLE_CHECK_INTERVAL_MILLIS)
                    enforceSessionLock()
                }
            }
        }
        // A recreated activity (rotation, process restore) re-reads its launch intent; the redirect
        // in it was already handled, so only a fresh launch completes sign-in from it.
        if (savedInstanceState == null) handleCallback(intent)
    }

    override fun onStop() {
        super.onStop()
        // A configuration change (rotation, dark mode, locale) is not a trip to the background: the
        // activity comes straight back, and counting it would refresh the idle clock on return.
        if (isChangingConfigurations) return
        val now = System.currentTimeMillis()
        sessionLock.onBackground(now)
        lockPrefs().edit().putLong(KEY_BACKGROUNDED_AT, now).apply()
    }

    override fun onStart() {
        super.onStart()
        sessionLock.onForeground(System.currentTimeMillis())
        enforceSessionLock()
        lockPrefs().edit().remove(KEY_BACKGROUNDED_AT).apply()
    }

    private fun lockPrefs() = getSharedPreferences(LOCK_PREFS, Context.MODE_PRIVATE)

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            sessionLock.onUserActivity(System.currentTimeMillis())
            // A first tap after the idle limit locks; it must not act on the screen behind the lock.
            if (enforceSessionLock()) return true
        }
        return super.dispatchTouchEvent(ev)
    }

    /** Signed-in session past its idle or background limit: drop it so the sign-in screen returns. */
    private fun enforceSessionLock(): Boolean {
        val signedIn = container.auth.state.value is AuthState.SignedIn
        // Arm the lock for a sign-in that just completed, even if the state collector has not run
        // yet; otherwise a touch or tick in between would see the old lock and sign the person out.
        container.lockGuard.onAuthState(signedIn, System.currentTimeMillis())
        if (!signedIn) return false
        // A token that ran out while the app stayed open or in the background also ends the session.
        if (sessionLock.isLocked(System.currentTimeMillis()) || container.auth.sessionExpired()) {
            container.auth.signOut()
            // Disarm now, so the next sign-in always starts a fresh clock.
            container.lockGuard.onAuthState(signedIn = false, now = System.currentTimeMillis())
            return true
        }
        return false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleCallback(intent)
    }

    /** Completes Cumulus ID sign-in when the browser redirects to com.infinitum.metatron://callback. */
    private fun handleCallback(intent: Intent?) {
        val data = intent?.data ?: return
        if (!data.toString().startsWith(MetatronContainer.REDIRECT_URI)) return
        lifecycleScope.launch {
            container.auth.completeSignIn(data.toString())
        }
    }

    private companion object {
        const val LOCK_PREFS = "metatron_session_lock"
        const val KEY_BACKGROUNDED_AT = "backgrounded_at"
        const val IDLE_CHECK_INTERVAL_MILLIS = 15_000L
    }
}
