package auk.dialer.vroot.view.screen.settings

import android.app.NotificationManager
import android.telecom.TelecomManager
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.DebugCallScenario
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.JournalRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.copied
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.setUpPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The tools of the test builds, at the bottom of the settings. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class DebugSettingsTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val journal = JournalRule()
    @get:Rule(order = 2) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private val scenario get() = DebugCallScenario.load(prefs)

    @Before
    fun setUp() {
        auk.setUpPhone()
        prefs = auk.get()
        screen.openSettings()
    }

    private fun seconds(count: Int) = app.getString(R.string.settings_debug_call_seconds, count)
    private fun choose(setting: Int, answer: String) {
        screen.tap(setting)
        screen.tap(answer)
        // Told on its row, somewhere on the page.
        screen.scrollTo(answer)
    }
    private fun choose(setting: Int, answer: Int) = choose(setting, app.getString(answer))

    @Test
    fun theSimulatedCallIsAsSet() {
        screen.type(R.string.settings_debug_simulate_call_number_label, "0476000001")
        choose(R.string.settings_debug_call_presentation, R.string.settings_debug_call_presentation_payphone)
        choose(R.string.settings_debug_call_sim, app.getString(R.string.call_screen_sim_label, "2"))
        assertFalse(screen.sees(R.string.settings_debug_call_forwarded_from))
        choose(R.string.settings_debug_call_forwarding, R.string.settings_debug_call_forwarding_number)
        screen.type(R.string.settings_debug_call_forwarded_from, "0476000002")
        choose(R.string.settings_debug_call_delay, seconds(10))
        choose(R.string.settings_debug_call_hang_up, seconds(15))
        assertFalse(screen.sees(R.string.settings_debug_call_second_number))
        choose(R.string.settings_debug_call_second, seconds(30))
        screen.type(R.string.settings_debug_call_second_number, "0476000003")
        assertEquals(
            DebugCallScenario("0476000001", TelecomManager.PRESENTATION_PAYPHONE, 2, DebugCallScenario.FORWARDING_FROM_NUMBER, "0476000002", 10, 15, 30, "0476000003"),
            scenario
        )
    }

    @Test
    fun theNotificationsAreShownTogether() {
        screen.tap(R.string.settings_debug_notifications)
        screen.waitUntil("all of them") { app.getSystemService(NotificationManager::class.java).activeNotifications.size >= 3 }
    }

    @Test
    fun theJournalIsCopied() {
        screen.tap(R.string.settings_debug_journal)
        screen.waitUntil("the journal") { copied?.contains("screen: ") == true }
        assertTrue("ready for GitHub", "<details>" in copied!!)
    }
}
