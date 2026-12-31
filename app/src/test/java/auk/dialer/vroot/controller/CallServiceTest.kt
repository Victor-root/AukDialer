package auk.dialer.vroot.controller

import auk.dialer.vroot.modal.data.IncomingRule
import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.hardware.Sensor
import android.media.AudioManager
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import auk.dialer.vroot.controller.util.NumberTagStore
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeTelecom
import auk.dialer.vroot.testing.FakeBlockedNumberProvider
import auk.dialer.vroot.testing.addSensor
import auk.dialer.vroot.testing.addSim
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.letPass
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.reads
import auk.dialer.vroot.testing.sensors
import auk.dialer.vroot.testing.shadowApp
import auk.dialer.vroot.testing.subscription
import auk.dialer.vroot.testing.telecom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
@Suppress("DEPRECATION")
class CallServiceTest {
    @get:Rule
    val auk = AppRule()

    private val phone get() = auk.phone
    private lateinit var prefs: PreferenceManager
    private val alice = "+33612345678"
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val session get() = CallService.currentCallSession.value

    @Before
    fun setUp() {
        prefs = auk.get()
        grant(Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.CALL_PHONE)
        shadowOf(app.getSystemService(PowerManager::class.java)).turnScreenOn(true)
    }

    private fun save(name: String, number: String, ringtone: String? = null, private: Boolean = false) {
        val contacts = auk.get<IContactsRepository>()
        contacts.saveContact(Contact(id = "", name = name, phoneNumbers = listOf(number), isPrivate = private))
        if (ringtone != null) contacts.setCustomRingtone(contacts.getContactByNumber(number)!!.id, ringtone)
    }

    private fun pass(ms: Long) = letPass(ms)
    private val Notification?.title get() = this?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    private val Notification?.text get() = this?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
    private fun others(channel: String) = notifications.activeNotifications.map { it.notification }.filter { it.channelId == channel }
    private val missed get() = others("missed_call_channel")
    private val opened: ComponentName? get() = shadowApp.nextStartedActivity?.component
    private val callScreen = ComponentName(app.packageName, "auk.dialer.vroot.controller.CallAlias_Violet")

    /** Whether the notification shows itself over the screen, or stays quiet below the call screen. */
    private val alerts get() = phone.notification!!.run { fullScreenIntent != null && group != "silent" }

    // The call screen and its notification

    @Test
    fun aRingingCallOpensTheCallScreenAndSaysWhoCalls() {
        save("Alice", alice)
        val call = phone.rings(alice)
        assertEquals(call to Call.STATE_RINGING, session?.call to session?.state)
        assertEquals(callScreen, opened)
        auk.waitUntil("caller identified") { phone.notification.title == "Alice" }
        assertEquals("Alice" to "Appel entrant", phone.notification.title to phone.notification.text)
        assertEquals("Do Not Disturb knows the caller by it", "tel:$alice", phone.notification!!.extras.getParcelableArrayList<android.app.Person>(Notification.EXTRA_PEOPLE_LIST)!!.single().uri)
        assertTrue("it cannot be swiped away", phone.notification!!.flags and Notification.FLAG_ONGOING_EVENT != 0)
    }

    @Test
    fun theNotificationAlertsOnlyWhenTheCallScreenDoesNotShow() {
        phone.rings(alice)
        assertFalse("the call screen is about to cover it", alerts)
        assertFalse(CallService.callScreenLeft.value)
        pass(1400)
        assertFalse(alerts)
        pass(200)
        assertTrue(alerts)
        assertTrue(CallService.callScreenLeft.value)
    }

    @Test
    fun theCallScreenKeepsTheNotificationQuietUntilItIsLeft() {
        phone.rings(alice)
        CallService.isActivityVisible.value = true
        pass(2000)
        assertFalse(alerts)
        assertFalse(CallService.callScreenLeft.value)
        CallService.isActivityVisible.value = false
        phone.idle()
        assertTrue(alerts)
        assertTrue(CallService.callScreenLeft.value)
    }

    @Test
    @Config(sdk = [30])
    fun beforeAndroid12TheSystemOpensTheCallScreenFromTheNotification() {
        val call = phone.rings(alice)
        assertNotNull(phone.notification!!.fullScreenIntent)
        assertEquals(102, shadowOf(phone.service).lastForegroundNotificationId)
        phone.move(call, Call.STATE_ACTIVE)
        assertEquals("another one for the call under way", 101, shadowOf(phone.service).lastForegroundNotificationId)
        assertNull(phone.notification!!.fullScreenIntent)
        phone.end(call)
        assertEquals(0, notifications.activeNotifications.size)
    }

