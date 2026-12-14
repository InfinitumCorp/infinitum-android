package com.infinitum.app

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import com.infinitum.crypto.Inf512MasterProvider

/**
 * Placeholder host application proving the :crypto module links and runs inside a real APK.
 * It provisions the device master on first launch and round-trips one record through the
 * inf512-v1 codec, off the main thread; future Infinitum commercial app modules replace this shell.
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val statusView = TextView(this).apply {
            text = LaunchCheck.PENDING
            setPadding(48, 96, 48, 0)
            textSize = 16f
        }
        layout.addView(statusView)
        setContentView(layout)

        val appContext = applicationContext
        LaunchCheck.statusAsync(
            worker = { Thread(it, "inf512-launch-check").start() },
            ui = { runOnUiThread(it) },
            masterProvider = { Inf512MasterProvider.getOrCreate(appContext) },
        ) { if (!isDestroyed) statusView.text = it }
    }
}
