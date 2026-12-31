package auk.dialer.vroot.view.screen

import android.content.Intent
import android.net.Uri
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallActivity
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.letPass
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.leaveVoicemail
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.openContact
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.view.screen.settings.SettingsPage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Whether every text of the app stands out from what is behind it, in each look the settings give. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class LooksTest(private val look: String, private val dark: Boolean, private val on: List<String>) {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()
    private val faint = mutableListOf<String>()

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        if (dark) RuntimeEnvironment.setQualifiers("+night")
        val prefs = auk.get<PreferenceManager>()
        prefs.setBoolean(PreferenceManager.KEY_VIVID_COLORS, PreferenceManager.KEY_VIVID_COLORS in on)
        prefs.setBoolean(PreferenceManager.KEY_SHOW_HEADER_FILTERS, true)
        for (key in on - PreferenceManager.KEY_GLASS_EFFECT) prefs.setBoolean(key, true)
        if (PreferenceManager.KEY_GLASS_EFFECT in on) prefs.setGlassEffect(true)
    }

    private fun look(place: String) {
        faint += screen.faintTexts().filterNot { DEBUG_ONLY in it }.map { "$place: $it" }
    }

    @After
    fun nothingIsFaint() = assertEquals(look, emptyList<String>(), faint.distinct())

    @Test
    fun theTabsAndTheDialpad() {
        auk.save("Alice Durand", "0612345678")
        for (number in listOf("0612345678", "0476000001")) logCall(number, System.currentTimeMillis())
        leaveVoicemail("0476000002", System.currentTimeMillis())
        screen.open()
        for (tab in listOf(R.string.nav_recents, R.string.nav_contacts, R.string.nav_favorites, R.string.nav_voicemail, R.string.nav_recordings)) {
            screen.tap(tab)
            auk.rest()
            screen.settle()
            look("tab $tab")
        }
        screen.open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:0612")))
        look("dialpad")
    }

    @Test
    fun aContactAndItsForm() {
        val alice = auk.save("Alice Durand", "0612345678", "0476000003")
        screen.openContact(alice)
        screen.eachScreenful { look("contact") }
        // Back to its top, where the header is in every look.
        screen.openContact(alice)
        screen.tap(R.string.action_edit)
        screen.waitUntil("the form") { screen.sees(R.string.contact_edit_first_name) }
        // The one being typed in takes the accent.
        screen.type(R.string.contact_edit_first_name, "Alice")
        look("field")
        screen.eachScreenful { look("form") }
        screen.tap(R.string.contact_edit_add_date)
        look("calendar")
    }

    @Test
    fun theSettings() {
        for (page in SettingsPage.entries) {
            screen.openSettings(page)
            screen.eachScreenful { look("$page") }
        }
    }

    @Test
    fun theCallScreen() {
        val phone = auk.phone
        for (style in 0..3) {
            auk.get<PreferenceManager>().setInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, style)
            val call = phone.rings("0476000001")
            screen.open(CallActivity::class.java)
            // All the way round for what moves behind it.
            repeat(8) { letPass(BACKGROUND_LOOP_MS / 8); look("ringing $style") }
            phone.end(call)
            phone.remove(call)
        }
        phone.talksTo("0476000001")
        screen.open(CallActivity::class.java)
        look("talking")
        screen.tap(R.string.action_keypad)
        look("keypad")
    }

    @Test
    fun theCallScreenWithAnotherCall() {
        auk.phone.talksTo("0476000001")
        auk.phone.rings("0476000002")
        screen.open(CallActivity::class.java)
        repeat(8) { letPass(BACKGROUND_LOOP_MS / 8); look("another call ringing") }
    }

    companion object {
        // The mark of the debug tools, absent from what users get.
        private const val DEBUG_ONLY = "\"DEBUG\""
        private const val BACKGROUND_LOOP_MS = 48_000L

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun looks() = with(PreferenceManager) {
            listOf(
                arrayOf("light and vivid", false, listOf(KEY_VIVID_COLORS)), arrayOf("light and soft", false, listOf<String>()),
                arrayOf("dark and vivid", true, listOf(KEY_VIVID_COLORS)), arrayOf("black and soft", true, listOf(KEY_AMOLED_MODE)),
                arrayOf("glass", false, listOf(KEY_VIVID_COLORS, KEY_GLASS_EFFECT, KEY_EDGE_TO_EDGE)),
                arrayOf("dark glass", true, listOf(KEY_VIVID_COLORS, KEY_GLASS_EFFECT))
            )
        }
    }
}
