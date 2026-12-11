package com.infinitum.throne

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusSession
import com.infinitum.core.auth.PendingAuthorization
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device check of [AndroidSessionStore] against real SharedPreferences. It uses its own prefs
 * file, never the app's session file, so the person's sign-in on the test phone is not touched.
 * The values are dummies, not real tokens.
 */
@RunWith(AndroidJUnit4::class)
class SessionStoreDeviceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var store: AndroidSessionStore

    @Before
    fun setUp() {
        context.deleteSharedPreferences(PREFS)
        store = AndroidSessionStore(context, prefsName = PREFS)
    }

    @After
    fun tearDown() {
        context.deleteSharedPreferences(PREFS)
    }

    @Test
    fun savedSessionLoadsBack() {
        val session = CumulusSession(
            accessToken = "dummy-access",
            idToken = "dummy-id",
            email = "person@example.com",
            expiresAtMillis = 1_234_567L,
        )
        store.save(session)
        assertEquals(session, AndroidSessionStore(context, prefsName = PREFS).load())
    }

    @Test
    fun clearSignsOut() {
        store.save(CumulusSession("dummy-access", null, null, 0L))
        store.clear()
        assertNull(store.load())
    }

    @Test
    fun pendingAuthorizationIsWrittenAtOnceAndClearedAlone() {
        store.save(CumulusSession("dummy-access", null, null, 0L))
        val pending = PendingAuthorization("dummy-state", "dummy-verifier", 42L)
        store.savePending(pending)
        assertEquals(pending, AndroidSessionStore(context, prefsName = PREFS).loadPending())

        store.clearPending()
        assertNull(store.loadPending())
        assertEquals("dummy-access", store.load()?.accessToken)
    }

    @Test
    fun wrongTypedSessionValueSignsOutInsteadOfCrashing() {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("access_token", "dummy-access")
            .putString("expires_at", "not a number")
            .commit()
        assertNull(store.load())
        assertNull(AndroidSessionStore(context, prefsName = PREFS).load())
    }

    @Test
    fun wrongTypedPendingValueIsDropped() {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("pending_state", "dummy-state")
            .putString("pending_verifier", "dummy-verifier")
            .putString("pending_created_at", "not a number")
            .commit()
        assertNull(store.loadPending())
        assertNull(store.loadPending())
    }

    private companion object {
        const val PREFS = "session_store_device_test"
    }
}
