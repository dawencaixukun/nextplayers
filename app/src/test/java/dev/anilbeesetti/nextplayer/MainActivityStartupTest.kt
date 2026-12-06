package dev.anilbeesetti.nextplayer

import androidx.lifecycle.Lifecycle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.stopKoin
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Launches the real launcher activity against the real Koin graph.
 *
 * The Koin compiler plugin skipped its compile-time graph check for this entry point, so a missing
 * definition or an unregistered navigation entry only shows up on a device: the app opens and dies.
 * This test reproduces that path on the JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "w411dp-h891dp-xhdpi",
    application = NextPlayerApplication::class,
)
class MainActivityStartupTest {

    @Test
    fun launcherActivityReachesResumedState() {
        val application = RuntimeEnvironment.getApplication() as NextPlayerApplication
        if (GlobalContext.getOrNull() == null) {
            application.onCreate()
        }
        assertNotNull(GlobalContext.getOrNull())

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        assertEquals(
            Lifecycle.State.RESUMED,
            activity.lifecycle.currentState,
        )
        controller.pause().stop().destroy()
    }

    @After
    fun tearDown() {
        // Robolectric re-creates NextPlayerApplication per test class in the same JVM; without this
        // the second class hits KoinApplicationAlreadyStartedException inside onCreate.
        if (GlobalContext.getOrNull() != null) {
            stopKoin()
        }
    }
}
