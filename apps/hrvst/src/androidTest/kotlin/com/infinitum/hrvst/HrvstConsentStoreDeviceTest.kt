package com.infinitum.hrvst

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device check of [SharedPrefsHrvstConsentStore] against real SharedPreferences. The store has one fixed file,
 * so the consent answers the test phone had are copied first and written back afterwards.
 */
@RunWith(AndroidJUnit4::class)
class HrvstConsentStoreDeviceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs: SharedPreferences = context.getSharedPreferences("hrvst_consent", Context.MODE_PRIVATE)
    private lateinit var saved: Map<String, *>

    @Before
    fun setUp() {
        saved = HashMap(prefs.all)
        prefs.edit().clear().commit()
    }

    @After
    fun tearDown() {
        val editor = prefs.edit().clear()
        saved.forEach { (key, value) -> if (value is Boolean) editor.putBoolean(key, value) }
        editor.commit()
    }

    @Test
    fun savedAnswersLoadBackInANewStore() {
        val answers = mapOf(CaptureScope.GlassesCamera to true, CaptureScope.Microphone to false)
        SharedPrefsHrvstConsentStore(context).save(answers)
        assertEquals(answers, SharedPrefsHrvstConsentStore(context).load())
    }

    @Test
    fun saveReplacesInsteadOfKeepingAnOldGrant() {
        SharedPrefsHrvstConsentStore(context).save(mapOf(CaptureScope.GlassesCamera to true, CaptureScope.Microphone to true))
        SharedPrefsHrvstConsentStore(context).save(mapOf(CaptureScope.Microphone to false))
        assertEquals(mapOf(CaptureScope.Microphone to false), SharedPrefsHrvstConsentStore(context).load())
    }

    @Test
    fun clearForgetsEveryAnswer() {
        SharedPrefsHrvstConsentStore(context).save(mapOf(CaptureScope.GlassesCamera to true))
        SharedPrefsHrvstConsentStore(context).clear()
        assertEquals(emptyMap<CaptureScope, Boolean>(), SharedPrefsHrvstConsentStore(context).load())
    }

    @Test
    fun wrongTypedValueLoadsAsUndecidedInsteadOfCrashing() {
        prefs.edit().putString(CaptureScope.GlassesCamera.name, "yes").commit()
        assertEquals(emptyMap<CaptureScope, Boolean>(), SharedPrefsHrvstConsentStore(context).load())
    }
}
