package com.infinitum.core.power

/** How much background work (sync, prefetch, refresh) the app should do right now. */
enum class SyncMode {
    /** Run all background work as scheduled. */
    FULL,

    /** Run only essential work and stretch intervals. */
    REDUCED,

    /** Postpone background work until the device is charged or the saver is off. */
    DEFERRED,
}

/** Snapshot of device power and network state, supplied by the host. */
data class PowerState(
    /** Battery level 0..100, or [UNKNOWN_BATTERY] when the platform does not report it. */
    val batteryPercent: Int,
    val charging: Boolean,
    val batterySaverOn: Boolean,
    val onMeteredNetwork: Boolean,
) {
    companion object {
        const val UNKNOWN_BATTERY = -1
    }
}

data class SyncDecision(val mode: SyncMode, val reason: String)

/**
 * Pure, offline policy that turns a [PowerState] into a [SyncMode].
 *
 * No Android, clock, network or state is used. Rules, first match wins:
 * 1. A battery level outside 0..100 (other than [PowerState.UNKNOWN_BATTERY]) is refused
 *    and treated as unknown: the policy fails safe to [SyncMode.REDUCED].
 * 2. Charging on an unmetered network: [SyncMode.FULL].
 * 3. Not charging and battery saver on, or level at or below [CRITICAL_PERCENT]: [SyncMode.DEFERRED].
 * 4. Unknown battery level: [SyncMode.REDUCED].
 * 5. Not charging and level at or below [LOW_PERCENT]: [SyncMode.REDUCED].
 * 6. Metered network: [SyncMode.REDUCED].
 * 7. Otherwise: [SyncMode.FULL].
 */
object PowerSyncPolicy {

    const val CRITICAL_PERCENT = 10
    const val LOW_PERCENT = 20

    fun decide(state: PowerState): SyncDecision {
        val level = state.batteryPercent
        val levelValid = level == PowerState.UNKNOWN_BATTERY || level in 0..100
        if (!levelValid) {
            return SyncDecision(SyncMode.REDUCED, "battery level invalid; treated as unknown")
        }
        val known = level != PowerState.UNKNOWN_BATTERY

        if (state.charging && !state.onMeteredNetwork) {
            return SyncDecision(SyncMode.FULL, "charging on an unmetered network")
        }
        if (!state.charging && state.batterySaverOn) {
            return SyncDecision(SyncMode.DEFERRED, "battery saver is on")
        }
        if (!state.charging && known && level <= CRITICAL_PERCENT) {
            return SyncDecision(SyncMode.DEFERRED, "battery critical at $level%")
        }
        if (!known) {
            return SyncDecision(SyncMode.REDUCED, "battery level unknown")
        }
        if (!state.charging && level <= LOW_PERCENT) {
            return SyncDecision(SyncMode.REDUCED, "battery low at $level%")
        }
        if (state.onMeteredNetwork) {
            return SyncDecision(SyncMode.REDUCED, "metered network")
        }
        return SyncDecision(SyncMode.FULL, "normal power and network")
    }
}
