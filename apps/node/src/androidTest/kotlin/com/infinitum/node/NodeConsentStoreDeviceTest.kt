package com.infinitum.node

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
 * On-device check of [SharedPrefsNodeConsentStore] against real SharedPreferences. The store has one fixed file,
 * so the consent answers the test phone had are copied first and written back afterwards.
 */
@RunWith(AndroidJUnit4::class)
class NodeConsentStoreDeviceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs: SharedPreferences = context.getSharedPreferences("node_consent", Context.MODE_PRIVATE)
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
        val answers = mapOf(NodeScope.NearbyWifi to true, NodeScope.ShareNetwork to false)
        SharedPrefsNodeConsentStore(context).save(answers)
        assertEquals(answers, SharedPrefsNodeConsentStore(context).load())
    }

    @Test
    fun saveReplacesInsteadOfKeepingAnOldGrant() {
        SharedPrefsNodeConsentStore(context).save(mapOf(NodeScope.NearbyWifi to true, NodeScope.ShareNetwork to true))
        SharedPrefsNodeConsentStore(context).save(mapOf(NodeScope.ShareNetwork to false))
        assertEquals(mapOf(NodeScope.ShareNetwork to false), SharedPrefsNodeConsentStore(context).load())
    }

    @Test
    fun clearForgetsEveryAnswer() {
        SharedPrefsNodeConsentStore(context).save(mapOf(NodeScope.NearbyWifi to true))
        SharedPrefsNodeConsentStore(context).clear()
        assertEquals(emptyMap<NodeScope, Boolean>(), SharedPrefsNodeConsentStore(context).load())
    }

    @Test
    fun wrongTypedValueLoadsAsUndecidedInsteadOfCrashing() {
        prefs.edit().putString(NodeScope.NearbyWifi.name, "yes").commit()
        assertEquals(emptyMap<NodeScope, Boolean>(), SharedPrefsNodeConsentStore(context).load())
    }
}
