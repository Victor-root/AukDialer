package auk.dialer.vroot.view.screen

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.IntentCompat
import androidx.core.content.contentValuesOf
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.RecordingLocation
import auk.dialer.vroot.controller.RecordingStorage
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeMediaProvider
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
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
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowToast
import org.robolectric.shadows.util.DataSource
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class RecordingsTabTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var library: FakeMediaProvider
    private lateinit var prefs: PreferenceManager
    private val now = System.currentTimeMillis()
    private val day = 24 * 3_600_000L
    private val players = mutableListOf<MediaPlayer>()
    private val folder get() = RecordingStorage.workingDirectory(app)
    private val told = listOf("Alice Durand", "Bob Martin", "04 76 00 00 01")

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        library = FakeMediaProvider.install()
        prefs = auk.get()
        prefs.setInt(PreferenceManager.KEY_RECORDING_LOCATION, RecordingLocation.Private.value)
        prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_RECORDINGS)
        ShadowMediaPlayer.setCreateListener { player, _ -> players += player }
    }

    private fun recordCall(caller: String, date: Long, seconds: Int): File {
        val file = File(folder, "${caller}_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(date)}.m4a").apply { writeText("call") }
        val sound = DataSource.toDataSource(app, Uri.fromFile(file))
        ShadowMediaMetadataRetriever.addMetadata(sound, MediaMetadataRetriever.METADATA_KEY_DURATION, "${seconds * 1000}")
        ShadowMediaPlayer.addMediaInfo(sound, ShadowMediaPlayer.MediaInfo(seconds * 1000, 0))
        return file
    }
    private fun recordThree() {
        auk.save("Alice Durand", "0612345678")
        recordCall("0612345678", now - day, 65)
        recordCall("Bob_Martin", now - 2 * day, 20)
        recordCall("0476000001", now, 40)
        open("Alice Durand")
    }
    private fun open(first: String) {
        screen.open()
        screen.waitUntil("the recording of $first") { screen.sees(first) }
    }
    private fun callers() = screen.texts().filter(told::contains)

    @Test
    fun recordingsAreUnderTheirDayWithTheirLength() {
        recordThree()
        assertEquals(listOf("04 76 00 00 01", "Alice Durand", "Bob Martin"), callers())
        val texts = screen.texts()
        assertTrue("$texts", texts.indexOf("Aujourd’hui") < texts.indexOf("04 76 00 00 01") && texts.indexOf("Hier") in texts.indexOf("04 76 00 00 01")..texts.indexOf("Alice Durand"))
        assertTrue("$texts", texts.count { "·" in it } == 3)
    }

    @Test
    fun theyCanBeSorted() {
        recordThree()
        fun sortedBy(current: Int, choice: Int): List<String> {
            screen.tap(current)
            screen.tap(choice)
            screen.back()
            return callers()
        }
        screen.tap(R.string.content_desc_show_filters)
        assertEquals(listOf("Bob Martin", "Alice Durand", "04 76 00 00 01"), sortedBy(R.string.call_sort_newest, R.string.call_sort_oldest))
        assertEquals(listOf("Alice Durand", "04 76 00 00 01", "Bob Martin"), sortedBy(R.string.call_sort_oldest, R.string.sort_longest_first))
        assertFalse("no day", screen.sees("Hier"))
        assertEquals(listOf("Alice Durand", "Bob Martin", "04 76 00 00 01"), sortedBy(R.string.sort_longest_first, R.string.call_sort_name))
        assertTrue(screen.sees("A") && screen.sees("#"))
    }

    @Test
    fun aRecordingIsHeardInTheTab() {
        recordCall("Bob_Martin", now, 20)
        open("Bob Martin")
        screen.tap(R.string.playback_play)
        assertTrue(players.single().isPlaying)
        assertTrue("${screen.texts()}", screen.sees("0:20"))
        screen.slideTo(12_000f)
        screen.tap(R.string.playback_pause)
        assertFalse(players.single().isPlaying)
        screen.tap(R.string.playback_route_speaker)
        assertTrue(screen.sees(R.string.playback_route_earpiece))
        screen.tap(R.string.playback_play)
        screen.tap(R.string.nav_contacts)
        screen.tap(R.string.nav_recordings)
        assertFalse("it stopped with the tab", screen.sees(R.string.playback_pause))
        screen.tap(R.string.playback_play)
        screen.leave()
        screen.comeBack()
        screen.waitUntil("the list is back") { screen.sees("Bob Martin") }
        assertFalse("it stopped with the app", screen.sees(R.string.playback_pause))
    }

    @Test
    fun aFileThatCannotBePlayedSaysSo() {
        val file = recordCall("Bob_Martin", now, 20)
        ShadowMediaPlayer.addException(DataSource.toDataSource(app, Uri.fromFile(file)), IOException("broken"))
        open("Bob Martin")
        screen.tap(R.string.playback_play)
        assertEquals(app.getString(R.string.call_recordings_playback_failed), ShadowToast.getTextOfLatestToast())
        assertTrue(screen.sees(R.string.playback_play))
    }

    @Test
    fun oneIsSharedFromItsMenu() {
        recordCall("Bob_Martin", now, 20)
        open("Bob Martin")
        screen.tap(R.string.playback_more_options)
        screen.tap(R.string.call_recordings_share)
        val chooser = shadowApp.nextStartedActivity
        val shared = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals("audio/*", shared.type)
        assertTrue(IntentCompat.getParcelableExtra(shared, Intent.EXTRA_STREAM, Uri::class.java)!!.lastPathSegment!!.startsWith("Bob_Martin"))
    }

    @Test
    fun oneIsDeletedOnceConfirmed() {
        recordThree()
        screen.tap(R.string.playback_more_options, 1)
        screen.tap(R.string.action_delete)
        assertTrue(screen.sees(R.string.call_recordings_delete_title))
        screen.tap(R.string.action_cancel)
        assertEquals(3, folder.listFiles()!!.size)
        screen.tap(R.string.playback_more_options, 1)
        screen.tap(R.string.action_delete)
        screen.tap(R.string.action_delete)
        screen.waitUntil("it is gone") { callers() == listOf("04 76 00 00 01", "Bob Martin") }
        assertEquals(2, folder.listFiles()!!.size)
    }

    @Test
    fun severalAreDeletedTogether() {
        recordThree()
        screen.hold("Alice Durand")
        screen.tap("Bob Martin")
        assertTrue(screen.sees("2"))
        screen.back()
        assertFalse(screen.sees(R.string.content_desc_delete_selected))
        screen.hold("Alice Durand")
        screen.tap("Bob Martin")
        screen.tap("04 76 00 00 01")
        screen.tap("Bob Martin")
        screen.tap(R.string.content_desc_delete_selected)
        screen.tap(R.string.action_delete)
        screen.waitUntil("one is left") { callers() == listOf("Bob Martin") }
        assertFalse(screen.sees(R.string.content_desc_delete_selected))
        assertTrue(folder.listFiles()!!.single().name.startsWith("Bob_Martin"))
    }

    @Test
    fun deletingTheOneHeardStopsIt() {
        recordCall("Bob_Martin", now, 20)
        open("Bob Martin")
        screen.tap(R.string.playback_play)
        screen.hold("Bob Martin")
        screen.tap(R.string.content_desc_delete_selected)
        screen.tap(R.string.action_delete)
        screen.waitUntil("nothing is left") { screen.sees(R.string.call_recordings_empty) }
        assertFalse(players.single().isPlaying)
    }

    /** Leaves a recording in the shared folder, as an install since removed did. */
    private fun recordedBefore(name: String) {
        library.areForeign = true
        val values = contentValuesOf("_display_name" to name, "relative_path" to "Recordings/AukDialer/", "_size" to 4L, "date_modified" to 1L)
        library.insert(MediaStore.Audio.Media.getContentUri("external_primary"), values)
    }

    @Test
    fun theOnesOfAnEarlierInstallAreFoundOnceAllowed() {
        screen.open()
        screen.waitUntil("the empty list") { screen.sees(R.string.call_recordings_empty) }
        screen.tap(R.string.settings_call_recording_previous)
        assertEquals(listOf(Manifest.permission.READ_MEDIA_AUDIO), shadowOf(screen.activity).lastRequestedPermission.requestedPermissions.toList())
        grant(Manifest.permission.READ_MEDIA_AUDIO)
        recordedBefore("Bob_Martin_20261102_141502.m4a")
        screen.answerPermissions(true)
        screen.waitUntil("the earlier one") { callers() == listOf("Bob Martin") }
    }

    @Test
    fun withNothingToFindTheOfferIsGone() {
        grant(Manifest.permission.READ_MEDIA_AUDIO)
        screen.open()
        screen.waitUntil("the empty list") { screen.sees(R.string.call_recordings_empty) }
        assertFalse(screen.sees(R.string.settings_call_recording_previous))
    }

    @Test
    fun androidAsksBeforeOneOfAnEarlierInstallIsDeleted() {
        recordedBefore("Bob_Martin_20261102_141502.m4a")
        open("Bob Martin")
        screen.tap(R.string.playback_more_options)
        screen.tap(R.string.action_delete)
        screen.tap(R.string.action_delete)
        val asked = shadowOf(screen.activity).lastIntentSenderRequest
        asked.send()
        assertEquals(FakeMediaProvider.DELETE_REQUEST, screen.sent().last().action)
        assertTrue("not yet", screen.sees("Bob Martin"))
        library.change("DELETE FROM external_primary")
        shadowOf(screen.activity).callOnActivityResult(asked.requestCode, Activity.RESULT_OK, null)
        screen.waitUntil("it is gone") { screen.sees(R.string.call_recordings_empty) }
    }

    @Test
    fun aRecordingMadeMeanwhileShowsAtTheTop() {
        recordCall("Bob_Martin", now - day, 20)
        open("Bob Martin")
        screen.leave()
        recordCall("0476000001", now, 40)
        screen.comeBack()
        screen.waitUntil("the new one") { screen.sees("04 76 00 00 01") }
        assertEquals(listOf("04 76 00 00 01", "Bob Martin"), callers())
    }
}
