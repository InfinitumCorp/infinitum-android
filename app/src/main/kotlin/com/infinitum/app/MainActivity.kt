package com.infinitum.app

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import com.infinitum.crypto.Inf5
import com.infinitum.crypto.Inf5Codec
import com.infinitum.crypto.Inf512MasterProvider

/**
 * Placeholder host application proving the :crypto module links and runs inside a real APK.
 * It provisions the device master on first launch and round-trips one record through the
 * inf512-v1 codec; future Infinitum commercial app modules replace this shell.
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val codec = Inf5Codec.create { Inf512MasterProvider.getOrCreate(this) }
        val env = codec.seal("smoke", "launch", "inf512-v1 ready".toByteArray())
        val opened = env?.let { codec.open("smoke", "launch", it) }
        val status = buildString {
            append("inf512-v1: ")
            append(if (codec.enabled) "master provisioned" else "plaintext fallback")
            append(if (opened != null && String(opened) == "inf512-v1 ready") ", round-trip OK" else ", round-trip FAILED")
            append("\nformat id: ").append(Inf5.FORMAT_ID)
        }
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
