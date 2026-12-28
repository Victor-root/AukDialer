package auk.dialer.vroot.testing

import android.os.Looper
import auk.dialer.vroot.appModule
import auk.dialer.vroot.controller.util.CallBackgroundStore
import auk.dialer.vroot.modal.db.AukDatabase
import org.junit.rules.ExternalResource
import org.koin.android.ext.koin.androidContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.util.ReflectionHelpers

/** The app as it is wired once started, with its own database, on the phone's fake contacts and call log. */
class AppRule : ExternalResource(), KoinComponent {
    lateinit var contacts: FakeContactsProvider
        private set
    lateinit var calls: FakeCallLogProvider
        private set
    lateinit var voicemails: FakeVoicemailProvider
        private set

    override fun before() {
        contacts = FakeContactsProvider.install()
        calls = FakeCallLogProvider.install()
        voicemails = FakeVoicemailProvider.install()
        // Android gives an empty list where Robolectric gives none at all.
        ShadowContentResolver.setSyncAdapterTypes(emptyArray())
        forgetCallBackgrounds()
        startKoin {
            androidContext(app)
            modules(appModule)
        }
    }

    /** The one part of the app that remembers things for the whole life of its process. */
    private fun forgetCallBackgrounds() {
        ReflectionHelpers.setField(CallBackgroundStore, "cachedPrefs", null)
        ReflectionHelpers.setField(CallBackgroundStore, "lastPruneAt", 0L)
        for (map in listOf("fileState", "missStrikes")) ReflectionHelpers.getField<MutableMap<*, *>>(CallBackgroundStore, map).clear()
    }

    override fun after() {
        shadowOf(Looper.getMainLooper()).idle()
        get<AukDatabase>().close()
        stopKoin()
    }

    /** Lets what the app does in the background reach the screen, until [done]. */
    fun waitUntil(what: String, done: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (!done()) {
            check(System.nanoTime() < deadline) { "still waiting for: $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
    }
}
