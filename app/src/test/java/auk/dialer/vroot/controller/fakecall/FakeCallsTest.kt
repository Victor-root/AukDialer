package auk.dialer.vroot.controller.fakecall

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import android.os.PowerManager
import android.provider.DocumentsContract
import android.service.quicksettings.Tile
import android.telecom.Call
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallService
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.vibrator
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeFolderProvider
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.setDefaultDialer
import auk.dialer.vroot.testing.shadowApp
import auk.dialer.vroot.testing.telecom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowToast
import org.robolectric.shadows.util.DataSource
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class FakeCallsTest {
    @get:Rule
    val auk = AppRule()

    private lateinit var prefs: PreferenceManager
    private lateinit var fakeCalls: FakeCalls
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val asked get() = shadowOf(telecom).allIncomingCalls
    private val players = mutableListOf<ShadowMediaPlayer>()

    @Before
    fun setUp() {
        prefs = auk.get()
        fakeCalls = auk.get()
        setDefaultDialer()
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        ShadowMediaPlayer.setCreateListener { _, shadow -> players += shadow }
        grant(Manifest.permission.READ_CONTACTS)
    }

    private fun wait(seconds: Int) = prefs.setInt(PreferenceManager.KEY_FAKE_CALL_DELAY, seconds)
    private fun pass(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    // Asking for one

    @Test
    fun itRingsAfterTheDelayChosen() {
        val before = System.currentTimeMillis()
        fakeCalls.start()
        val at = fakeCalls.scheduledAt!!
        assertTrue("10 seconds unless told otherwise", at in before + 10_000..System.currentTimeMillis() + 10_000)
        val alarm = alarms.scheduledAlarms.single()
        assertEquals(at, alarm.triggerAtMs)
        assertTrue("it wakes the phone up", alarm.type == AlarmManager.RTC_WAKEUP && alarm.isAllowWhileIdle)
        assertEquals(FakeCallWaitService::class.java.name, shadowApp.nextStartedService.component!!.className)
        assertTrue("felt in the pocket", shadowOf(app.vibrator).isVibrating)
        assertTrue("nothing rings yet", asked.isEmpty())
        FakeCallReceiver().onReceive(app, Intent())
        assertEquals(1, asked.size)
        assertNull(fakeCalls.askedAt)
    }

    @Test
    fun withoutADelayItRingsAtOnceFromTheNumberChosen() {
        wait(0)
        prefs.setString(PreferenceManager.KEY_FAKE_CALL_NUMBER, "0612345678")
        fakeCalls.start()
        val call = asked.single()
        @Suppress("DEPRECATION")
        assertEquals(Uri.parse("tel:0612345678"), call.extras.getParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS))
        assertEquals("Faux appel", telecom.getPhoneAccount(call.phoneAccount).label)
        assertTrue(telecom.getPhoneAccount(call.phoneAccount).hasCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED))
        assertTrue(alarms.scheduledAlarms.isEmpty())
        prefs.setString(PreferenceManager.KEY_FAKE_CALL_NUMBER, " ")
        fakeCalls.start()
        assertFalse(asked.last().extras.containsKey(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS))
    }

    @Test
    fun askedTwiceItRingsOnce() {
        fakeCalls.start()
        wait(60)
        fakeCalls.start()
        assertEquals(fakeCalls.scheduledAt, alarms.scheduledAlarms.single().triggerAtMs)
        assertTrue(fakeCalls.scheduledAt!! > System.currentTimeMillis() + 50_000)
    }

    @Test
    fun calledOffItDoesNotRing() {
        fakeCalls.start()
        fakeCalls.cancel()
        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertNull(fakeCalls.askedAt)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun itSaysWhyItCannotRing() {
        setDefaultDialer(false)
        fakeCalls.start()
        assertEquals(app.getString(R.string.fake_call_needs_default), ShadowToast.getTextOfLatestToast())
        setDefaultDialer()
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, false)
        fakeCalls.start()
        assertEquals(app.getString(R.string.fake_call_needs_background), ShadowToast.getTextOfLatestToast())
        assertNull(fakeCalls.askedAt)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    @Config(sdk = [31])
    fun aPhoneThatRefusesExactAlarmsRingsAllTheSame() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        fakeCalls.start()
        assertEquals(fakeCalls.scheduledAt, alarms.scheduledAlarms.single().triggerAtMs)
        assertTrue(alarms.scheduledAlarms.single().windowLengthMs != ShadowAlarmManager.WINDOW_EXACT)
    }

    @Test
    fun oneWhoseTimeHasPassedIsNoLongerWaitedFor() {
        prefs.setString(PreferenceManager.KEY_FAKE_CALL_AT, "1000")
        assertNull(fakeCalls.scheduledAt)
        assertEquals(1000L, fakeCalls.askedAt)
        fakeCalls.noteOneMissed()
    }

    @Test
    fun itNeverRingsOverARealCall() {
        auk.phone.talksTo("111")
        assertTrue(FakeCalls.isInCall())
        fakeCalls.ring()
        assertTrue(asked.isEmpty())
    }

    // Waiting for it

    @Test
    fun theReminderNeverSpeaksOfACall() {
        fakeCalls.start()
        val service = Robolectric.buildService(FakeCallWaitService::class.java, Intent()).create().startCommand(0, 1)
        val shadow = shadowOf(service.get())
        val notification = shadow.lastForegroundNotification
        val title = notification.extras.getString("android.title")!!
        assertTrue(title, title.matches(Regex("Rappel à .*\\d\\d.*")))
        assertEquals("off the lock screen", android.app.Notification.VISIBILITY_SECRET, notification.visibility)
        assertEquals(NotificationManager.IMPORTANCE_LOW, app.getSystemService(NotificationManager::class.java).getNotificationChannel(notification.channelId).importance)
        assertFalse(shadow.isStoppedBySelf)

        val cancel = shadowOf(notification.actions.single().actionIntent).savedIntent
        service.get().onStartCommand(cancel, 0, 2)
        assertNull(fakeCalls.askedAt)
        assertTrue(shadow.isStoppedBySelf)
    }

    @Test
    fun withNothingToWaitForTheAppIsNotKeptRunning() {
        val service = Robolectric.buildService(FakeCallWaitService::class.java, Intent()).create().startCommand(0, 1)
        assertNotNull("Android wants it even so", shadowOf(service.get()).lastForegroundNotification)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }

    // Asking for it discreetly

    @Test
    fun theTileAsksForItAndCallsItOff() {
        val service = Robolectric.buildService(FakeCallTileService::class.java).create().get()
        service.onStartListening()
        assertEquals(Tile.STATE_INACTIVE to null, service.qsTile.state to service.qsTile.subtitle)
        service.onClick()
        assertNotNull(fakeCalls.scheduledAt)
        assertEquals(Tile.STATE_ACTIVE, service.qsTile.state)
        assertNotNull(service.qsTile.subtitle)
        service.onClick()
        assertNull(fakeCalls.scheduledAt)
        assertEquals(Tile.STATE_INACTIVE to null, service.qsTile.state to service.qsTile.subtitle)
    }

    @Test
    fun theShortcutAsksForItWithoutShowingAnything() {
        val screen = Robolectric.buildActivity(FakeCallTriggerActivity::class.java, Intent(Intent.ACTION_MAIN)).create().get()
        assertTrue(screen.isFinishing)
        assertNotNull(fakeCalls.scheduledAt)
    }

    // The caller's voice

    private fun pickAudio(text: String = "voice") = Uri.fromFile(File(app.cacheDir, "picked").apply { writeText(text) })

    @Test
    fun theVoiceIsACopyThatOutlivesTheFilePicked() {
        val audio = auk.get<FakeCallAudio>()
        assertNull(audio.file)
        assertNull(audio.name)
        val picked = pickAudio()
        assertTrue(audio.set(picked))
        File(picked.path!!).delete()
        assertEquals("voice", audio.file!!.readText())
        assertFalse("nothing to read", audio.set(picked))
        assertEquals("the one before stays", "voice", audio.file!!.readText())
        assertTrue("no leftovers", app.noBackupFilesDir.listFiles()!!.none { it.name.endsWith(".new") })
        audio.remove()
        assertNull(audio.file)
        assertNull(audio.name)
    }

    @Test
    fun theVoiceKeepsTheNameOfTheFilePicked() {
        val audio = auk.get<FakeCallAudio>()
        val folder = FakeFolderProvider.install()
        folder.file("Le patron.m4a").writeText("voice")
        val picked = DocumentsContract.buildDocumentUriUsingTree(folder.address, "Le patron.m4a")
        assertTrue(audio.set(picked))
        assertEquals("Le patron.m4a", audio.name)
        assertTrue(audio.set(pickAudio("another")))
        assertEquals("another", audio.file!!.readText())
        assertNotEquals("the name goes with its file", "Le patron.m4a", audio.name)
    }

    @Test
    fun aVoiceThatMayNotBeReadIsRefused() {
        val folder = FakeFolderProvider.install().apply { full = true }
        assertFalse(auk.get<FakeCallAudio>().set(DocumentsContract.buildDocumentUriUsingTree(folder.address, "a")))
    }

    // The call itself

    private val line = PhoneAccountHandle(ComponentName(app, FakeCallConnectionService::class.java), "auk_fake_call")
    private val service by lazy { Robolectric.buildService(FakeCallConnectionService::class.java).create() }

    private fun connection(number: Uri? = Uri.parse("tel:111")): Connection =
        service.get().onCreateIncomingConnection(line, ConnectionRequest(line, number, null))!!

    private fun setVoice() {
        val audio = auk.get<FakeCallAudio>()
        assertTrue(audio.set(pickAudio()))
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(audio.file!!.path), ShadowMediaPlayer.MediaInfo(5000, 0))
    }

    @Test
    fun itRingsAsTheCallerChosen() {
        prefs.setString(PreferenceManager.KEY_FAKE_CALL_NAME, "Le patron")
        val call = connection()
        assertEquals(Connection.STATE_RINGING, call.state)
        assertEquals(Uri.parse("tel:111") to "Le patron", call.address to call.callerDisplayName)
        assertTrue(call.audioModeIsVoip)
        assertTrue(call.connectionCapabilities and Connection.CAPABILITY_HOLD != 0)
    }

    @Test
    fun theCallerGivesUpAfterAWhile() {
        val call = connection()
        pass(44_000)
        assertEquals(Connection.STATE_RINGING, call.state)
        pass(2000)
        assertEquals(DisconnectCause.CANCELED, call.disconnectCause.code)
        assertTrue(shadowOf(call).isDestroyed)
    }

    @Test
    fun onceAnsweredTheCallerSpeaksForAsLongAsItLasts() {
        setVoice()
        val call = connection()
        call.onAnswer(0)
        assertEquals(Connection.STATE_ACTIVE, call.state)
        val voice = players.single()
        assertEquals(ShadowMediaPlayer.State.STARTED, voice.state)
        call.onHold()
        assertEquals(Connection.STATE_HOLDING, call.state)
        assertEquals(ShadowMediaPlayer.State.PAUSED, voice.state)
        call.onUnhold()
        assertEquals(ShadowMediaPlayer.State.STARTED, voice.state)
        pass(60_000)
        assertEquals("it no longer gives up", Connection.STATE_ACTIVE, call.state)
        assertEquals("over and over", ShadowMediaPlayer.State.STARTED, voice.state)
        call.onDisconnect()
        assertEquals(DisconnectCause.LOCAL, call.disconnectCause.code)
        assertEquals(ShadowMediaPlayer.State.END, voice.state)
        assertTrue(shadowOf(call).isDestroyed)
    }

    @Test
    fun theVoiceIsHeardOnceWhenAsked() {
        prefs.setBoolean(PreferenceManager.KEY_FAKE_CALL_REPEAT, false)
        setVoice()
        connection().onAnswer(0)
        pass(6000)
        assertEquals(ShadowMediaPlayer.State.PLAYBACK_COMPLETED, players.single().state)
    }

    @Test
    fun withoutAVoiceTheCallGoesOnInSilence() {
        val call = connection(null)
        call.onAnswer(0)
        assertEquals(Connection.STATE_ACTIVE, call.state)
        assertTrue(players.isEmpty())
    }

    @Test
    fun declinedOrLeftItEnds() {
        for ((end, cause) in listOf<Pair<(Connection) -> Unit, Int>>(
            { c: Connection -> c.onReject() } to DisconnectCause.REJECTED,
            { c: Connection -> c.onReject(1) } to DisconnectCause.REJECTED,
            { c: Connection -> c.onAbort() } to DisconnectCause.CANCELED
        )) {
            val call = connection()
            end(call)
            assertEquals(cause, call.disconnectCause.code)
            assertTrue(shadowOf(call).isDestroyed)
        }
    }

    @Test
    fun aVoiceThatNoLongerPlaysEndsWithoutTheCall() {
        setVoice()
        val call = connection()
        call.onAnswer(0)
        players.single().invokeErrorListener(1, 2)
        assertEquals(ShadowMediaPlayer.State.END, players.single().state)
        assertEquals(Connection.STATE_ACTIVE, call.state)
        call.onDisconnect()
        val broken = connection()
        ShadowMediaPlayer.addException(DataSource.toDataSource(auk.get<FakeCallAudio>().file!!.path), java.io.IOException("gone"))
        broken.onAnswer(0)
        assertEquals(Connection.STATE_ACTIVE, broken.state)
    }

    @Test
    fun anAndroidThatUnbindsInTheMiddleOfACallDoesNotEndIt() {
        assertFalse(service.get().onUnbind(Intent()))
        val call = connection()
        ReflectionHelpers.callInstanceMethod<Unit>(
            service.get(), "addConnection", ReflectionHelpers.ClassParameter.from(PhoneAccountHandle::class.java, line),
            ReflectionHelpers.ClassParameter.from(String::class.java, "1"), ReflectionHelpers.ClassParameter.from(Connection::class.java, call)
        )
        service.destroy()
        assertEquals("the service's own end does", Connection.STATE_DISCONNECTED, call.state)
    }

    // On the call screen

    @Test
    fun theCallScreenShowsItLikeARealOneAndTheAppRingsItself() {
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        app.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_NORMAL
        auk.phone.add(auk.phone.call("111", line = line, properties = Call.Details.PROPERTY_SELF_MANAGED, displayName = "Le patron"))
        assertEquals("Le patron", auk.phone.notification!!.extras.getString("android.title"))
        assertNotNull(CallService.currentCallSession.value)
        auk.waitUntil("the app rings") { shadowOf(app.vibrator).isVibrating }
        assertNotNull(audio)
        auk.phone.move(CallService.currentCallSession.value!!.call, Call.STATE_ACTIVE)
        assertFalse(shadowOf(app.vibrator).isVibrating)
    }

    @Test
    fun aContactsNameWinsOverTheOneTyped() {
        auk.get<IContactsRepository>().saveContact(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678")))
        auk.phone.add(auk.phone.call("0612345678", line = line, properties = Call.Details.PROPERTY_SELF_MANAGED, displayName = "Le patron"))
        auk.waitUntil("contact identified") { auk.phone.notification?.extras?.getString("android.title") == "Alice" }
    }
}
