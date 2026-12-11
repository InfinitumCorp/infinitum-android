package com.infinitum.firmwallet

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device smoke test. Opens the real activity (signed out, so the Cumulus ID sign-in screen),
 * then walks it through the lifecycle changes people cause every day: a rotation or theme change
 * (recreate) and a trip to the background and back (onStop, then onStart and its session checks).
 * A crash at any step fails the test. Nothing is tapped and no account is used.
 */
@RunWith(AndroidJUnit4::class)
class FirmWalletActivitySmokeTest {

    @Test
    fun launchesToResumed() {
        ActivityScenario.launch(FirmWalletActivity::class.java).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test
    fun survivesRecreate() {
        ActivityScenario.launch(FirmWalletActivity::class.java).use { scenario ->
            scenario.recreate()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test
    fun survivesBackgroundAndReturn() {
        ActivityScenario.launch(FirmWalletActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.CREATED)
            assertEquals(Lifecycle.State.CREATED, scenario.state)
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }
}
