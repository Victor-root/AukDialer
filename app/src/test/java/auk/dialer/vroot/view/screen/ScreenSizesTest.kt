package auk.dialer.vroot.view.screen

import android.telecom.Call
import android.telecom.CallAudioState
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallActivity
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.openContact
import auk.dialer.vroot.testing.openWelcome
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpFirstStart
import auk.dialer.vroot.testing.setUpPhone
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The screens on phones of every shape: every button whole, none over another. */
@RunWith(ParameterizedRobolectricTestRunner::class)
class ScreenSizesTest(private val shape: String, private val qualifiers: String, private val textSize: Float) {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager

    @Before
    fun setUp() {
        RuntimeEnvironment.setQualifiers("fr-rFR-$qualifiers")
        RuntimeEnvironment.setFontScale(textSize)
        setAndroidClockToNow()
        auk.setUpPhone()
        prefs = auk.get()
    }

    private val wrong = mutableListOf<String>()
    private fun look(place: String) { wrong += screen.misplaced().map { "$place: $it" } }
    private fun check() = assertEquals(shape, emptyList<String>(), wrong)

    @Test
    fun aCallThatRings() {
        for (style in 0..3) {
            prefs.setInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, style)
            val call = auk.phone.rings("0476000001")
            screen.open(CallActivity::class.java)
            look("style $style")
            auk.phone.end(call)
            auk.phone.remove(call)
        }
        check()
    }

    @Test
    fun aCallUnderWay() {
        val first = auk.phone.talksTo("0476000001")
        auk.phone.hear(CallAudioState.ROUTE_EARPIECE)
        screen.open(CallActivity::class.java)
        look("one call")
        screen.tap(R.string.action_keypad)
        look("its keypad")
        screen.back()
        auk.phone.rings("0476000002")
        screen.settle()
        look("another rings")
        auk.phone.move(first, Call.STATE_HOLDING)
        look("one on hold")
        check()
    }

    @Test
    fun theTabsAndTheDialpad() {
        auk.save("Alice Durand", "0612345678")
        screen.open()
        for (tab in listOf(R.string.nav_contacts, R.string.nav_favorites, R.string.nav_voicemail, R.string.nav_recordings, R.string.nav_recents)) {
            screen.tap(tab)
            look(screen.texts().first())
        }
        screen.tap(R.string.content_desc_dialpad)
        look("dialpad")
        listOf("0", "6", "1", "2").forEach(screen::tap)
        look("dialpad with a number")
        check()
    }

    @Test
    fun aContact() {
        val id = auk.save("Alice Durand", "0612345678", "0476000001")
        screen.openContact(id)
        look("page")
        screen.tap(R.string.contact_details_call)
        look("numbers to choose from")
        screen.back()
        screen.tap(R.string.action_edit)
        screen.scrollTo(R.string.contact_edit_first_name)
        look("form")
        check()
    }

    @Test
    fun theFirstStart() {
        auk.setUpFirstStart()
        for (page in listOf(
            R.string.onboarding_welcome_title, R.string.onboarding_essentials_title, R.string.onboarding_colors_title, R.string.onboarding_navigation_title,
            R.string.onboarding_call_title, R.string.onboarding_contacts_title, R.string.onboarding_options_title, R.string.onboarding_ready_title
        )) {
            screen.openWelcome(page)
            look(screen.texts().first())
        }
        check()
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun shapes() = listOf(
            arrayOf<Any>("a small phone", "w320dp-h568dp-xhdpi", 1f),
            arrayOf<Any>("a phone with large text", "w360dp-h740dp-xhdpi", 1.5f),
            arrayOf<Any>("a phone lying down", "w740dp-h360dp-land-xhdpi", 1f),
            arrayOf<Any>("a tablet", "w800dp-h1280dp-xhdpi", 1f)
        )
    }
}
