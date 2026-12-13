package com.infinitum.app

import com.infinitum.crypto.Inf5
import com.infinitum.crypto.Inf5Codec
import com.infinitum.crypto.Inf5Exception

/**
 * The launch smoke check behind [MainActivity]: round-trips one record through the inf512-v1
 * codec and describes the outcome. Free of Android UI types so it runs in JVM unit tests.
 */
internal object LaunchCheck {
    private const val PROBE = "inf512-v1 ready"

    /**
     * Takes ownership of the array returned by [masterProvider] and zeroes it once the codec
     * holds its own copy; the codec is closed (wiping that copy) before this returns. An
     * [Inf5Exception] becomes a failure status instead of crashing the app at launch.
     */
    fun status(masterProvider: () -> ByteArray?): String {
        val result = try {
            openCodec(masterProvider).use { codec ->
                val env = codec.seal("smoke", "launch", PROBE.toByteArray())
                val opened = env?.let { codec.open("smoke", "launch", it) }
                val mode = if (codec.enabled) "master provisioned" else "plaintext fallback"
                val ok = opened != null && String(opened) == PROBE
                "$mode, round-trip ${if (ok) "OK" else "FAILED"}"
            }
        } catch (_: Inf5Exception) {
            "codec error, round-trip FAILED"
        }
        return "inf512-v1: $result\nformat id: ${Inf5.FORMAT_ID}"
    }

    private fun openCodec(masterProvider: () -> ByteArray?): Inf5Codec {
        val master = masterProvider()
        try {
            return Inf5Codec.create { master }
        } finally {
            master?.fill(0)
        }
    }
}