    @Test
    fun anAnsweredCallShowsHowLongItHasLasted() {
        val call = phone.rings(alice)
        phone.press("ANSWER_CALL")
        assertEquals(listOf("answerCall 1 0"), phone.asked)
        opened
        assertEquals("the call screen comes back over the app in use", callScreen, opened)
        phone.move(call, Call.STATE_ACTIVE)
        val since = call.details.connectTimeMillis
        assertEquals(since, session?.connectTimeMillis)
        phone.notification!!.let {
            assertEquals("Appel en cours", it.text)
            assertEquals(since, it.`when`)
            assertTrue(it.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
            assertNull(it.fullScreenIntent)
        }
        phone.move(call, Call.STATE_HOLDING)
        phone.move(call, Call.STATE_ACTIVE)
        assertEquals(since, session?.connectTimeMillis)
    }

    @Test
    fun nothingIsLeftOnceTheLastCallEnds() {
        val call = phone.talksTo(alice)
        phone.end(call)
        assertNull(session)
        assertTrue(CallService.allCalls.value.isEmpty())
        assertNull(phone.notification)
        assertTrue(shadowOf(phone.service).isForegroundStopped)
    }

    @Test
    fun aCallTheUserPlacesOpensTheCallScreenWithoutRinging() {
        phone.add(phone.call(alice, Call.STATE_DIALING))
        assertEquals(callScreen, opened)
        assertFalse(alerts)
        assertEquals("Appel en cours", phone.notification.text)
        assertFalse("no time before it is answered", phone.notification!!.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
    }

    @Test
    fun aPhoneThatStaysAsleepIsWokenUp() {
        val power = shadowOf(app.getSystemService(PowerManager::class.java))
        power.turnScreenOn(false)
        ShadowPowerManager.clearWakeLocks()
        val call = phone.rings(alice)
        assertNull(ShadowPowerManager.getLatestWakeLock())
        pass(500)
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)
        phone.end(call)
        ShadowPowerManager.clearWakeLocks()
        phone.rings(alice)
        power.turnScreenOn(true)
        pass(500)
        assertNull("it lit up by itself", ShadowPowerManager.getLatestWakeLock())
    }

    // Who is calling

    private fun shownFor(number: String?, presentation: Int = TelecomManager.PRESENTATION_ALLOWED): String? {
        phone.add(phone.call(number, presentation = presentation))
        return phone.notification.title
    }

    @Test
    fun aHiddenCallerIsSaidToBe() {
        assertEquals("Numéro masqué", shownFor(null, TelecomManager.PRESENTATION_RESTRICTED))
    }

    @Test
    fun anUnknownNumberIsShownAsNumbersAre() {
        assertEquals("06 12 34 56 78", shownFor("0612345678"))
    }

    @Test
    fun aTaggedNumberSaysWhoItIs() {
        auk.get<NumberTagStore>().set("0612345678", "Plombier", null, null)
        shownFor("0612345678")
        auk.waitUntil("number tagged") { phone.notification.title == "06 12 34 56 78 · Plombier" }
    }

    @Test
    fun aPrivateContactIsKnownToo() {
        save("Secret", "0612345678", private = true)
        shownFor("0612345678")
        auk.waitUntil("private contact identified") { phone.notification.title == "Secret" }
    }

    private fun showsSoon(title: String) = auk.waitUntil(title) { pass(50); phone.notification.title == title }

    @Test
    fun aCallerSavedDuringTheCallIsNamedAtOnce() {
        for (private in listOf(false, true)) {
            val number = if (private) "0698765432" else "0612345678"
            val call = phone.talksTo(number)
            showsSoon(if (private) "06 98 76 54 32" else "06 12 34 56 78")
            save("Alice", number, private = private)
            showsSoon("Alice")
            phone.end(call)
        }
    }

    @Test
    fun aTagSetOrRemovedDuringTheCallIsFollowed() {
        val tags = auk.get<NumberTagStore>()
        phone.talksTo("0612345678")
        showsSoon("06 12 34 56 78")
        auk.waitUntil("the tags are read") { pass(50); tags.tags.value != null }
        tags.set("0612345678", "Plombier", null, null)
        showsSoon("06 12 34 56 78 · Plombier")
        tags.remove("0612345678")
        showsSoon("06 12 34 56 78")
    }

    @Test
    fun screenshotModeHidesTheCaller() {
        prefs.setBoolean(PreferenceManager.KEY_SCREENSHOT_MODE, true)
        save("Alice", alice)
        shownFor(alice)
        auk.waitUntil("name masked") { phone.notification.title?.startsWith("Contact") == true }
    }

    @Test
    fun theSimIsNamedWhenThereAreTwo() {
        setSubscriptions(subscription(1, 0, "Perso", 0), subscription(2, 1, "Travail", 0))
        val call = phone.rings(alice, addSim("2"))
        auk.waitUntil("SIM identified") { phone.notification.text == "Appel entrant via Travail" }
        phone.end(call, DisconnectCause.MISSED)
        assertTrue(missed.single().text!!.endsWith(" via Travail"))
    }

    // Answering and hanging up from the notification

    @Test
    fun answeringFromTheNotificationDoesNotKeepTheServiceStartedAfterHangup() {
        val call = phone.rings(alice)
        val service = phone.service
        service.onStartCommand(Intent("ANSWER_CALL"), 0, 17)
        phone.idle()
        assertEquals(listOf("answerCall 1 0"), phone.asked)
        phone.move(call, Call.STATE_ACTIVE)
        assertNotNull(phone.notification)
        phone.end(call)
        assertNull(phone.notification)
        assertEquals("release the answer request", 17, shadowOf(service).stopSelfId)
    }

    @Test
    fun furtherNotificationActionsReleaseTheirOwnStartAndLeaveTheOtherCallAlone() {
        val first = phone.talksTo(alice)
        val second = phone.rings("0612345678")
        val service = phone.service
        service.onStartCommand(Intent("DECLINE_CALL"), 0, 21)
        assertEquals(21, shadowOf(service).stopSelfId)
        phone.end(second, DisconnectCause.REJECTED)
        assertEquals(first, session?.call)
        assertNotNull(phone.notification)
        service.onStartCommand(Intent("TOGGLE_SPEAKER"), 0, 22)
        assertEquals(22, shadowOf(service).stopSelfId)
        service.onStartCommand(Intent("TOGGLE_MUTE"), 0, 23)
        phone.end(first)
        assertNull(phone.notification)
        assertEquals("release the latest action", 23, shadowOf(service).stopSelfId)
    }

    @Test
    fun anActionDeliveredAfterTheLastCallDoesNotKeepTheServiceStarted() {
        val service = phone.service
        service.onStartCommand(Intent("DECLINE_CALL"), 0, 31)
        phone.idle()
        assertTrue(phone.asked.isEmpty())
        assertEquals(31, shadowOf(service).stopSelfId)
    }

    @Test
    fun aRestartWithNoActionDoesNotAskToRestartAgain() {
        val service = phone.service
        val result = service.onStartCommand(null, 0, 41)
        assertEquals(android.app.Service.START_NOT_STICKY, result)
        assertEquals(41, shadowOf(service).stopSelfId)
    }

    @Test
    fun theNotificationDeclinesARingingCallAndHangsUpAnAnsweredOne() {
        val call = phone.rings(alice)
        phone.press("DECLINE_CALL")
        assertEquals("rejectCallWithReason 1 1", phone.asked.single())
        phone.move(call, Call.STATE_ACTIVE)
        phone.press("DECLINE_CALL")
        assertEquals("disconnectCall 1", phone.asked.last())
    }

    @Test
    fun withoutACallItsButtonsDoNothing() {
        phone.press("ANSWER_CALL")
        phone.press("DECLINE_CALL")
        phone.press("TOGGLE_SPEAKER")
        assertTrue(phone.asked.isEmpty())
    }

    @Test
    fun theNotificationSwitchesTheSpeakerAndTheMicrophone() {
        phone.talksTo(alice)
        phone.hear(CallAudioState.ROUTE_EARPIECE)
        assertEquals("Combiné", phone.notification!!.actions.last().title)
        phone.press("TOGGLE_SPEAKER")
        assertEquals(CallAudioState.ROUTE_SPEAKER, phone.service.callAudioRoute())
        phone.hear(CallAudioState.ROUTE_SPEAKER)
        assertEquals("Haut-parleur", phone.notification!!.actions.last().title)
        phone.press("TOGGLE_SPEAKER")
        assertEquals(CallAudioState.ROUTE_EARPIECE, phone.service.callAudioRoute())
        phone.hear(CallAudioState.ROUTE_WIRED_HEADSET)
        assertEquals("Casque", phone.notification!!.actions.last().title)
        phone.hear(CallAudioState.ROUTE_BLUETOOTH)
        assertEquals("Bluetooth", phone.notification!!.actions.last().title)
        phone.press("TOGGLE_MUTE")
        assertEquals("mute true", phone.asked.last())
        phone.hear(CallAudioState.ROUTE_BLUETOOTH, muted = true)
        phone.press("TOGGLE_MUTE")
        assertEquals("mute false", phone.asked.last())
    }

    private fun CallService.callAudioRoute(): Int = phone.asked.last { it.startsWith("setAudioRoute") }.split(' ')[1].toInt()

    @Test
    fun theSpeakerButtonGoesRoundWhatThePhoneOffers() {
        val ear = CallAudioState.ROUTE_EARPIECE
        val speaker = CallAudioState.ROUTE_SPEAKER
        val bluetooth = CallAudioState.ROUTE_BLUETOOTH
        val wired = CallAudioState.ROUTE_WIRED_HEADSET
        fun next(from: Int, vararg offered: Int) = CallService.nextAudioRoute(CallAudioState(false, from, offered.fold(from, Int::or)))
        assertEquals(speaker, next(ear, speaker))
        assertEquals(bluetooth, next(ear, speaker, bluetooth))
        assertEquals(ear, next(ear))
        assertEquals(speaker, next(wired, speaker, bluetooth))
        assertEquals(bluetooth, next(wired, bluetooth))
        assertEquals(wired, next(wired))
        assertEquals(speaker, next(bluetooth, speaker, ear))
        assertEquals(ear, next(bluetooth, ear))
        assertEquals(bluetooth, next(bluetooth))
        assertEquals(ear, next(speaker, ear, bluetooth))
        assertEquals(wired, next(speaker, wired, bluetooth))
        assertEquals(bluetooth, next(speaker, bluetooth))
        assertEquals(speaker, next(speaker))
        assertEquals(CallAudioState.ROUTE_STREAMING, next(CallAudioState.ROUTE_STREAMING))
    }

    // Several calls at once

    @Test
    fun aCallThatRingsComesBeforeTheOneUnderWay() {
        val first = phone.talksTo("111")
        val second = phone.rings("222")
        assertEquals(second, session?.call)
        assertEquals(listOf(first, second), CallService.allCalls.value)
        CallService.answerRingingCall(endActive = false)
        assertEquals(listOf("holdCall 1", "answerCall 2 0"), phone.asked)
        phone.move(first, Call.STATE_HOLDING)
        phone.move(second, Call.STATE_ACTIVE)
        assertEquals(second, session?.call)
        phone.end(second)
        assertEquals("the one on hold comes back", first to Call.STATE_HOLDING, session?.call to session?.state)
        assertNotNull(phone.notification)
    }

    @Test
    fun theFirstCallCanBeEndedToAnswerTheSecond() {
        phone.talksTo("111")
        phone.rings("222")
        CallService.answerRingingCall(endActive = true)
        assertEquals(listOf("disconnectCall 1", "answerCall 2 0"), phone.asked)
    }

    @Test
    fun withoutACallRingingThereIsNothingToAnswer() {
        val call = phone.talksTo("111")
        phone.move(call, Call.STATE_HOLDING)
        CallService.answerRingingCall(endActive = true)
        assertTrue(phone.asked.isEmpty())
    }

    @Test
    fun theCallTheUserPicksIsTheOneShown() {
        val first = phone.talksTo("111")
        val second = phone.talksTo("222")
        assertEquals(first, session?.call)
        CallService.setPreferredCall(second)
        assertEquals(second, session?.call)
        phone.move(second, Call.STATE_HOLDING)
        assertEquals("on hold, it gives way to the one talked to", first, session?.call)
        phone.move(first, Call.STATE_HOLDING)
        assertEquals("both on hold, it comes first", second, session?.call)
        phone.end(second)
        assertEquals(first, session?.call)
    }

    @Test
    fun aCallBeingPlacedComesBeforeTheOneOnHold() {
        val first = phone.talksTo("111")
        phone.move(first, Call.STATE_HOLDING)
        val second = phone.add(phone.call("222", Call.STATE_CONNECTING))
        assertEquals(second, session?.call)
        phone.move(second, Call.STATE_DIALING)
        assertEquals(second, session?.call)
    }

    @Test
    fun anotherAppsCallsAreLeftToIt() {
        val messenger = PhoneAccountHandle(ComponentName("org.example.messenger", "Calls"), "line")
        phone.add(phone.call(alice, line = messenger, properties = Call.Details.PROPERTY_SELF_MANAGED))
        assertNull(session)
        assertNull(opened)
        assertNull(phone.notification)

        val own = phone.talksTo("111")
        assertEquals("the phone's call shows alone", listOf(own), CallService.allCalls.value)
        phone.end(own)
        assertNull("and theirs does not take its place", session)
        assertNull(phone.notification)
    }

    // Missed calls

    @Test
    fun aMissedCallIsNotified() {
        save("Alice", alice)
        for (cause in listOf(DisconnectCause.MISSED, DisconnectCause.REMOTE)) {
            notifications.cancelAll()
            phone.end(phone.rings(alice), cause)
            assertTrue(missed.single().text!!.startsWith("Appel manqué de Alice à "))
        }
    }

    @Test
    fun aCallThatWasAnsweredDeclinedOrPlacedIsNotMissed() {
        phone.end(phone.rings(alice), DisconnectCause.REJECTED)
        phone.end(phone.rings(alice), DisconnectCause.LOCAL)
        val answered = phone.rings(alice)
        phone.move(answered, Call.STATE_ACTIVE)
        phone.end(answered, DisconnectCause.REMOTE)
        phone.end(phone.add(phone.call(alice, Call.STATE_DIALING)), DisconnectCause.REMOTE)
        assertTrue(missed.isEmpty())
    }

    @Test
    fun aNumberBlockedWhileItRingsIsMissedInSilenceUnlessItsCallsAreListed() {
        for (listed in listOf(false, true)) {
            val blocked = FakeBlockedNumberProvider.install()
            prefs.setInt(PreferenceManager.KEY_BLOCK_LOG_VISIBILITY, if (listed) 1 else 0)
            val call = phone.rings(alice)
            blocked.block(alice)
            phone.end(call, DisconnectCause.MISSED)
            assertEquals(if (listed) 1 else 0, missed.size)
        }
    }

    @Test
    fun missedCallsAreKeptQuietWhenTheSettingSaysSo() {
        prefs.setBoolean(PreferenceManager.KEY_MISSED_CALL_NOTIFICATIONS, false)
        phone.end(phone.rings(alice), DisconnectCause.MISSED)
        assertTrue(missed.isEmpty())
    }

    @Test
    fun aMissedCallFromAHiddenNumberHasNoCallBackButton() {
        phone.end(phone.add(phone.call(null, presentation = TelecomManager.PRESENTATION_RESTRICTED)), DisconnectCause.MISSED)
        assertTrue(missed.single().text!!.contains("Numéro masqué"))
        assertTrue(missed.single().actions.isNullOrEmpty())
    }

    // Blocked numbers

    @Test
    fun aBlockedNumberIsDeclinedWithoutRinging() {
        FakeBlockedNumberProvider.install().block(alice)
        phone.add(phone.call(alice))
        assertEquals("rejectCallWithReason 1 1", phone.asked.single())
        assertNull(session)
        assertNull(opened)
        assertEquals("Appel bloqué de 06 12 34 56 78", others("blocked_call_channel").single().text)
    }

    @Test
    fun blockedCallsAreKeptQuietWhenTheSettingSaysSo() {
        FakeBlockedNumberProvider.install().block(alice)
        prefs.setBoolean(PreferenceManager.KEY_BLOCK_NOTIFICATION, false)
        phone.rings(alice)
        assertEquals(1, phone.asked.size)
        assertTrue(notifications.activeNotifications.isEmpty())
    }

    @Test
    fun theUserCanStillCallABlockedNumber() {
        FakeBlockedNumberProvider.install().block(alice)
        val call = phone.add(phone.call(alice, Call.STATE_DIALING))
        assertTrue(phone.asked.isEmpty())
        assertEquals(call, session?.call)
    }

    // Contacts set not to ring

    private val contacts get() = auk.get<IContactsRepository>()

    private fun setRule(number: String, rule: IncomingRule) = contacts.setIncomingRule(contacts.getContactByNumber(number)!!.id, rule)

    private fun nothingShows() {
        letPass(1000)
        assertNull(session)
        assertNull(opened)
        assertTrue(notifications.activeNotifications.isEmpty())
    }

    @Test
    fun aContactSentToVoicemailIsDeclinedOutOfSight() {
        save("Alice Durand", alice)
        save("Bob Martin", "0476000001")
        setRule(alice, IncomingRule.Voicemail)
        val call = phone.rings(alice)
        nothingShows()
        assertEquals("rejectCallWithReason 1 1", phone.asked.single())
        phone.end(call, DisconnectCause.REJECTED)
        nothingShows()
        val other = phone.rings("0476000001")
        letPass(1000)
        assertEquals("the others ring", other, session?.call)
    }

    @Test
    fun aContactHungUpOnIsAnsweredMutedThenLeftAtOnce() {
        save("Alice Durand", alice)
        setRule(alice, IncomingRule.HangUp)
        prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING, true)
        prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING_AUTO, true)
        val call = phone.rings(alice)
        nothingShows()
        assertEquals(listOf("mute true", "answerCall 1 0"), phone.asked)
        phone.move(call, Call.STATE_ACTIVE)
        nothingShows()
        assertEquals("disconnectCall 1", phone.asked.last())
        phone.end(call, DisconnectCause.LOCAL)
        nothingShows()
        assertEquals("the next call is heard", "mute false", phone.asked.last())
    }

    @Test
    fun aCallThatNeverConnectsIsHungUpAllTheSame() {
        save("Alice Durand", alice)
        setRule(alice, IncomingRule.HangUp)
        phone.rings(alice)
        letPass(4000)
        assertFalse("disconnectCall 1" in phone.asked)
        letPass(2000)
        assertEquals("disconnectCall 1", phone.asked.last())
    }

    @Test
    fun aConversationIsNeverPutOnHoldToHangUpOnSomeone() {
        save("Alice Durand", alice)
        setRule(alice, IncomingRule.HangUp)
        val talk = phone.talksTo("0476000001")
        phone.asked.clear()
        val call = phone.rings(alice)
        letPass(1000)
        assertEquals("rejectCallWithReason 2 1", phone.asked.single())
        phone.end(call, DisconnectCause.REJECTED)
        assertEquals("a microphone the user has muted stays so", "rejectCallWithReason 2 1", phone.asked.single())
        assertEquals(talk, session?.call)
    }

    @Test
    fun aHiddenContactFollowsItsRuleToo() {
        contacts.saveContact(Contact(id = "", name = "Zoé Martin", phoneNumbers = listOf(alice), isPrivate = true))
        val id = contacts.getContacts().single().id
        contacts.setContactsHidden(listOf(id), true)
        contacts.setIncomingRule(id, IncomingRule.Voicemail)
        phone.rings(alice)
        nothingShows()
        assertEquals("rejectCallWithReason 1 1", phone.asked.single())
    }

    @Test
    fun aCallerWhoGivesUpBeforeTheRuleIsKnownIsMissed() {
        save("Alice Durand", alice)
        save("Bob Martin", "0476000001")
        setRule("0476000001", IncomingRule.Voicemail)
        val call = phone.call(alice)
        shadowOf(phone.service).addCall(call)
        phone.service.onCallAdded(call)
        phone.end(call, DisconnectCause.MISSED)
        letPass(1000)
        assertEquals(1, missed.size)
        assertNull(session)
        assertNull(opened)
    }

    // Ringing in place of the phone

    private fun addSilenceableCall() {
        telecom.addNewIncomingCall(addSim("ring"), Bundle())
        assertTrue(shadowOf(telecom).isRinging)
    }

    @Test
    fun aContactWithNoRingtoneRingsSilentlyButVibrates() {
        save("Alice", alice, ringtone = "")
        addSilenceableCall()
        val call = phone.rings(alice)
        auk.waitUntil("the phone is silenced") { !shadowOf(telecom).isRinging }
        phone.idle()
        val vibrator = shadowOf(app.getSystemService(android.os.VibratorManager::class.java).defaultVibrator)
        assertTrue(vibrator.isVibrating)
        phone.service.onSilenceRinger()
        assertTrue("the phone only repeats what the app asked", vibrator.isVibrating)
        phone.service.onSilenceRinger()
        assertFalse("the volume key", vibrator.isVibrating)
        phone.end(call)
    }

    @Test
    fun anAnsweredCallStopsTheAppsOwnRinging() {
        save("Alice", alice, ringtone = "")
        addSilenceableCall()
        val call = phone.rings(alice)
        val vibrator = shadowOf(app.getSystemService(android.os.VibratorManager::class.java).defaultVibrator)
        auk.waitUntil("it vibrates") { vibrator.isVibrating }
        phone.move(call, Call.STATE_ACTIVE)
        assertFalse(vibrator.isVibrating)
    }

    @Test
    fun anyOtherContactIsLeftToThePhone() {
        save("Alice", alice, ringtone = "content://media/ringtone/1")
        save("Bob", "222")
        addSilenceableCall()
        for (number in listOf(alice, "222", "333")) {
            val call = phone.rings(number)
            auk.rest()
            assertTrue(shadowOf(telecom).isRinging)
            phone.end(call)
        }
    }

    @Test
    fun aPrivateContactRingsWithItsOwnRingtone() {
        save("Secret", alice, ringtone = "content://media/ringtone/1", private = true)
        addSilenceableCall()
        phone.rings(alice)
        auk.waitUntil("the phone is silenced") { !shadowOf(telecom).isRinging }
    }

    @Test
    fun turningThePhoneOverSilencesTheRinging() {
        prefs.setBoolean(PreferenceManager.KEY_FLIP_TO_SILENCE, true)
        val position = addSensor(Sensor.TYPE_ACCELEROMETER)
        addSilenceableCall()
        val call = phone.rings(alice)
        position.reads(0f, 0f, 9.8f, atMs = 1)
        position.reads(0f, 0f, -9.8f, atMs = 100)
        position.reads(0f, 0f, -9.8f, atMs = 500)
        assertTrue("just turned", shadowOf(telecom).isRinging)
        position.reads(0f, 0f, -9.8f, atMs = 700)
        assertFalse(shadowOf(telecom).isRinging)
        phone.move(call, Call.STATE_ACTIVE)
        assertTrue(sensors.listeners.isEmpty())
    }

    @Test
    fun withoutTheSettingTurningItOverDoesNothing() {
        addSensor(Sensor.TYPE_ACCELEROMETER)
        phone.rings(alice)
        assertTrue(sensors.listeners.isEmpty())
    }

    @Test
    fun theSpeakerGivesWayToTheEarWhenThePhoneIsBroughtToIt() {
        prefs.autoSpeaker = PreferenceManager.AUTO_SPEAKER_ONCE_ON
        val distance = addSensor(Sensor.TYPE_PROXIMITY)
        val call = phone.talksTo(alice)
        phone.hear(CallAudioState.ROUTE_SPEAKER)
        distance.reads(0f)
        pass(400)
        assertEquals("setAudioRoute ${CallAudioState.ROUTE_EARPIECE} null", phone.asked.last())
        phone.hear(CallAudioState.ROUTE_EARPIECE)
        distance.reads(5f)
        pass(400)
        assertEquals("setAudioRoute ${CallAudioState.ROUTE_SPEAKER} null", phone.asked.last())
        phone.end(call)
        assertTrue(sensors.listeners.isEmpty())
    }

    @Test
    fun whereTheUserHasTheCallHeardIsLeftToThem() {
        prefs.autoSpeaker = PreferenceManager.AUTO_SPEAKER_ONCE_ON
        val distance = addSensor(Sensor.TYPE_PROXIMITY)
        phone.talksTo(alice)
        val picks = listOf({ CallService.setAudioRoute(CallAudioState.ROUTE_EARPIECE) }, { CallService.cycleAudioRoute(); CallService.cycleAudioRoute() })
        for (pick in picks) {
            phone.hear(CallAudioState.ROUTE_SPEAKER)
            distance.reads(0f)
            pass(400)
            phone.hear(CallAudioState.ROUTE_EARPIECE)
            pick()
            phone.hear(CallAudioState.ROUTE_EARPIECE)
            phone.asked.clear()
            distance.reads(5f)
            pass(400)
            assertEquals("picked at the ear, it stays there", emptyList<String>(), phone.asked)
        }
    }

    @Test
    fun aCallMayOnlyStartOnTheSpeaker() {
        prefs.autoSpeaker = PreferenceManager.AUTO_SPEAKER_AT_START_ONLY
        val distance = addSensor(Sensor.TYPE_PROXIMITY)
        fun routes() = phone.asked.filter { it.startsWith("setAudioRoute") }.also { phone.asked.clear() }
        val speaker = listOf("setAudioRoute ${CallAudioState.ROUTE_SPEAKER} null")
        val call = phone.rings(alice)
        phone.hear(CallAudioState.ROUTE_EARPIECE)
        assertEquals("not while it rings", emptyList<String>(), routes())
        phone.move(call, Call.STATE_ACTIVE)
        assertEquals(speaker, routes())
        phone.hear(CallAudioState.ROUTE_SPEAKER)
        distance.reads(0f)
        pass(400)
        assertEquals("the ear changes nothing", emptyList<String>(), routes())
        assertTrue(sensors.listeners.isEmpty())
        phone.hear(CallAudioState.ROUTE_EARPIECE)
        phone.move(call, Call.STATE_HOLDING)
        phone.move(call, Call.STATE_ACTIVE)
        assertEquals("what the user chose stays", emptyList<String>(), routes())
        phone.end(call)
        val next = phone.talksTo(alice)
        assertEquals("and the next call starts there too", speaker, routes())
        phone.end(next)
        phone.hear(CallAudioState.ROUTE_BLUETOOTH, supported = CallAudioState.ROUTE_BLUETOOTH or CallAudioState.ROUTE_SPEAKER)
        phone.talksTo(alice)
        assertEquals("but not away from a headset", emptyList<String>(), routes())
    }

    // Calls that fail

    private fun failed(cause: Int, description: String? = null): String? {
        ShadowToast.reset()
        phone.end(phone.add(phone.call(alice, Call.STATE_DIALING)), cause, description)
        return ShadowToast.getTextOfLatestToast()
    }

    @Test
    fun aCallThatFailsSaysWhy() {
        assertEquals("Échec de l’appel : appel restreint", failed(DisconnectCause.RESTRICTED))
        assertEquals("Réseau occupé", failed(DisconnectCause.ERROR, "Réseau occupé"))
        assertEquals("Impossible d’effectuer l’appel", failed(DisconnectCause.ERROR, " "))
        assertNull("the one called hung up", failed(DisconnectCause.REMOTE))
        Settings.Global.putInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 1)
        assertEquals("Impossible de passer un appel en mode avion", failed(DisconnectCause.ERROR))
        assertNull("the user hung up", failed(DisconnectCause.LOCAL))
        assertNull(failed(DisconnectCause.CANCELED))
    }

    @Test
    fun aBusyNumberIsRedialledOnTheSameSimAsManyTimesAsSet() {
        prefs.setBoolean(PreferenceManager.KEY_AUTO_REDIAL_BUSY, true)
        prefs.setInt(PreferenceManager.KEY_REDIAL_ATTEMPTS, 2)
        prefs.setInt(PreferenceManager.KEY_REDIAL_DELAY, 5000)
        val sim = addSim("2")
        fun placed() = shadowOf(telecom).allOutgoingCalls
        fun busy() = phone.end(phone.add(phone.call(alice, Call.STATE_DIALING, line = sim)), DisconnectCause.BUSY)
        busy()
        pass(4900)
        assertTrue(placed().isEmpty())
        pass(200)
        assertEquals("tel:%2B33612345678", placed().single().address.toString())
        assertEquals(sim, placed().single().extras.getParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE))
        busy()
        pass(5100)
        assertEquals(2, placed().size)
        busy()
        pass(5100)
        assertEquals("no more", 2, placed().size)
        busy()
        pass(5100)
        assertEquals("a new series", 3, placed().size)
    }

    /** As Telecom does two seconds after the last call. */
    private fun letServiceGo(): FakeTelecom {
        phone.close()
        return FakeTelecom()
    }

    @Test
    fun aBusyNumberIsRedialledThoughTelecomLetsTheServiceGoInTheMeantime() {
        prefs.setBoolean(PreferenceManager.KEY_AUTO_REDIAL_BUSY, true)
        prefs.setInt(PreferenceManager.KEY_REDIAL_ATTEMPTS, 1)
        fun placed() = shadowOf(telecom).allOutgoingCalls
        phone.end(phone.add(phone.call(alice, Call.STATE_DIALING)), DisconnectCause.BUSY)
        val next = letServiceGo()
        pass(3100)
        assertEquals(1, placed().size)
        next.end(next.add(next.call(alice, Call.STATE_DIALING)), DisconnectCause.BUSY)
        pass(3100)
        assertEquals("the attempts are still counted", 1, placed().size)
        next.close()
    }

    @Test
    fun anotherCallTakesThePlaceOfTheOneToRedial() {
        prefs.setBoolean(PreferenceManager.KEY_AUTO_REDIAL_BUSY, true)
        phone.end(phone.add(phone.call(alice, Call.STATE_DIALING)), DisconnectCause.BUSY)
        phone.rings("0476000001")
        pass(10_000)
        assertTrue(shadowOf(telecom).allOutgoingCalls.isEmpty())
    }

    @Test
    fun aBusyNumberIsLeftAloneWithoutTheSetting() {
        phone.end(phone.add(phone.call(alice, Call.STATE_DIALING)), DisconnectCause.BUSY)
        pass(10_000)
        assertTrue(shadowOf(telecom).allOutgoingCalls.isEmpty())
    }

    @Test
    fun onlyACallThatConnectedIsSaidToHaveEnded() {
        var ended = 0
        val watch = CoroutineScope(Dispatchers.Main).also { it.launch { CallService.connectedCallEnded.collect { ended++ } } }
        phone.end(phone.rings(alice))
        assertEquals(0, ended)
        phone.end(phone.talksTo(alice))
        assertEquals(1, ended)
        watch.cancel()
    }

    // Forwarded calls

    @Test
    fun aForwardedCallSaysWhereItCameFrom() {
        val call = phone.rings(alice)
        assertNull(CallService.forwarding.value[call])
        phone.forward(call, "111", "222")
        assertEquals(CallForwarding(listOf("111", "222")), CallService.forwarding.value[call])
        phone.end(call)
        assertTrue(CallService.forwarding.value.isEmpty())
    }

    @Test
    fun theNetworksNoticeIsEnough() {
        fun notice(type: Int, code: Int) = Bundle().apply {
            putInt(CallService.EXTRA_NOTIFICATION_TYPE, type)
            putInt(CallService.EXTRA_NOTIFICATION_CODE, code)
        }
        val call = phone.rings(alice)
        phone.networkEvent(call, CallService.EVENT_SUPPLEMENTARY_SERVICE_NOTIFICATION, notice(0, 0))
        phone.networkEvent(call, CallService.EVENT_SUPPLEMENTARY_SERVICE_NOTIFICATION, notice(1, 2))
        phone.networkEvent(call, "another", notice(1, 0))
        assertNull(CallService.forwarding.value[call])
        phone.networkEvent(call, CallService.EVENT_SUPPLEMENTARY_SERVICE_NOTIFICATION, notice(1, 0))
        assertEquals(CallForwarding(emptyList()), CallService.forwarding.value[call])
    }
}
