package auk.dialer.vroot.controller

import android.Manifest
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder.AudioSource
import android.net.Uri
import android.provider.CallLog
import android.telecom.Call
import android.telecom.TelecomManager
import androidx.core.content.contentValuesOf
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeFolderProvider
import auk.dialer.vroot.testing.FakeMediaProvider
import auk.dialer.vroot.testing.FakeRecorder
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.shadowApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.ShadowToast
import org.robolectric.shadows.util.DataSource
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR", shadows = [FakeRecorder::class])
class CallRecordingsTest {
    @get:Rule
    val auk = AppRule()

    private lateinit var prefs: PreferenceManager
    private lateinit var library: FakeMediaProvider
    private lateinit var folder: FakeFolderProvider
    private val working get() = RecordingStorage.workingDirectory(app)

    @Before
    fun setUp() {
        FakeRecorder.forget()
        library = FakeMediaProvider.install()
        folder = FakeFolderProvider.install()
        prefs = auk.get()
        grant(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS)
        keepIn(RecordingLocation.Private)
    }

    private fun keepIn(place: RecordingLocation) = prefs.setInt(PreferenceManager.KEY_RECORDING_LOCATION, place.value)

    private fun record(label: String = "Alice"): Boolean {
        CallRecorder.start(app, label)
        auk.waitUntil("a source is found or given up") { !CallRecorder.isStarting.value }
        return CallRecorder.isRecording.value
    }

    private fun list() = CallRecorder.loadRecordings(app, prefs)
    private fun put(name: String, text: String = "audio") = File(working, name).apply { writeText(text) }

    // Recording

    @Test
    fun aRecordingUsesTheBestSourceThatHasSound() {
        FakeRecorder.refused += AudioSource.VOICE_CALL
        FakeRecorder.loudness[AudioSource.VOICE_COMMUNICATION] = 300
        FakeRecorder.loudness[AudioSource.VOICE_RECOGNITION] = 301
        assertTrue(record())
        assertEquals(listOf(AudioSource.VOICE_CALL, AudioSource.VOICE_COMMUNICATION, AudioSource.VOICE_RECOGNITION), FakeRecorder.tried)
        val file = CallRecorder.stop(app)!!
        assertEquals("audio of ${AudioSource.VOICE_RECOGNITION}", file.readText())
        assertFalse(CallRecorder.isRecording.value)
        assertEquals("the muted one and the kept one", 2, FakeRecorder.stopped)
    }

    @Test
    fun theMicrophoneIsTheLastResortEvenWhenQuiet() {
        assertTrue(record())
        assertEquals(AudioSource.MIC, FakeRecorder.tried.last())
        assertEquals(4, FakeRecorder.tried.size)
        assertNotNull(CallRecorder.stop(app))
    }

