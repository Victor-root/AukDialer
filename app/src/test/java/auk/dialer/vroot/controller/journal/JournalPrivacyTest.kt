package auk.dialer.vroot.controller.journal

import auk.dialer.vroot.modal.data.IncomingRule
import android.Manifest
import android.bluetooth.BluetoothDevice
import android.graphics.Color
import android.media.MediaRecorder.AudioSource
import android.os.Bundle
import android.os.PersistableBundle
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import android.telephony.CarrierConfigManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.work.testing.WorkManagerTestInitHelper
import auk.dialer.vroot.controller.CallRecorder
import auk.dialer.vroot.controller.RecordingLocation
import auk.dialer.vroot.controller.util.NumberTagStore
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.vvm.OmtpStatusParser
import auk.dialer.vroot.controller.vvm.VvmCredentialsStore
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactSaveResult
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.modal.`interface`.IVoicemailRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeKeystore
import auk.dialer.vroot.testing.FakeMediaProvider
import auk.dialer.vroot.testing.FakeRecorder
import auk.dialer.vroot.testing.JournalRule
import auk.dialer.vroot.testing.Mailbox
import auk.dialer.vroot.testing.addSim
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.lineOf
import auk.dialer.vroot.testing.setDefaultDialer
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.subscription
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
import org.robolectric.shadows.ShadowBluetoothDevice
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from

