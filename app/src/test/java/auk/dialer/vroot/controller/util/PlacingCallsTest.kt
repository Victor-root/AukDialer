package auk.dialer.vroot.controller.util

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import auk.dialer.vroot.R
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.addSim
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.setDefaultDialer
import auk.dialer.vroot.testing.shadowApp
import auk.dialer.vroot.testing.telecom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class PlacingCallsTest {
    @get:Rule
    val auk = AppRule()

    private lateinit var prefs: PreferenceManager
    private val placed get() = shadowOf(telecom).allOutgoingCalls.single()
    private val lineUsed get() = placed.extras.getParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, PhoneAccountHandle::class.java)

    @Before
    fun setUp() {
        prefs = PreferenceManager(app)
        grant(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)
    }

    private fun save(number: String): String {
        val contacts = auk.get<IContactsRepository>()
        contacts.saveContact(Contact(id = "", name = "Alice", phoneNumbers = listOf(number)))
        return contacts.getContacts().single().id
    }

    @Test
    fun aCallGoesOutToTheNumberWithTheSimLeftToThePhone() {
        makeCall(app, "0612345678")
        assertEquals("tel:0612345678", placed.address.toString())
        assertNull(lineUsed)
    }

    @Test
    fun aZeroWrittenInBracketsIsNotDialled() {
        makeCall(app, "+33 (0)4 76 00 00 01")
        assertEquals("+33476000001", placed.address.schemeSpecificPart)
    }

    @Test
    fun aHashReachesTheNetworkRatherThanEndingTheAddress() {
        makeCall(app, "#31#0612345678")
        assertEquals("#31#0612345678", placed.address.schemeSpecificPart)
        assertNull(placed.address.fragment)
    }

    @Test
    fun theVoicemailIsCalledByItsOwnAddress() {
        makeCall(app, "voicemail:")
        assertEquals("voicemail", placed.address.scheme)
    }

    @Test
    fun aSimChosenForTheCallWinsOverTheContactsAndTheDefault() {
        val sims = listOf(addSim("one"), addSim("two"), addSim("three"))
        prefs.setInt("default_sim", 1)
        prefs.setContactSim(save("0612345678"), "two")
        makeCall(app, "0612345678", accountHandle = sims[2])
        assertEquals("three", lineUsed?.id)
    }

    @Test
    fun theSimOfTheContactWinsOverTheDefault() {
        addSim("one"); addSim("two")
        prefs.setInt("default_sim", 1)
        prefs.setContactSim(save("0612345678"), "two")
        makeCall(app, "+33 6 12 34 56 78")
        assertEquals("two", lineUsed?.id)
    }

    @Test
    fun theSimOfAContactKnownToTheCallerIsUsed() {
        addSim("one"); addSim("two")
        prefs.setContactSim("77", "two")
        makeCall(app, "0612345678", contactId = "77")
        assertEquals("two", lineUsed?.id)
    }

    @Test
    fun aContactSimNoLongerInThePhoneFallsBackToTheDefault() {
        addSim("one"); addSim("two")
        prefs.setInt("default_sim", 2)
        prefs.setContactSim(save("0612345678"), "gone")
        makeCall(app, "0612345678")
        assertEquals("two", lineUsed?.id)
    }

    @Test
    fun anotherContactsSimDoesNotCount() {
        addSim("one"); addSim("two")
        save("0612345678")
        prefs.setContactSim("999", "two")
        makeCall(app, "0612345678")
        assertNull(lineUsed)
    }

    @Test
    fun withASingleSimNoneIsImposed() {
        addSim("one")
        prefs.setContactSim(save("0612345678"), "one")
        makeCall(app, "0612345678")
        assertNull(lineUsed)
    }

    @Test
    fun theDefaultSimOfTheSettingsIsUsedWhileItIsThere() {
        val sims = listOf(addSim("one"), addSim("two"))
        prefs.setInt("default_sim", 2)
        assertEquals("two", sims.last().id)
        makeCall(app, "0612345678")
        assertEquals("two", lineUsed?.id)
    }

    @Test
    fun aDefaultSimBeyondThoseInThePhoneIsIgnored() {
        addSim("one"); addSim("two")
        prefs.setInt("default_sim", 3)
        makeCall(app, "0612345678")
        assertNull(lineUsed)
    }

    @Test
    fun theNumberCalledIsRememberedForItsContactOnly() {
        makeCall(app, "0612345678", contactId = "77")
        assertEquals("0612345678", prefs.getLastUsedNumber("77"))
        assertNull(prefs.getLastUsedNumber("78"))
    }

    @Test
    fun withoutTheRightToCallThePhonesDialerTakesOver() {
        shadowApp.denyPermissions(Manifest.permission.CALL_PHONE)
        makeCall(app, "0612345678")
        assertTrue(shadowOf(telecom).allOutgoingCalls.isEmpty())
        val handed = shadowApp.nextStartedActivity
        assertEquals(Intent.ACTION_DIAL, handed.action)
        assertEquals(Uri.parse("tel:0612345678"), handed.data)
        assertTrue(handed.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun airplaneModeIsReadFromThePhone() {
        assertFalse(isAirplaneModeOn(app))
        Settings.Global.putInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 1)
        assertTrue(isAirplaneModeOn(app))
    }

    @Test
    fun theVoicemailNumberIsKnownFromTheAddressTheSettingsOrThePhone() {
        for (none in listOf(null, "", " ", "0612345678")) assertFalse("$none", isVoicemailNumber(app, none))
        for (own in listOf("voicemail", "Voicemail:", "voicemail:123", " voicemail ")) assertTrue(own, isVoicemailNumber(app, own))

        assertFalse(isVoicemailNumber(app, "888"))
        prefs.setString(PreferenceManager.KEY_VOICEMAIL_NUMBER, "888")
        assertTrue(isVoicemailNumber(app, "888"))
        assertFalse(isVoicemailNumber(app, "123"))

        shadowOf(app.getSystemService(TelephonyManager::class.java)).setVoiceMailNumber("123")
        assertTrue(isVoicemailNumber(app, "123"))
        assertFalse(isVoicemailNumber(app, "0612345678"))
    }

    @Test
    fun theVoicemailNumberIsThatOfTheDefaultLineElseOfTheFirstElseOfTheNetwork() {
        assertNull(getSystemVoicemailNumber(app))
        shadowOf(app.getSystemService(TelephonyManager::class.java)).setVoiceMailNumber("111")
        assertEquals("111", getSystemVoicemailNumber(app))

        val first = addSim("one")
        val second = addSim("two")
        assertEquals("a line without a number", "111", getSystemVoicemailNumber(app))
        shadowOf(telecom).setVoicemailNumber(first, "222")
        shadowOf(telecom).setVoicemailNumber(second, "333")
        assertEquals("222", getSystemVoicemailNumber(app))
        shadowOf(telecom).setDefaultOutgoingPhoneAccount("tel", second)
        assertEquals("333", getSystemVoicemailNumber(app))

        shadowApp.denyPermissions(Manifest.permission.READ_PHONE_STATE)
        assertNull(getSystemVoicemailNumber(app))
    }

    @Test
    fun aLinkOpensInTheAppMadeForIt() {
        openLink(app, "https://example.org/page")
        shadowApp.nextStartedActivity.let {
            assertEquals(Intent.ACTION_VIEW, it.action)
            assertEquals("https://example.org/page", it.dataString)
            assertTrue(it.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        }
        openLink(app, "tel:0612345678")
        assertEquals(Intent.ACTION_DIAL, shadowApp.nextStartedActivity.action)
    }

    @Test
    fun aLinkNothingOpensIsSaidTo() {
        shadowApp.checkActivities(true)
        openLink(app, "https://example.org")
        assertEquals(app.getString(R.string.no_app_for_it), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun theAppKnowsItsVersion() {
        val installed = app.packageManager.getPackageInfo(app.packageName, 0)
        assertEquals(installed.versionName to installed.longVersionCode, getAppVersion(app))
    }

    @Test
    @Config(sdk = [29])
    fun theAppKnowsItsVersionOnAndroid10() {
        assertEquals(app.packageManager.getPackageInfo(app.packageName, 0).versionName, getAppVersion(app).first)
    }

    @Test
    fun theAppIsTheDefaultDialerWhileItHoldsTheRole() {
        assertFalse(isAlreadyDefaultDialer(app))
        setDefaultDialer()
        assertTrue(isAlreadyDefaultDialer(app))
        setDefaultDialer(false)
        assertFalse(isAlreadyDefaultDialer(app))
    }

    @Test
    fun askingToBeTheDefaultDialerGoesThroughAndroidsRoles() {
        assertEquals("android.app.role.action.REQUEST_ROLE", getDefaultDialerIntent(app).action)
        assertEquals("android.app.role.DIALER", getDefaultDialerIntent(app).getStringExtra("android.intent.extra.ROLE_NAME"))
    }
}
