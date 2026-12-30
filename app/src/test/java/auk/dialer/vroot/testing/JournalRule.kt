package auk.dialer.vroot.testing

import android.app.Application
import android.os.Handler
import android.os.Looper
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.PhoneWatch
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowPausedLooper
import org.robolectric.util.ReflectionHelpers

/** Keeps the journal, as the builds testers have do. After [AppRule], whose settings it watches. */
class JournalRule : ExternalResource() {
    private var systemsOwn: Thread.UncaughtExceptionHandler? = null

    /** What the phone does with a crash, once the journal is done with it. */
    var onCrash: (Thread, Throwable) -> Unit = { _, _ -> }

    private val watcher: Handler get() = ReflectionHelpers.callInstanceMethod(PhoneWatch, "getHandler")

    /** The thread the phone is watched on. */
    val watch: ShadowPausedLooper get() = shadowOf(watcher.looper) as ShadowPausedLooper

    /** Has the phone's state looked at, on that thread as the app does: from another, both could note the same change. */
    fun look() {
        watcher.post(PhoneWatch::noteState)
    }

    override fun before() {
        systemsOwn = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error -> onCrash(thread, error) }
        startOver(null)
        ReflectionHelpers.setField(PhoneWatch, "lastState", "")
        ReflectionHelpers.setField(PhoneWatch, "lastAllowed", null)
        ReflectionHelpers.getField<MutableSet<*>>(PhoneWatch, "followed").clear()
        Journal.start(app)
    }

    /** What it holds, ready to be pasted. */
    val copied: String
        get() {
            shadowOf(Looper.getMainLooper()).idle()
            watch.idle()
            return Journal.forGitHub(app)
        }

    /** What was noted, a line each, without the time, the day and what is told of the phone. */
    val lines: List<String>
        get() = copied.lines().mapNotNull { Regex("""\d\d:\d\d:\d\d\.\d{3} (.*)""").matchEntire(it)?.groupValues?.get(1) }

    /** Remembers nothing of what was noted, as a new process of the app: one it is kept in only if [keeping] is given. */
    fun startOver(keeping: Application?) {
        for ((name, value) in mapOf("application" to keeping, "lastEvent" to "", "repeats" to 0, "lastAt" to 0L, "lastDay" to null)) {
            ReflectionHelpers.setField(Journal, name, value)
        }
    }

    override fun after() {
        watch.idle()
        copied
        startOver(null)
        Thread.setDefaultUncaughtExceptionHandler(systemsOwn)
    }
}
