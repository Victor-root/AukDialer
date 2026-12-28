package auk.dialer.vroot.controller.journal

import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.JournalRule
import auk.dialer.vroot.testing.app
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class JournalTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val journal = JournalRule()

    private val directory: File get() = app.createDeviceProtectedStorageContext().noBackupFilesDir

    /** Notes [event] as if it were [at]. */
    private fun note(event: String, at: LocalDateTime) = ReflectionHelpers.callInstanceMethod<Unit>(
        Journal, "append", from(android.content.Context::class.java, app),
        from(Long::class.javaPrimitiveType, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()), from(String::class.java, event)
    )

    @Test
    fun eachEventTakesALineWithItsTimeUnderItsDay() {
        journal.copied
        val day = LocalDate.of(2025, 3, 9)
        note("one", day.atTime(23, 59, 58, 7_000_000))
        note("two", day.atTime(23, 59, 59))
        note("three", day.plusDays(1).atTime(0, 0, 1))
        val text = journal.copied
        assertTrue(text, "\n--- 2025-03-09 ---\n23:59:58.007 one\n23:59:59.000 two\n--- 2025-03-10 ---\n00:00:01.000 three\n" in text)
    }

    @Test
    fun theSameThingOverAndOverTakesOneLine() {
        journal.copied
        val day = LocalDate.of(2025, 3, 9)
        note("knock", day.atTime(8, 0, 0))
        note("knock", day.atTime(8, 0, 1))
        note("knock", day.atTime(8, 0, 2, 500_000_000))
        note("door", day.atTime(8, 0, 3))
        note("knock", day.atTime(8, 0, 4))
        note("knock", day.atTime(8, 0, 5))
        val text = journal.copied
        assertTrue(text, "08:00:00.000 knock (3 times, last at 08:00:02.500)\n08:00:03.000 door\n08:00:04.000 knock (2 times, last at 08:00:05.000)\n" in text)
        // Read, it is told already: the next one starts a line of its own.
        note("knock", day.atTime(8, 0, 6))
        assertTrue("(2 times, last at 08:00:05.000)\n08:00:06.000 knock\n" in journal.copied)
    }

    @Test
    fun itIsReadyToBePastedInAComment() {
        Journal.note { "something with ``` in it" }
        val text = journal.copied
        assertTrue(text, text.startsWith("<details>\n<summary>AukDialer ${BuildConfig.VERSION_NAME} journal, "))
        assertTrue(text, text.endsWith("\n```\n\n</details>\n"))
        assertEquals("one block and nothing that would close it", 2, text.split("```").size - 1)
        assertTrue("something with ''' in it" in text)
        assertTrue("the phone is told first", text.indexOf("\nphone: ") in 1 until text.indexOf("something with"))
    }

    @Test
    fun aLongOneStaysShortEnoughForGitHubAndSmallOnThePhone() {
        repeat(6_000) { Journal.note { "event $it, with enough said of it to fill the file in the end" } }
        val text = journal.copied
        assertTrue("${text.length}", text.length in 55_000..60_000)
        assertTrue("event 5999, " in text)
        assertTrue("event 5500, " in text)
        assertFalse("event 100, " in text)
        val lines = text.substringAfter("(older lines left out)\n").lines()
        assertTrue("cut in the middle of a line: ${lines.first()}", Regex("""\d\d:\d\d:\d\d\.\d{3} event \d+, .*""").matches(lines.first()))
        assertTrue("the older lines are left out and it is not said", "(older lines left out)\n" in text)
        val sizes = listOf("journal", "journal.older").map { File(directory, it).length() }
        assertTrue("$sizes", sizes.all { it in 1..101_000 })
    }

    @Test
    fun theOlderFileIsReadBeforeTheNewOne() {
        repeat(1_700) { Journal.note { "event $it, with enough said of it to fill the file in the end" } }
        journal.copied
        assertTrue(File(directory, "journal.older").exists())
        File(directory, "journal").writeText("\nnew")
        File(directory, "journal.older").writeText("\nolder")
        assertTrue(journal.copied, "\nolder\nnew\n```" in journal.copied)
    }

    @Test
    fun aShortOneIsWhole() {
        Journal.note { "the first thing" }
        assertFalse("left out" in journal.copied)
        assertTrue("the first thing" in journal.lines)
    }

    @Test
    fun itOutlivesTheApp() {
        Journal.note { "before it was killed" }
        journal.copied
        journal.startOver(app)
        Journal.note { "after" }
        val lines = journal.lines
        assertEquals("=== app process started, ${BuildConfig.VERSION_NAME} ===", lines.first())
        assertEquals("$lines", listOf("before it was killed", "after"), lines.filterNot { it.startsWith("phone: ") || it.startsWith("===") })
    }

    @Test
    fun nothingIsKeptWhereItWasNotStarted() {
        journal.copied
        journal.startOver(null)
        Journal.note { "in another process" }
        assertFalse("in another process" in journal.copied)
    }

    @Test
    fun whatNamesSomeoneIsTakenOutOfALineAllTheSame() {
        Journal.note { "call from +33 6 12 34 56 78, tel:0612345678, alice@example.org" }
        assertTrue("call from #, tel:…, …@…" in journal.lines)
    }

    @Test
    fun aFailureIsToldWithItsKindAndPlaceButNotItsWords() {
        Journal.failed(IOException("Alice Martin.m4a could not be read")) { "recording" }
        val line = journal.lines.single { "recording" in it }
        assertTrue(line, line.startsWith("recording FAILED: IOException at "))
        assertTrue(line, "JournalTest" in line)
        assertFalse(line, "Alice" in line)
    }

    @Test
    fun workCalledOffIsNoFailure() {
        Journal.failed(CancellationException("screen closed")) { "recording" }
        assertFalse(journal.lines.any { "recording" in it })
    }

    @Test
    fun aResultIsNotedOnlyWhenItFailed() {
        assertEquals(3, runCatching { 3 }.noted { "fine" }.getOrNull())
        assertTrue(runCatching { error("no") }.noted { "wrong" }.isFailure)
        val lines = journal.lines
        assertFalse(lines.any { "fine" in it })
        assertTrue(lines.any { it.startsWith("wrong FAILED: IllegalStateException \"no\" at ") })
    }

    @Test
    fun aCrashIsKeptBeforeThePhoneTakesTheAppAway() {
        var fileThen: String? = null
        var crashed: Pair<Thread, Throwable>? = null
        journal.onCrash = { thread, error ->
            fileThen = File(directory, "journal").readText()
            crashed = thread to error
        }
        val thread = Thread({}, "worker")
        val error = IllegalStateException("Not attached", IOException("disk"))
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(thread, error)
        assertTrue(fileThen, "CRASH on the thread worker: IllegalStateException \"Not attached\" at " in fileThen!!)
        assertTrue(fileThen, "; caused by IOException at " in fileThen!!)
        assertEquals("the phone is left to do what it does with a crash", thread to error, crashed)
    }

    @Test
    fun aPhoneThatRefusesToKeepItIsNoCrash() {
        journal.copied
        File(directory, "journal").delete()
        File(directory, "journal").mkdir()
        Journal.note { "lost" }
        val file = File(directory, "journal")
        assertTrue(file.isDirectory)
        file.delete()
        Journal.note { "kept" }
        assertTrue("kept" in journal.lines)
    }
}
