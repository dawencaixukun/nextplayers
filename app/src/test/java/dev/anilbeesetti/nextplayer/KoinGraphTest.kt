package dev.anilbeesetti.nextplayer

import dev.anilbeesetti.nextplayer.core.data.openlist.SecretStore
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListAccountRepository
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListIndexRepository
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.stopKoin
import org.koin.mp.KoinPlatformTools
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Resolves the critical singletons against the real Koin graph.
 *
 * The Koin compiler plugin skipped its compile-time graph check for the startKoin entry point
 * (warning KOIN-W008), so a missing definition would otherwise only surface as a device crash.
 * Keep this list growing as core beans are added.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "w411dp-h891dp-xhdpi",
    application = NextPlayerApplication::class,
)
class KoinGraphTest {

    @Test
    fun criticalSingletonsResolve() {
        val application = RuntimeEnvironment.getApplication() as NextPlayerApplication
        if (GlobalContext.getOrNull() == null) {
            application.onCreate()
        }
        val koin = KoinPlatformTools.defaultContext().get()
        assertNotNull(koin.get<SecretStore>())
        assertNotNull(koin.get<MediaRepository>())
        assertNotNull(koin.get<OpenListAccountRepository>())
        assertNotNull(koin.get<OpenListIndexRepository>())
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
