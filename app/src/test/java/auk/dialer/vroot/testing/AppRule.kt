package auk.dialer.vroot.testing

import android.content.ContentProvider
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import auk.dialer.vroot.appModule
import auk.dialer.vroot.controller.callbubble.CallBubble
import auk.dialer.vroot.controller.journal.PhoneWatch
import auk.dialer.vroot.controller.util.CallBackgroundStore
import auk.dialer.vroot.modal.data.CallLine
import auk.dialer.vroot.modal.db.AukDatabase
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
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
    private val telecom = lazy { FakeTelecom() }
    private val models = ViewModelStore()
    /** The calls, once the test asks for them. */
    val phone: FakeTelecom by telecom

    override fun before() {
        contacts = FakeContactsProvider.install()
        calls = FakeCallLogProvider.install()
        voicemails = FakeVoicemailProvider.install()
        // Android gives an empty list where Robolectric gives none at all.
        ShadowContentResolver.setSyncAdapterTypes(emptyArray())
        forgetCallBackgrounds()
        // It would still look for the files it shares in the folders of the test before.
        ReflectionHelpers.getStaticField<MutableMap<*, *>>(FileProvider::class.java, "sCache").clear()
        ReflectionHelpers.setStaticField(Class.forName("auk.dialer.vroot.view.components.SimCallButtonKt"), "lastCallLines", emptyList<CallLine>())
        // The journal watches the phone during a call, on a thread of its own.
        ReflectionHelpers.setField(PhoneWatch, "app", app)
        startKoin {
            androidContext(app)
            modules(appModule)
        }
    }

    /** What the app remembers of call pictures for the whole life of its process. */
    private fun forgetCallBackgrounds() {
        ReflectionHelpers.setField(CallBackgroundStore, "cachedPrefs", null)
        ReflectionHelpers.setField(CallBackgroundStore, "lastPruneAt", 0L)
        for (map in listOf("fileState", "missStrikes")) ReflectionHelpers.getField<MutableMap<*, *>>(CallBackgroundStore, map).clear()
    }

    override fun after() {
        if (telecom.isInitialized()) {
            // It outlives its test through the calls it follows, which every test shares.
            ReflectionHelpers.getField<CoroutineScope>(get<CallBubble>(), "scope").cancel()
            phone.close()
            shadowOf(ReflectionHelpers.callInstanceMethod<Handler>(PhoneWatch, "getHandler").looper).idle()
        }
        shadowOf(Looper.getMainLooper()).idle()
        models.clear()
        // What is closed may still be reading: the database is not to go under it.
        rest()
        get<AukDatabase>().close()
        stopKoin()
        listOf(contacts, calls, voicemails).forEach(ContentProvider::shutdown)
    }

    /** Lets the app end what it does in the background, whatever comes of it. */
    fun rest() {
        val deadline = System.nanoTime() + 5_000_000_000
        var quiet = 0
        while (quiet < 5 && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            quiet = if (worksInTheBackground()) 0 else quiet + 1
            Thread.sleep(1)
        }
    }

    /** [model], which ends with the test as it does with its screen. */
    fun <T : ViewModel> keep(model: T): T = model.also { models.put("${models.keys().size}", it) }
    inline fun <reified T : ViewModel> model(): T = keep(get<T>())

    /** Lets what the app does in the background reach the screen, until [done]. */
    fun waitUntil(what: String, done: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (!done()) {
            check(System.nanoTime() < deadline) { "still waiting for: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            Thread.sleep(2)
        }
    }
}

/** Whether the app reads or writes something away from its screen just now. */
fun worksInTheBackground(): Boolean = Thread.getAllStackTraces().any { (thread, stack) ->
    thread.name.startsWith("DefaultDispatcher-worker") && stack.any { it.className.startsWith("auk.dialer.vroot.") }
}
