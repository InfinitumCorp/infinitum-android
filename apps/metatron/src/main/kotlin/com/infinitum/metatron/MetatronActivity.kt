package com.infinitum.metatron

import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.infinitum.core.auth.AuthState
import com.infinitum.core.designsystem.InfinitumTheme
import com.infinitum.core.session.SessionLock
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class MetatronActivity : ComponentActivity() {

    private lateinit var container: MetatronContainer

    /** Idle and background re-sign-in rules. Pure state; unlocking always means a fresh Cumulus ID sign-in. */
    private val sessionLock = SessionLock()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = MetatronContainer(this)
        setContent {
            InfinitumTheme {
                MetatronRoot(container = container)
            }
        }
        // Start the lock clock on every transition into the signed-in state (sign-in or unlock).
        lifecycleScope.launch {
            container.auth.state.collect { state ->
                if (state is AuthState.SignedIn) sessionLock.start(System.currentTimeMillis())
            }
        }
        handleCallback(intent)
    }

    override fun onStop() {
        super.onStop()
        sessionLock.onBackground(System.currentTimeMillis())
    }

    override fun onStart() {
        super.onStart()
        sessionLock.onForeground(System.currentTimeMillis())
        enforceSessionLock()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            sessionLock.onUserActivity(System.currentTimeMillis())
        }
        return super.dispatchTouchEvent(ev)
    }

    /** Signed-in session past its idle or background limit: drop it so the sign-in screen returns. */
    private fun enforceSessionLock() {
        if (container.auth.state.value !is AuthState.SignedIn) return
        if (sessionLock.isLocked(System.currentTimeMillis())) {
            container.auth.signOut()
        }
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
}
