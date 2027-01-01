package auk.dialer.vroot.controller.journal

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import auk.dialer.vroot.BuildConfig
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Everything that happens in the app and what the phone does around it, in plain words, for a tester
 * to copy from the settings and send: enough to find the cause of a problem without asking again.
 *
 * Neither names, numbers, texts nor file names ever go in, only what kind of thing they are. A line
 * is written by the code, never taken from what the user or an address book holds; [masked] is only
 * there in case one lets something through all the same.
 *
 * Kept in files, as the phone may end the app at any time, and out of the public builds, where every
 * call to it is left out by the compiler.
 */
object Journal {
    private const val TAG = "AukJournal"
    private const val FILE_BYTES = 100_000L

    // GitHub refuses a comment of more than 65,536 characters: some are left for what goes with it.
    private const val COPIED_CHARS = 60_000

    private val LineTime = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.ROOT)

    // Null where the journal is not kept: in the process Shizuku runs, or before the app has started.
    private var application: Application? = null
    private val writer: ExecutorService by lazy {
        Executors.newSingleThreadExecutor { Thread(it, TAG).apply { priority = Thread.MIN_PRIORITY } }
    }

    private var lastEvent = ""
    private var repeats = 0
    private var lastAt = 0L
    private var lastDay: LocalDate? = null

    fun start(app: Application) {
        if (!BuildConfig.DEBUG_TOOLS) return
        application = app
        keepCrashes()
        PhoneWatch.start(app)
    }

    /** Notes [event], built only where the journal is kept. */
    inline fun note(event: () -> String) {
        if (BuildConfig.DEBUG_TOOLS) write(event())
    }

    /** Notes that [what] failed, with the kind of [error] and where in the app it came from. */
    inline fun failed(error: Throwable, what: () -> String) {
        // Work called off, as when its screen closes, is no failure.
        if (BuildConfig.DEBUG_TOOLS && error !is CancellationException) write("${what()} FAILED: ${describe(error)}")
    }

    /** Has the phone's state noted closely for as long as [reason] stands: a call, or one waited for. */
    internal inline fun follow(reason: String, stands: Boolean) {
        if (BuildConfig.DEBUG_TOOLS) PhoneWatch.follow(reason, stands)
    }

    fun write(event: String) {
        if (!BuildConfig.DEBUG_TOOLS) return
        val app = application
        val line = masked(event)
        Log.d(TAG, line)
        if (app == null) return
        val at = System.currentTimeMillis()
        writer.execute { append(app, at, line) }
    }

    /** The journal ready to paste in a GitHub comment, folded there under one line. Blocking. */
    fun forGitHub(app: Context): String {
        val title = "AukDialer ${BuildConfig.VERSION_NAME} journal, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
        val head = "<details>\n<summary>$title</summary>\n\n```text\n"
        val foot = "\n```\n\n</details>\n"
        val report = PhoneReport.build(app)
        val lines = onWriter {
            settleRepeats(app)
            readAll(app)
        }
        val cut = "(older lines left out)\n"
        val room = COPIED_CHARS - head.length - foot.length - report.length - cut.length - 1
        val kept = if (lines.length <= room) {
            lines
        } else {
            cut + lines.takeLast(room).substringAfter('\n')
        }
        return head + (report + "\n" + kept).replace("```", "'''") + foot
    }

    private fun <T> onWriter(block: () -> T): T = writer.submit(block).get()

    private fun append(app: Context, at: Long, event: String) {
        // The same thing over and over takes one line, which tells how often and until when.
        if (event == lastEvent) {
            repeats++
            lastAt = at
            return
        }
        settleRepeats(app)
        val moment = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        val day = moment.toLocalDate()
        if (day != lastDay) {
            lastDay = day
            put(app, "\n--- $day ---")
        }
        put(app, "\n${LineTime.format(moment)} $event")
        lastEvent = event
    }

    private fun settleRepeats(app: Context) {
        if (repeats > 0) {
            put(app, " (${repeats + 1} times, last at ${LineTime.format(Instant.ofEpochMilli(lastAt).atZone(ZoneId.systemDefault()))})")
        }
        repeats = 0
        lastEvent = ""
    }

    private fun put(app: Context, text: String) {
        try {
            val file = file(app)
            if (file.length() > FILE_BYTES) file.renameTo(olderFile(app))
            file.appendText(text)
        } catch (e: IOException) {
            Log.d(TAG, "not kept", e)
        }
    }

    private fun readAll(app: Context): String =
        listOf(olderFile(app), file(app)).filter(File::exists).joinToString("") { it.readText() }.trim()

    // Where a phone just started, not unlocked yet, can already write.
    private fun directory(app: Context) = app.createDeviceProtectedStorageContext().noBackupFilesDir

    private fun file(app: Context) = File(directory(app), "journal")

    private fun olderFile(app: Context) = File(directory(app), "journal.older")

    /** Has a crash end up in the journal before the app is gone. */
    private fun keepCrashes() {
        val system = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            write("CRASH on the thread ${thread.name}: ${describe(error, CRASH_FRAMES)}")
            try {
                writer.submit {}.get(CRASH_WAIT_MS, TimeUnit.MILLISECONDS)
            } catch (e: TimeoutException) {
                Log.d(TAG, "crash not kept", e)
            } finally {
                system?.uncaughtException(thread, error)
            }
        }
    }

    private const val CRASH_FRAMES = 30
    private const val CRASH_WAIT_MS = 1000L
}

/** Notes why [what] failed, if it did. */
inline fun <T> Result<T>.noted(what: () -> String): Result<T> = onFailure { Journal.failed(it, what) }