    @Test
    fun aRecordingWithoutASoundSaysSoAndIsNotKept() {
        FakeRecorder.loudness[AudioSource.MIC] = 0
        assertTrue(record())
        assertFalse("too early to tell", CallRecorder.hasNoSound.value)
        auk.waitUntil("it is told") { CallRecorder.hasNoSound.value }
        assertNull(CallRecorder.stop(app))
        assertEquals(0, working.listFiles()!!.size)
        assertFalse(CallRecorder.hasNoSound.value)
        assertEquals(app.getString(R.string.call_recording_no_sound_shizuku), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aSoundThatComesLateIsKept() {
        FakeRecorder.loudness[AudioSource.MIC] = 0
        assertTrue(record())
        auk.waitUntil("it is told") { CallRecorder.hasNoSound.value }
        FakeRecorder.loudness[AudioSource.MIC] = 1
        auk.waitUntil("no longer") { !CallRecorder.hasNoSound.value }
        FakeRecorder.loudness[AudioSource.MIC] = 0
        assertNotNull(CallRecorder.stop(app))
        assertNull(ShadowToast.getLatestToast())
    }

    @Test
    fun whenNothingRecordsNoFileIsLeft() {
        FakeRecorder.refused += listOf(AudioSource.VOICE_CALL, AudioSource.VOICE_COMMUNICATION, AudioSource.VOICE_RECOGNITION, AudioSource.MIC)
        assertFalse(record())
        assertEquals(0, working.listFiles()!!.size)
        assertFalse(CallRecorder.usesMicrophone())
        assertNull(CallRecorder.stop(app))
    }

    @Test
    fun aRecordingIsNamedAfterTheCallerAndTheTime() {
        FakeRecorder.loudness[AudioSource.VOICE_CALL] = 5000
        assertTrue(record("Hélène / Durand: \"+33\""))
        val name = CallRecorder.stop(app)!!.name
        assertTrue(name, name.matches(Regex("""Hélène___Durand___\+33__\d{8}_\d{6}\.m4a""")))
        record("")
        assertTrue(CallRecorder.stop(app)!!.name.startsWith("call_"))
        record("x".repeat(100))
        assertTrue(CallRecorder.stop(app)!!.name.startsWith("x".repeat(40) + "_"))
    }

    @Test
    fun stoppingWhileItStartsCallsItOff() {
        CallRecorder.start(app, "Alice")
        assertTrue(CallRecorder.usesMicrophone())
        CallRecorder.start(app, "Bob")
        CallRecorder.stop(app)
        assertFalse(CallRecorder.usesMicrophone())
        val heard = System.currentTimeMillis() + 1000
        auk.waitUntil("the time a source has to be heard is over") { System.currentTimeMillis() > heard }
        assertFalse(CallRecorder.isRecording.value)
        assertEquals("nothing left behind", 0, working.listFiles()!!.size)
        assertTrue("one attempt at most", FakeRecorder.tried.size <= 1)
    }

    @Test
    fun aRecordingThatCannotBeClosedIsThrownAway() {
        FakeRecorder.loudness[AudioSource.VOICE_CALL] = 5000
        assertTrue(record())
        FakeRecorder.failsToStop = true
        assertNull(CallRecorder.stop(app))
        assertEquals(0, working.listFiles()!!.size)
        assertFalse(CallRecorder.isRecording.value)
    }

    @Test
    fun withoutTheMicrophoneNothingStarts() {
        shadowApp.denyPermissions(Manifest.permission.RECORD_AUDIO)
        assertFalse(CallRecorder.canStart(app))
        CallRecorder.start(app, "Alice")
        assertFalse(CallRecorder.usesMicrophone())
        assertTrue(FakeRecorder.tried.isEmpty())
    }

    // Recording on its own during a call

    private fun autoRecord() {
        prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING, true)
        prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING_AUTO, true)
        FakeRecorder.loudness[AudioSource.VOICE_CALL] = 5000
    }

