package com.infinitum.firmwallet

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.infinitum.core.designsystem.InfinitumTheme
import kotlinx.coroutines.launch

class FirmWalletActivity : ComponentActivity() {

    private lateinit var container: FirmWalletContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = FirmWalletContainer(this)
        setContent {
            InfinitumTheme {
                FirmWalletRoot(container = container)
            }
        }
        handleCallback(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleCallback(intent)
    }

    /** Completes Cumulus ID sign-in when the browser redirects to com.infinitum.firmwallet://callback. */
    private fun handleCallback(intent: Intent?) {
        val data = intent?.data ?: return
        if (!data.toString().startsWith(FirmWalletContainer.REDIRECT_URI)) return
        lifecycleScope.launch {
            container.auth.completeSignIn(data.toString())
        }
    }
}
