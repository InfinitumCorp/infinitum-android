package com.infinitum.architect

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.infinitum.core.designsystem.InfinitumTheme
import kotlinx.coroutines.launch

class ArchitectActivity : ComponentActivity() {

    private lateinit var container: ArchitectContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = ArchitectContainer.get(this)
        setContent {
            InfinitumTheme {
                ArchitectRoot(container = container)
            }
        }
        // A recreated activity (rotation, process restore) re-reads its launch intent; the redirect
        // in it was already handled, so only a fresh launch completes sign-in from it.
        if (savedInstanceState == null) handleCallback(intent)
    }

    override fun onStart() {
        super.onStart()
        // A token that ran out while the app sat in the background must not stay signed in.
        if (container.auth.sessionExpired()) container.signOut()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleCallback(intent)
    }

    /** Completes Cumulus ID sign-in when the browser redirects to com.infinitum.architect://callback. */
    private fun handleCallback(intent: Intent?) {
        val data = intent?.data ?: return
        if (!data.toString().startsWith(ArchitectContainer.REDIRECT_URI)) return
        lifecycleScope.launch {
            container.auth.completeSignIn(data.toString())
        }
    }
}
