package com.infinitum.throne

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
 * On-device check of [ThroneSettingsStore] against real SharedPreferences. The store has one fixed
 * file, so whatever the test phone had there is copied first and written back afterwards.
 */
@RunWith(AndroidJUnit4::class)
class ThroneSettingsStoreDeviceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private lateinit var saved: Map<String, *>

    @Before
    fun setUp() {
        saved = HashMap(prefs.all)
        prefs.edit().clear().commit()
    }

    @After
    fun tearDown() {
        val editor = prefs.edit().clear()
        saved.forEach { (key, value) ->
            @Suppress("UNCHECKED_CAST")
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(key, value as Set<String>)
            }
        }
        editor.commit()
    }

    @Test
    fun emptyFileLoadsDefaults() {
        assertEquals(ThroneSettings(), ThroneSettingsStore(context).load())
    }

    @Test
    fun savedSettingsLoadBackInANewStore() {
        val settings = ThroneSettings(hiddenTileIds = setOf("veil", "fabric"), vpnPreferred = true)
        ThroneSettingsStore(context).save(settings)
        // apply() is asynchronous on disk but the in-memory prefs are shared, so a new store sees it.
        assertEquals(settings, ThroneSettingsStore(context).load())
    }

    @Test
    fun wrongTypedValuesFallBackToDefaultsInsteadOfCrashing() {
        prefs.edit()
            .putString("hidden_tiles", "veil")
            .putString("vpn_preferred", "yes")
            .commit()
        assertEquals(ThroneSettings(), ThroneSettingsStore(context).load())
    }

    private companion object {
        const val PREFS = "throne_settings"
    }
}
