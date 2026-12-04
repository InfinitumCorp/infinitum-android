package com.infinitum.core.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerSyncPolicyTest {

    private fun state(
        battery: Int = 80,
        charging: Boolean = false,
        saver: Boolean = false,
        metered: Boolean = false,
    ) = PowerState(battery, charging, saver, metered)

    private fun modeOf(s: PowerState) = PowerSyncPolicy.decide(s).mode

    @Test
    fun healthyBatteryUnmeteredIsFull() {
        assertEquals(SyncMode.FULL, modeOf(state(battery = 80)))
    }

    @Test
    fun chargingOnUnmeteredIsFullEvenWhenCritical() {
        assertEquals(SyncMode.FULL, modeOf(state(battery = 5, charging = true)))
    }

    @Test
    fun saverOnUnpluggedDefers() {
        assertEquals(SyncMode.DEFERRED, modeOf(state(battery = 80, saver = true)))
    }

    @Test
    fun saverOnWhileChargingIsFull() {
        assertEquals(SyncMode.FULL, modeOf(state(battery = 50, charging = true, saver = true)))
    }

    @Test
    fun criticalBatteryDefers() {
        assertEquals(SyncMode.DEFERRED, modeOf(state(battery = 10)))
        assertEquals(SyncMode.DEFERRED, modeOf(state(battery = 0)))
    }

    @Test
    fun lowBatteryReduces() {
        assertEquals(SyncMode.REDUCED, modeOf(state(battery = 11)))
        assertEquals(SyncMode.REDUCED, modeOf(state(battery = 20)))
    }

    @Test
    fun aboveLowIsFullAtTwentyOne() {
        assertEquals(SyncMode.FULL, modeOf(state(battery = 21)))
    }

    @Test
    fun unknownBatteryReducesFailSafe() {
        assertEquals(SyncMode.REDUCED, modeOf(state(battery = PowerState.UNKNOWN_BATTERY)))
    }

    @Test
    fun invalidBatteryLevelsAreRefusedAsUnknown() {
        val low = PowerSyncPolicy.decide(state(battery = -5))
        val high = PowerSyncPolicy.decide(state(battery = 101))
        assertEquals(SyncMode.REDUCED, low.mode)
        assertEquals(SyncMode.REDUCED, high.mode)
        assertTrue(low.reason.contains("invalid"))
    }

    @Test
    fun meteredNetworkReducesWhenNotCharging() {
        assertEquals(SyncMode.REDUCED, modeOf(state(battery = 80, metered = true)))
    }

    @Test
    fun meteredWhileChargingIsNotFull() {
        assertEquals(SyncMode.REDUCED, modeOf(state(battery = 80, charging = true, metered = true)))
    }

    @Test
    fun saverOnBeatsMetered() {
        assertEquals(SyncMode.DEFERRED, modeOf(state(battery = 80, saver = true, metered = true)))
    }

    @Test
    fun everyDecisionHasReason() {
        val samples = listOf(
            state(), state(battery = 5), state(charging = true), state(metered = true),
            state(battery = PowerState.UNKNOWN_BATTERY), state(battery = -2),
        )
        samples.forEach { assertTrue(PowerSyncPolicy.decide(it).reason.isNotBlank()) }
    }
}
