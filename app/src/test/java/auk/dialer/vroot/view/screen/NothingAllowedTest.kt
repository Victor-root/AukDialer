package auk.dialer.vroot.view.screen

import android.content.Intent
import android.net.Uri
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallActivity
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setDefaultDialer
import auk.dialer.vroot.view.screen.settings.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A tour of the app chosen for calls but refused every permission: nothing may crash, and calls are still taken. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class NothingAllowedTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    @Before
    fun setUp() {
        setAndroidClockToNow()
        setDefaultDialer()
        logCall("0476000001", System.currentTimeMillis())
        auk.contacts.refused = true
        auk.calls.refused = true
        auk.voicemails.refused = true
        auk.get<PreferenceManager>().setBoolean(PreferenceManager.KEY_ONBOARDING_SHOWN, true)
    }

    @Test
    fun theTabsAskForWhatTheyNeed() {
        screen.open()
        val asked = listOf(
            R.string.nav_recents to R.string.recents_permission_title, R.string.nav_contacts to R.string.contacts_permission_rationale,
            R.string.nav_favorites to R.string.favorites_permission_title, R.string.nav_voicemail to null, R.string.nav_recordings to null
        )
        for ((tab, title) in asked) {
            screen.tap(tab)
            assertTrue("${screen.texts()}", screen.isOn(tab) && (title == null || screen.sees(title)))
        }
        assertTrue("none of it is made up", screen.texts().none { "04 76" in it })
    }

    @Test
    fun everySettingsPageOpens() {
        for (page in SettingsPage.entries) {
            screen.openSettings(page)
            assertTrue("$page: ${screen.texts()}", screen.sees(R.string.action_back))
            screen.eachScreenful {}
        }
    }

    @Test
    fun theDialpadAndTheFormOpen() {
        screen.open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:0476000001")))
        assertTrue("${screen.texts()}", screen.sees("0476000001"))
        screen.open(Intent(Intent.ACTION_INSERT))
        assertTrue("${screen.texts()}", screen.sees(R.string.contact_edit_first_name))
    }

    @Test
    fun aCallIsTakenAllTheSame() {
        val phone = auk.phone
        val call = phone.rings("0476000001")
        screen.open(CallActivity::class.java)
        assertTrue("${screen.texts()}", screen.sees("04 76 00 00 01"))
        phone.move(call, android.telecom.Call.STATE_ACTIVE)
        screen.settle()
        for (button in listOf(R.string.action_mute, R.string.action_keypad)) screen.tap(button)
        phone.end(call)
        assertEquals("the call is over", 0, phone.service.calls.size)
    }
}