/** The journal is sent to strangers: whatever goes on in the app, nobody can be told from it. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [FakeRecorder::class])
class JournalPrivacyTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val journal = JournalRule()
    @get:Rule(order = 2) val mailbox = Mailbox()

    private lateinit var contacts: IContactsRepository
    private lateinit var prefs: PreferenceManager
    // In every form a number or a name may take.
    private val secrets = listOf(
        "zebulon", "quirrel", "garage", "louche", "perso", "0612345678", "612345678", "06 12", "6 12 34", "12-34", "0798", "98765432",
        "example.org", "carrier.example"
    )

    private fun checkNobodyIsTold(vararg expected: String) {
        val text = journal.copied
        for (event in expected) assertTrue("nothing about \"$event\" in $text", event in text)
        for (secret in secrets) {
            assertFalse("\"$secret\" is told: ${text.lines().filter { secret in it.lowercase() }}", secret in text.lowercase())
        }
    }

    @Before
    fun setUp() {
        grant(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.RECORD_AUDIO, Manifest.permission.SEND_SMS)
        setDefaultDialer()
        shadowOf(app.getSystemService(SubscriptionManager::class.java)).setReadPhoneStatePermission(true)
        setSubscriptions(subscription(1, 0, "Zebulon perso", Color.RED), subscription(2, 1, "Garage", Color.BLUE))
        contacts = auk.get()
        prefs = auk.get()
    }

    @Test
    fun aCallFromAContactFromItsStartToItsEnd() {
        assertEquals(ContactSaveResult.SAVED, contacts.saveContact(Contact(id = "", name = "Zebulon Quirrel", phoneNumbers = listOf("06 12 34 56 78"))))
        FakeRecorder.forget()
        FakeRecorder.loudness[AudioSource.VOICE_CALL] = 5000
        FakeMediaProvider.install()
        prefs.setInt(PreferenceManager.KEY_RECORDING_LOCATION, RecordingLocation.Private.value)
        prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING, true)
        prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING_AUTO, true)
        val call = auk.phone.call("+33612345678", line = addSim("1", "Zebulon perso"), displayName = "QUIRREL ZEBULON")
        auk.phone.add(call)
        auk.phone.forward(call, "+33798765432")
        auk.phone.press("ACTION_ANSWER")
        auk.phone.move(call, Call.STATE_ACTIVE)
        auk.phone.hear(CallAudioState.ROUTE_SPEAKER, muted = true)
        auk.phone.networkEvent(call, "org.example.event.CALLER_CHANGED", Bundle().apply { putString("org.example.extra.CALLER", "Quirrel") })
        auk.waitUntil("it records") { CallRecorder.isRecording.value }
        CallRecorder.stop(app)
        auk.phone.move(call, Call.STATE_DISCONNECTED, DisconnectCause(DisconnectCause.REMOTE, "Quirrel", "Zebulon Quirrel hung up", "Bye Zebulon Quirrel 0612345678"))
        auk.phone.remove(call)
        val name = callName(call)
        checkNobodyIsTold(
            "$name: added, incoming, ringing, on SIM 1, number shown", "$name: network event CALLER_CHANGED, with CALLER\n", "$name is from a contact", "$name: forwarded, through 1 numbers",
            "$name: now disconnected, hung up at the other end, network reason: Bye …\n", "recording: under way"
        )
    }

    @Test
    fun aMissedCallFromAPrivateContactAndATaggedNumber() {
        contacts.saveContact(Contact(id = "p", name = "Zebulon Quirrel", phoneNumbers = listOf("0612345678"), isPrivate = true))
        auk.get<NumberTagStore>().set("0798765432", "Livreur louche", null, null)
        val hidden = auk.phone.rings("0612345678")
        auk.rest()
        auk.phone.end(hidden, DisconnectCause.MISSED, "Zebulon")
        val tagged = auk.phone.rings("0798765432")
        auk.rest()
        auk.phone.end(tagged, DisconnectCause.MISSED)
        val withheld = auk.phone.call(null, presentation = TelecomManager.PRESENTATION_RESTRICTED)
        auk.phone.add(withheld)
        auk.phone.end(withheld, DisconnectCause.MISSED)
        checkNobodyIsTold("${callName(hidden)} is from a private contact", "${callName(tagged)} is from no contact", "number hidden", "missed")
    }

    @Test
    fun aMailboxThatRefusesItsLoginOrIsGone() {
        FakeKeystore.install()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        lineOf(1)
        shadowOf(app.getSystemService(CarrierConfigManager::class.java)).setConfigForSubId(1, PersistableBundle().apply {
            putString(CarrierConfigManager.KEY_VVM_TYPE_STRING, TelephonyManager.VVM_TYPE_OMTP)
            putString(CarrierConfigManager.KEY_VVM_DESTINATION_NUMBER_STRING, "0798765432")
        })
        val repository = auk.get<IVoicemailRepository>()
        fun login(password: String) =
            VvmCredentialsStore(app).store(1, OmtpStatusParser.parseStatus("STATUS", mailbox.settings(password = password))!!)
        login(Mailbox.PASSWORD)
        mailbox.receive("0798765432@carrier.example")
        assertEquals(1, repository.syncNow().getOrThrow())
        login("Quirrel")
        assertTrue(repository.syncNow().isFailure)
        mailbox.close()
        assertTrue(repository.syncNow().isFailure)
        checkNobodyIsTold("voicemail", "FAILED")
    }

    @Test
    fun everySettingThatHoldsSomethingOfTheUsers() {
        prefs.setLastUsedNumber("Quirrel", "0612345678")
        prefs.setFavoriteNumber("Quirrel", "0612345678")
        prefs.setContactSim("Quirrel", "612345678")
        prefs.setIncomingRule("Quirrel", IncomingRule.HangUp)
        prefs.setFavoriteEmail("Quirrel", "zebulon@example.org")
        prefs.setFavoritesOrder(listOf("Quirrel", "Zebulon"))
        prefs.setContactBackground("Quirrel", "file:///zebulon.jpg")
        prefs.setContactBackgroundForNumber("0612345678", "file:///zebulon.jpg")
        prefs.setVisibleAccounts(setOf("zebulon@example.org"))
        prefs.setString(PreferenceManager.simNameKey("612345678"), "Zebulon")
        for (key in listOf(PreferenceManager.KEY_FAKE_CALL_NAME, PreferenceManager.KEY_FAKE_CALL_NUMBER, PreferenceManager.KEY_FAKE_CALL_AUDIO_NAME,
            PreferenceManager.KEY_VOICEMAIL_NUMBER, PreferenceManager.KEY_VOICEMAIL_RINGTONE)) prefs.setString(key, "Zebulon 0612345678")
        checkNobodyIsTold("last_used_number_…=set", "favorite_number_…=set", "contact_background_num_…=set", "sim_name_…=set", "fake_call_name=set")
    }

    @Test
    fun theHeadsetByItsKindAndTheAccountByItsKind() {
        assertEquals("in an account of com.google", accountKind("com.google"))
        assertEquals("on the phone itself", accountKind(null))
        assertEquals("no contact", contactKind(null))
        assertEquals("a private contact", contactKind(Contact(id = "p12", name = "Zebulon")))
        assertEquals("a contact", contactKind(Contact(id = "12", name = "Zebulon")))
        val device = ShadowBluetoothDevice.newInstance("00:11:22:33:44:55")
        shadowOf(device).setName("Zebulon's headset")
        @Suppress("DEPRECATION")
        val state = ReflectionHelpers.callConstructor(
            CallAudioState::class.java, from(Boolean::class.javaPrimitiveType, false), from(Int::class.javaPrimitiveType, CallAudioState.ROUTE_BLUETOOTH),
            from(Int::class.javaPrimitiveType, CallAudioState.ROUTE_BLUETOOTH or CallAudioState.ROUTE_EARPIECE),
            from(BluetoothDevice::class.java, device), from(Collection::class.java, listOf(device))
        )
        assertEquals("on bluetooth; possible: earpiece, bluetooth; microphone open; Bluetooth: class unknown in use", audioState(state))
        assertEquals("no audio state", audioState(null))
    }
}
