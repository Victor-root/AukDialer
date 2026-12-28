package auk.dialer.vroot.controller

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ContentValues
import android.os.UserManager
import android.provider.CallLog.Calls
import androidx.work.Configuration
import androidx.work.ListenableWorker.Result
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import auk.dialer.vroot.controller.util.BlockedNumbersManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeBlockedNumberProvider
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class BlockedNumbersTest {
    @get:Rule
    val auk = AppRule()

    private lateinit var blocked: FakeBlockedNumberProvider
    private lateinit var prefs: PreferenceManager
    private val notifications get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
    private val watches get() = WorkManager.getInstance(app).getWorkInfosForUniqueWork("auk.blocked_calls.watch").get().filterNot { it.state.isFinished }

    @Before
    fun setUp() {
        blocked = FakeBlockedNumberProvider.install()
        prefs = auk.get()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app, Configuration.Builder().setExecutor(SynchronousExecutor()).setTaskExecutor(SynchronousExecutor()).build()
        )
        grant(Manifest.permission.READ_CALL_LOG)
    }

    // The list

    @Test
    fun aNumberIsBlockedOnceAndUnblocked() {
        assertFalse(BlockedNumbersManager.isBlocked(app, "0612345678"))
        assertTrue(BlockedNumbersManager.block(app, "0612345678"))
        assertTrue(BlockedNumbersManager.isBlocked(app, "+33612345678"))
        assertTrue(BlockedNumbersManager.block(app, "+33612345678"))
        assertEquals(listOf("0612345678"), BlockedNumbersManager.getAll(app).map { it.originalNumber })
        assertTrue(BlockedNumbersManager.unblock(app, "0612345678"))
        assertTrue(BlockedNumbersManager.getAll(app).isEmpty())
    }

    @Test
    fun aNumberIsUnblockedFromItsRow() {
        BlockedNumbersManager.block(app, "0612345678")
        BlockedNumbersManager.block(app, "0700000000")
        val (first, second) = BlockedNumbersManager.getAll(app)
        assertTrue(BlockedNumbersManager.unblockById(app, first.id))
        assertEquals(listOf(second), BlockedNumbersManager.getAll(app))
        assertFalse("already gone", BlockedNumbersManager.unblockById(app, first.id))
    }

    @Test
    fun noNumberCanNeitherBeBlockedNorBeSo() {
        for (none in listOf(null, "", " ")) {
            assertFalse(BlockedNumbersManager.block(app, none))
            assertFalse(BlockedNumbersManager.isBlocked(app, none))
            assertFalse(BlockedNumbersManager.unblock(app, none))
        }
        assertTrue(BlockedNumbersManager.getAll(app).isEmpty())
    }

    @Test
    fun aRefusalIsToldAndCrashesNothing() {
        assertTrue(BlockedNumbersManager.canBlockNumbers(app))
        blocked.canBlock = false
        assertFalse(BlockedNumbersManager.canBlockNumbers(app))
        blocked.refusesInserts = true
        assertFalse(BlockedNumbersManager.block(app, "0612345678"))
        blocked.refused = true
        assertFalse(BlockedNumbersManager.canBlockNumbers(app))
        assertFalse(BlockedNumbersManager.isBlocked(app, "0612345678"))
        assertFalse(BlockedNumbersManager.block(app, "0612345678"))
        assertFalse(BlockedNumbersManager.unblock(app, "0612345678"))
        assertFalse(BlockedNumbersManager.unblockById(app, 1))
        assertTrue(BlockedNumbersManager.getAll(app).isEmpty())
    }

    // The notification of a blocked call

    private fun log(number: String, date: Long, type: Int = Calls.BLOCKED_TYPE, presentation: Int = Calls.PRESENTATION_ALLOWED, reason: Int = Calls.BLOCK_REASON_BLOCKED_NUMBER) {
        app.contentResolver.insert(Calls.CONTENT_URI, ContentValues().apply {
            put(Calls.NUMBER, number); put(Calls.DATE, date); put(Calls.TYPE, type); put(Calls.NUMBER_PRESENTATION, presentation); put(Calls.BLOCK_REASON, reason)
        })
    }

    private fun look() = assertEquals(Result.success(), TestWorkerBuilder.from(app, BlockedCallWorker::class.java).build().doWork())
    private fun texts() = notifications.map { it.extras.getString(Notification.EXTRA_TEXT) }
    private val now get() = System.currentTimeMillis()

    @Test
    fun aCallBlockedSinceTheWatchStartedIsToldOnce() {
        log("0700000000", now - 60_000)
        BlockedCallWorker.schedule(app, prefs)
        assertEquals(WorkInfo.State.ENQUEUED, watches.single().state)
        look()
        assertTrue("old news", notifications.isEmpty())

        log("0612345678", now + 1000)
        look()
        val channel = app.getSystemService(NotificationManager::class.java).getNotificationChannel(notifications.single().channelId)
        assertEquals("shown without a sound", NotificationManager.IMPORTANCE_LOW, channel.importance)
        assertTrue(texts().single()!!, "06 12 34 56 78" in texts().single()!!)
        app.getSystemService(NotificationManager::class.java).cancelAll()
        look()
        assertTrue("not told twice", notifications.isEmpty())
    }

    @Test
    fun aCallBlockedBeforeTheFirstLookIsToldToo() {
        BlockedCallWorker.schedule(app, prefs)
        Thread.sleep(2)
        log("0612345678", now)
        Thread.sleep(2)
        look()
        assertEquals(1, notifications.size)
    }

    @Test
    fun onlyBlockedCallsAreToldAndNotThoseOfAnotherAppsFilter() {
        BlockedCallWorker.schedule(app, prefs)
        log("0611111111", now + 1000, type = Calls.MISSED_TYPE)
        log("0622222222", now + 1000, reason = Calls.BLOCK_REASON_CALL_SCREENING_SERVICE)
        log("", now + 1000, presentation = Calls.PRESENTATION_RESTRICTED, reason = Calls.BLOCK_REASON_RESTRICTED_NUMBER)
        look()
        assertEquals(1, notifications.size)
        assertTrue("Numéro masqué" in texts().single()!!)
    }

    @Test
    fun severalBlockedCallersEachHaveTheirNotification() {
        BlockedCallWorker.schedule(app, prefs)
        log("0611111111", now + 1000)
        log("0622222222", now + 2000)
        look()
        assertEquals(2, notifications.size)
    }

    @Test
    fun screenshotModeMasksTheNumberTold() {
        prefs.setBoolean(PreferenceManager.KEY_SCREENSHOT_MODE, true)
        BlockedCallWorker.schedule(app, prefs)
        log("0612345678", now + 1000)
        look()
        assertTrue("•• •• •• •• 78" in texts().single()!!)
    }

    @Test
    fun turnedOffNothingIsWatchedNorTold() {
        BlockedCallWorker.schedule(app, prefs)
        prefs.setBoolean(PreferenceManager.KEY_BLOCK_NOTIFICATION, false)
        BlockedCallWorker.schedule(app, prefs)
        assertTrue(watches.isEmpty())
        log("0612345678", now + 1000)
        look()
        assertTrue(notifications.isEmpty())
        assertTrue(watches.isEmpty())

        app.contentResolver.delete(Calls.CONTENT_URI, null, null)
        Thread.sleep(2)
        log("0633333333", now)
        Thread.sleep(2)
        prefs.setBoolean(PreferenceManager.KEY_BLOCK_NOTIFICATION, true)
        BlockedCallWorker.schedule(app, prefs)
        look()
        assertTrue("what was blocked meanwhile is old news", notifications.isEmpty())
    }

    @Test
    fun theWatchStartsAgainAfterEachLook() {
        assertTrue(watches.isEmpty())
        look()
        assertEquals(1, watches.size)
        val before = watches.map { it.id }
        BlockedCallWorker.schedule(app, prefs)
        assertEquals("the app's next start leaves it as it is", before, watches.map { it.id })
    }

    @Test
    fun withoutTheRightToReadTheCallsNothingIsLost() {
        BlockedCallWorker.schedule(app, prefs)
        shadowOf(app).denyPermissions(Manifest.permission.READ_CALL_LOG)
        log("0612345678", now + 1000)
        look()
        assertTrue(notifications.isEmpty())
        grant(Manifest.permission.READ_CALL_LOG)
        look()
        assertEquals(1, notifications.size)
    }

    @Test
    fun beforeTheFirstUnlockTheWatchWaits() {
        shadowOf(app.getSystemService(UserManager::class.java)).setUserUnlocked(false)
        BlockedCallWorker.schedule(app, prefs)
        assertTrue(watches.isEmpty())
    }
}
