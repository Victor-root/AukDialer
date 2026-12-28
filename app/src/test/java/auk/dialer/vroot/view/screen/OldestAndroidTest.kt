package auk.dialer.vroot.view.screen

import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallActivity
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.leaveVoicemail
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.openContact
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.openWelcome
import auk.dialer.vroot.testing.placedCalls
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpFirstStart
import auk.dialer.vroot.testing.setUpPhone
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

/** A tour of the app on the oldest Android it installs on, where what came with later ones is missing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class OldestAndroidTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
    }

    @Test
    fun theTabsOpen() {
        auk.save("Alice Durand", "0612345678")
        logCall("0476000001", System.currentTimeMillis())
        leaveVoicemail("0476000002", System.currentTimeMillis())
        screen.open()
        screen.waitUntil("the call") { screen.sees("04 76 00 00 01") }
        screen.tap(R.string.nav_contacts)
        screen.waitUntil("the contact") { screen.sees("Alice Durand") }
        screen.tap(R.string.nav_favorites)
        screen.tap(R.string.nav_voicemail)
        screen.waitUntil("the message") { screen.sees("04 76 00 00 02") }
        screen.tap(R.string.nav_recordings)
        screen.tap(R.string.top_bar_search_placeholder)
        screen.type("ali")
        screen.waitUntil("who is found") { screen.sees("Alice Durand") }
    }

    @Test
    fun aContactOpensAndIsChanged() {
        val id = auk.save("Alice Durand", "0612345678")
        screen.openContact(id)
        assertTrue(screen.sees("06 12 34 56 78"))
        screen.tap(R.string.action_edit)
        screen.waitUntil("the form") { screen.sees(R.string.contact_edit_first_name) }
        screen.type(R.string.contact_edit_first_name, "Aline")
        screen.tap(R.string.action_save)
        screen.waitUntil("her new name") { screen.sees("Aline Durand") }
    }

    @Test
    fun theDialpadCalls() {
        screen.open()
        screen.tap(R.string.content_desc_dialpad)
        "0476000001".forEach { screen.tap("$it") }
        screen.tap(R.string.action_call)
        assertEquals(listOf("tel:0476000001"), placedCalls.map { it.first })
    }

    @Test
    fun everySettingsPageOpens() {
        for (page in SettingsPage.entries) {
            screen.openSettings(page)
            val left = page == SettingsPage.Main || !screen.sees(R.string.settings_title)
            assertTrue("$page: ${screen.texts()}", left && screen.sees(R.string.action_back))
            screen.eachScreenful {}
        }
    }

    @Test
    fun aCallRingsAndIsAnswered() {
        val phone = auk.phone
        for (style in 0..3) {
            auk.get<PreferenceManager>().setInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, style)
            val call = phone.rings("0476000001")
            screen.open(CallActivity::class.java)
            assertTrue("$style: ${screen.texts()}", screen.sees("04 76 00 00 01"))
            phone.end(call)
            phone.remove(call)
        }
        phone.talksTo("0476000001")
        screen.open(CallActivity::class.java)
        assertTrue("${screen.texts()}", screen.sees(R.string.action_mute))
    }

    @Test
    fun theFirstStartGoesToItsEnd() {
        auk.setUpFirstStart()
        screen.openWelcome(R.string.onboarding_ready_title)
        screen.tap(R.string.onboarding_finish)
        assertTrue(screen.sees(R.string.nav_recents))
        assertTrue(auk.get<PreferenceManager>().getBoolean(PreferenceManager.KEY_ONBOARDING_SHOWN, false))
    }
}
