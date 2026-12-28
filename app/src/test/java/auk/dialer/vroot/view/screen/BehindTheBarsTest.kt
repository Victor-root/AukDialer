package auk.dialer.vroot.view.screen

import android.graphics.Insets
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallActivity
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.openContact
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.view.screen.settings.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** With a status bar and a navigation bar over the app, nothing to read or touch is left under them. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class BehindTheBarsTest(private val look: String, private val onEdge: Boolean, private val glass: Boolean) {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private val under = mutableListOf<String>()

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        auk.get<PreferenceManager>().run {
            setBoolean(PreferenceManager.KEY_EDGE_TO_EDGE, onEdge)
            setGlassEffect(glass)
        }
        screen.bars = Insets.of(0, 60, 0, 96)
    }

    private fun check(place: String) {
        var isAtTheTop = true
        screen.eachScreenful {
            under += screen.underBars(onTheWayDown = !isAtTheTop).map { "$place: $it" }
            isAtTheTop = false
        }
    }
    private fun nothingUnder() = assertEquals(look, emptyList<String>(), under)

    @Test
    fun theTabs() {
        for (n in 10..40) {
            auk.save("Personne $n", "04760000$n")
            logCall("04760000$n", System.currentTimeMillis() - n * 60_000L)
        }
        screen.open()
        screen.waitUntil("the calls") { screen.sees("Personne 10") }
        for (tab in listOf(R.string.nav_contacts, R.string.nav_favorites, R.string.nav_voicemail, R.string.nav_recordings, R.string.nav_recents)) {
            screen.tap(tab)
            check(screen.texts().first())
        }
        nothingUnder()
    }

    @Test
    fun theSideMenu() {
        auk.get<PreferenceManager>().setBoolean(PreferenceManager.KEY_SIDE_MENU, true)
        screen.open()
        check("without the lower bar")
        screen.tap(R.string.content_desc_open_menu)
        assertTrue(screen.sees(R.string.drawer_subtitle))
        check("menu")
        nothingUnder()
    }

    @Test
    fun theDialpadAndAContact() {
        val id = auk.save("Alice Durand", "0612345678")
        screen.open()
        screen.tap(R.string.content_desc_dialpad)
        listOf("0", "6").forEach(screen::tap)
        check("dialpad")
        screen.openContact(id)
        check("page")
        screen.openContact(id)
        screen.tap(R.string.action_edit)
        check("form")
        nothingUnder()
    }

    @Test
    fun theSettings() {
        for (page in SettingsPage.entries) {
            screen.openSettings(page)
            check(page.name)
        }
        nothingUnder()
    }

    @Test
    fun aCall() {
        val phone = auk.phone
        for (style in 0..3) {
            auk.get<PreferenceManager>().setInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, style)
            val call = phone.rings("0476000001")
            screen.open(CallActivity::class.java)
            check("ringing $style")
            phone.end(call)
            phone.remove(call)
        }
        phone.talksTo("0476000001")
        screen.open(CallActivity::class.java)
        check("call")
        nothingUnder()
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun looks() = listOf(
            arrayOf<Any>("bands", false, false), arrayOf<Any>("edge to edge", true, false), arrayOf<Any>("glass", false, true), arrayOf<Any>("glass edge to edge", true, true)
        )
    }
}
