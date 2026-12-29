package auk.dialer.vroot.view.screen

import android.telecom.Call
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallActivity
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.goOnInWelcome
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.setUpFirstStart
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

/** The texts of each language on a narrow phone. */
@RunWith(ParameterizedRobolectricTestRunner::class)
class TextFitTest(private val language: String) {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private val cut = mutableListOf<String>()
    private fun look(page: String) { cut += screen.cutTexts().map { "$page: $it" } }

    @Before
    fun setUp() {
        RuntimeEnvironment.setQualifiers("$language-w360dp-h740dp-xhdpi")
        auk.setUpPhone()
    }

    @After
    fun tearDown() = assertEquals(emptyList<String>(), cut.distinct() - LEFT_TO_SHORTEN)

    @Test
    fun everySettingIsWrittenInFull() {
        for (page in SettingsPage.entries) {
            screen.openSettings(page)
            screen.eachScreenful { look("$page") }
        }
    }

    @Test
    fun soAreTheWelcomePages() {
        auk.setUpFirstStart()
        screen.open()
        while (true) {
            val title = screen.texts().first()
            screen.eachScreenful { look(title) }
            if (screen.sees(R.string.onboarding_finish)) break
            screen.goOnInWelcome()
        }
    }

    @Test
    fun soIsTheTabAPhoneStartsWith() {
        auk.get<PreferenceManager>().setShowHeaderFilters(true)
        screen.open()
        for (tab in listOf(R.string.nav_favorites, R.string.nav_contacts, R.string.nav_voicemail, R.string.nav_recordings, R.string.nav_recents)) {
            if (!screen.sees(tab)) continue
            screen.tap(tab, screen.placesOf(app.getString(tab)).lastIndex)
            screen.settle()
            look(app.getString(tab))
        }
        screen.tap(R.string.content_desc_dialpad)
        screen.settle()
        look("dialpad")
    }

    @Test
    fun soIsACall() {
        val prefs = auk.get<PreferenceManager>()
        for (style in 0..3) {
            prefs.setInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, style)
            val call = auk.phone.rings("0476000001")
            screen.open(CallActivity::class.java)
            look("ringing $style")
            auk.phone.move(call, Call.STATE_ACTIVE)
            screen.settle()
            look("talking")
            auk.phone.rings("0612345678").let { second ->
                screen.settle()
                look("a second call")
                auk.phone.end(second)
            }
            auk.phone.end(call)
            screen.settle(5)
        }
    }

    companion object {
        // The title of the page, in Russian.
        private const val LEFT_TO_SHORTEN = "Backup: Резервное копирование и восстановление"

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages() = listOf("en-rUS", "fr-rFR", "de-rDE", "es-rES", "pl-rPL", "ru-rRU", "zh-rCN", "b+zh+Hant")
    }
}