    @Test
    fun anAnsweredCallIsRecordedUntilItEndsWhenAsked() {
        autoRecord()
        auk.get<IContactsRepository>().saveContact(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678")))
        val call = auk.phone.rings("0612345678")
        assertFalse(CallRecorder.usesMicrophone())
        fun keepsTheMicrophone() = auk.phone.service.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE != 0
        assertFalse(keepsTheMicrophone())
        auk.phone.move(call, Call.STATE_ACTIVE)
        auk.waitUntil("it records") { CallRecorder.isRecording.value }
        auk.phone.idle()
        assertTrue("or Android would mute it once the app is left", keepsTheMicrophone())
        auk.phone.end(call)
        assertFalse(CallRecorder.isRecording.value)
        assertTrue(working.listFiles()!!.single().name.startsWith("Alice_"))
    }

    @Test
    fun itGoesOnWhileAnotherCallIsUnderWay() {
        autoRecord()
        val first = auk.phone.talksTo("111")
        auk.waitUntil("it records") { CallRecorder.isRecording.value }
        val second = auk.phone.rings("222")
        auk.phone.end(second)
        assertTrue(CallRecorder.isRecording.value)
        auk.phone.end(first)
        assertFalse(CallRecorder.isRecording.value)
        assertTrue(working.listFiles()!!.single().name.startsWith("111_"))
    }

    @Test
    fun aSecondCallAnsweredDoesNotCutTheFirstOnesRecording() {
        autoRecord()
        val first = auk.phone.talksTo("111")
        auk.waitUntil("it records") { CallRecorder.isRecording.value }
        val second = auk.phone.rings("222")
        auk.phone.move(first, Call.STATE_HOLDING)
        auk.phone.move(second, Call.STATE_ACTIVE)
        auk.rest()
        assertEquals("one file, still the first's", listOf("111"), working.listFiles()!!.map { it.name.substringBefore('_') })
        auk.phone.end(second)
        auk.phone.end(first)
        assertEquals(1, working.listFiles()!!.size)
    }

    @Test
    fun aHiddenCallerIsNamedSo() {
        autoRecord()
        val hidden = auk.phone.call(null, presentation = TelecomManager.PRESENTATION_RESTRICTED)
        auk.phone.move(auk.phone.add(hidden), Call.STATE_ACTIVE)
        auk.waitUntil("it records") { CallRecorder.isRecording.value }
        CallRecorder.stop(app)
        assertTrue("${working.list()!!.toList()}", working.listFiles()!!.single().name.startsWith("Num"))
    }

    @Test
    fun withoutBothSettingsNothingIsRecorded() {
        for ((on, auto) in listOf(false to true, true to false)) {
            prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING, on)
            prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING_AUTO, auto)
            val call = auk.phone.talksTo("111")
            auk.rest()
            assertFalse(CallRecorder.usesMicrophone())
            auk.phone.end(call)
        }
    }

    // Where they are kept

    @Test
    fun recordingsMoveToTheSharedFolder() {
        keepIn(RecordingLocation.Recordings)
        put("Alice_20261101_141502.m4a", "hello")
        list()
        library.scan()
        assertEquals(0, working.listFiles()!!.size)
        assertEquals(listOf("Alice_20261101_141502.m4a", "audio/mp4", "Recordings/AukDialer/", "1", "0"),
            library.rows("SELECT _display_name, mime_type, relative_path, is_recording, is_pending FROM external_primary").single())
        val recording = list().single()
        assertEquals("Alice", recording.caller)
        assertEquals(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse("2026-11-01 14:15:02")!!.time, recording.startedAt)
        assertEquals("hello", app.contentResolver.openInputStream(recording.stored.uri)!!.reader().readText())
        assertTrue(CallRecorder.delete(app, recording))
        assertTrue(list().isEmpty())
        assertFalse("already gone", CallRecorder.delete(app, recording))
    }

    @Test
    @Config(sdk = [30])
    fun beforeAndroid12TheSharedFolderIsInTheMusic() {
        keepIn(RecordingLocation.Recordings)
        put("Alice_20261101_141502.m4a")
        list()
        assertEquals(listOf("Music/AukDialer/", null), library.rows("SELECT relative_path, is_recording FROM external_primary").single())
    }

    @Test
    fun aRecordingThatCannotMoveStaysInTheAppAndInTheList() {
        keepIn(RecordingLocation.Recordings)
        library.refusesInserts = true
        put("Alice_20261101_141502.m4a")
        assertEquals(RecordingLocation.Private, list().single().stored.location)
        assertEquals(1, working.listFiles()!!.size)
        library.refusesInserts = false
        list()
        assertEquals("it moves as soon as it can", 0, working.listFiles()!!.size)
    }

    private fun pickFolder() {
        RecordingStorage.setCustomFolder(app, prefs, folder.address)
        keepIn(RecordingLocation.Custom)
    }

    @Test
    fun recordingsMoveToTheFolderPicked() {
        pickFolder()
        folder.file("notes.txt").writeText("not a recording")
        folder.file("empty.m4a").createNewFile()
        put("Alice_20261101_141502.m4a", "hello")
        val recording = list().single()
        assertEquals(RecordingLocation.Custom, recording.stored.location)
        assertEquals("hello", folder.file("Alice_20261101_141502.m4a").readText())
        assertEquals(0, working.listFiles()!!.size)
        assertTrue(CallRecorder.delete(app, recording))
        assertFalse(folder.file("Alice_20261101_141502.m4a").exists())
        assertEquals("the other files are left alone", 2, folder.files.size)
    }

    @Test
    fun aFullFolderLosesNothing() {
        pickFolder()
        folder.full = true
        put("Alice_20261101_141502.m4a", "hello")
        assertEquals(RecordingLocation.Private, list().single().stored.location)
        assertTrue("no half-written copy", folder.files.isEmpty())
    }

    @Test
    fun aFolderNoLongerAllowedLosesNothingEither() {
        pickFolder()
        app.contentResolver.releasePersistableUriPermission(folder.address, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        assertNull(RecordingStorage.customFolder(app, prefs))
        put("Alice_20261101_141502.m4a", "hello")
        assertEquals(RecordingLocation.Private, list().single().stored.location)
    }

    @Test
    fun pickingAnotherFolderLetsGoOfTheOneBefore() {
        pickFolder()
        val other = Uri.parse("content://org.example.folders/tree/other")
        RecordingStorage.setCustomFolder(app, prefs, folder.address)
        assertEquals("the same one again", folder.address, RecordingStorage.customFolder(app, prefs))
        RecordingStorage.setCustomFolder(app, prefs, other)
        assertEquals(listOf(other), app.contentResolver.persistedUriPermissions.map { it.uri })
        assertEquals(other, RecordingStorage.customFolder(app, prefs))
    }

    @Test
    fun changingThePlaceLosesSightOfNone() {
        keepIn(RecordingLocation.Recordings)
        put("Alice_20261101_141502.m4a")
        list()
        library.scan()
        pickFolder()
        put("Bob_20261102_141502.m4a")
        list()
        keepIn(RecordingLocation.Private)
        put("Carol_20261103_141502.m4a")
        assertEquals("the latest first", listOf("Carol", "Bob", "Alice"), list().map { it.caller })
        assertEquals(3, list().map { it.key }.distinct().size)
    }

    @Test
    fun theOneBeingRecordedIsLeftAlone() {
        FakeRecorder.loudness[AudioSource.VOICE_CALL] = 5000
        record()
        keepIn(RecordingLocation.Recordings)
        put("Bob_20261102_141502.m4a")
        list()
        assertEquals("only the finished one moved", 1, library.rows("SELECT _id FROM external_primary").size)
        CallRecorder.stop(app)
        list()
        assertEquals(2, library.rows("SELECT _id FROM external_primary").size)
    }

    // The list

    @Test
    fun aFileNamedOtherwiseIsListedByItsOwnName() {
        put("souvenir.m4a").setLastModified(1_700_000_000_000)
        put("empty.m4a", "")
        val recording = list().single()
        assertEquals("souvenir" to 1_700_000_000_000, recording.caller to recording.startedAt)
    }

    @Test
    fun aDurationIsReadOnceAndForgottenWithItsFile() {
        val file = put("Alice_20261101_141502.m4a")
        val source = DataSource.toDataSource(app, Uri.fromFile(file))
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_DURATION, "61000")
        assertEquals(61_000, list().single().durationMs)
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_DURATION, "5")
        assertEquals("remembered", 61_000, list().single().durationMs)
        file.appendText("more")
        assertEquals("read again once it has grown", 5, list().single().durationMs)
        file.delete()
        assertTrue(list().isEmpty())
        assertTrue(app.getSharedPreferences("auk_recording_durations", 0).all.isEmpty())
    }

    @Test
    fun aRecordingIsSharedAsAudioAnotherAppMayRead() {
        put("Alice_20261101_141502.m4a")
        CallRecorder.share(app, list().single(), "Partager")
        val chooser = shadowApp.nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertEquals("Partager", chooser.getStringExtra(Intent.EXTRA_TITLE))
        @Suppress("DEPRECATION")
        val shared = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("audio/*", shared.type)
        assertTrue(shared.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        @Suppress("DEPRECATION")
        assertEquals("content", shared.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!.scheme)
    }

    @Test
    fun aRecordingShowsWhoItWasWithAsKnownToday() {
        val model = auk.keep(CallRecordingsViewModel(app, auk.get(), auk.get(), prefs))
        auk.get<IContactsRepository>().saveContact(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678")))
        grant(Manifest.permission.READ_CALL_LOG)
        auk.calls.insert(CallLog.Calls.CONTENT_URI, contentValuesOf("number" to "0800123456", "name" to "Ma banque", "type" to 1, "date" to 1L, "duration" to 1L))
        put("0612345678_20261104_141502.m4a")
        put("0800123456_20261103_141502.m4a")
        put("0698765432_20261102_141502.m4a")
        put("Marie_Dupont_20261101_141502.m4a")
        put("_20261031_141502.m4a")
        assertNull(model.recordings.value)
        model.refresh()
        auk.waitUntil("the list is read") { model.recordings.value != null }
        assertEquals(
            listOf("Alice" to true, "Ma banque" to true, "06 98 76 54 32" to false, "Marie Dupont" to true, "Inconnu" to false),
            model.recordings.value!!.map { it.name to it.isIdentified }
        )
    }

    @Test
    fun onlySharedRecordingsNeedTheUsersLeaveToBeDeleted() {
        val stored = StoredRecording(Uri.parse("content://media/external_primary/audio/media/3"), "a", 1, 1, RecordingLocation.Recordings)
        assertNull(RecordingStorage.deleteRequest(app, listOf(stored.copy(location = RecordingLocation.Private), stored.copy(location = RecordingLocation.Custom))))
        assertFalse(RecordingStorage.canReadSharedRecordings(app))
        grant(Manifest.permission.READ_MEDIA_AUDIO)
        assertTrue(RecordingStorage.canReadSharedRecordings(app))
    }

    @Test
    @Config(sdk = [29])
    fun onAndroid10TheAppDeletesThemItself() {
        val stored = StoredRecording(Uri.parse("content://media/external_primary/audio/media/3"), "a", 1, 1, RecordingLocation.Recordings)
        assertNull(RecordingStorage.deleteRequest(app, listOf(stored)))
        assertEquals(Manifest.permission.WRITE_EXTERNAL_STORAGE, RecordingStorage.sharedAccessPermission)
    }
}
