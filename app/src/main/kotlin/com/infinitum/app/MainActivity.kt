package com.infinitum.app

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import com.infinitum.crypto.Inf512MasterProvider

/**
 * Placeholder host application proving the :crypto module links and runs inside a real APK.
 * It provisions the device master on first launch and round-trips one record through the
 * inf512-v1 codec; future Infinitum commercial app modules replace this shell.
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val status = LaunchCheck.status { Inf512MasterProvider.getOrCreate(this) }
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        layout.addView(
            TextView(this).apply {
                text = status
                setPadding(48, 96, 48, 0)
                textSize = 16f
            },
        )
        setContentView(layout)
    }
}
