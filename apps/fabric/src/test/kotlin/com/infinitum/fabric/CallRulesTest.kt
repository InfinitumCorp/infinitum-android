package com.infinitum.fabric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallRulesTest {

    @Test
    fun voiceCallStartsRingingWithoutVideo() {
        assertEquals(CallState.Ringing("Ana", video = false), CallRules.start("Ana", video = false))
    }

    @Test
    fun acceptingVideoCallTurnsCameraOn() {
        val connected = CallRules.accept(CallRules.start("Ana", video = true))
        assertEquals(CallState.Connected("Ana", video = true, muted = false, cameraOn = true), connected)
    }

    @Test
    fun acceptingVoiceCallKeepsCameraOff() {
        val connected = CallRules.accept(CallRules.start("Ana", video = false)) as CallState.Connected
        assertEquals(false, connected.cameraOn)
    }

    @Test
    fun declineEndsRingingCall() {
        assertEquals(CallState.Ended("Ana"), CallRules.decline(CallRules.start("Ana", video = false)))
    }

    @Test
    fun muteOnlyWorksWhileConnected() {
        val ringing = CallRules.start("Ana", video = false)
        assertEquals(ringing, CallRules.toggleMute(ringing))
        val connected = CallRules.accept(ringing)
        val muted = CallRules.toggleMute(connected) as CallState.Connected
        assertTrue(muted.muted)
    }

    @Test
    fun cameraOnlyTogglesOnConnectedVideoCall() {
        val voice = CallRules.accept(CallRules.start("Ana", video = false))
        assertEquals(voice, CallRules.toggleCamera(voice))
        val video = CallRules.accept(CallRules.start("Ana", video = true))
        val off = CallRules.toggleCamera(video) as CallState.Connected
        assertEquals(false, off.cameraOn)
    }

    @Test
    fun hangUpEndsConnectedCall() {
        val connected = CallRules.accept(CallRules.start("Ana", video = true))
        assertEquals(CallState.Ended("Ana"), CallRules.hangUp(connected))
    }

    @Test
    fun idleIgnoresAllActions() {
        assertEquals(CallState.Idle, CallRules.accept(CallState.Idle))
        assertEquals(CallState.Idle, CallRules.hangUp(CallState.Idle))
        assertEquals(CallState.Idle, CallRules.toggleMute(CallState.Idle))
    }
}
