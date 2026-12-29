package auk.dialer.vroot.controller.journal

import android.view.KeyEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.ui.geometry.Offset
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.Finger
import auk.dialer.vroot.testing.JournalRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.view.screen.settings.SettingsPage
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
import org.robolectric.util.ReflectionHelpers

/** What is touched, as the journal tells it: the app's own buttons by their name, nothing of the user's. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class TouchWatchTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val journal = JournalRule()
    @get:Rule(order = 2) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private val front: View get() = screen.windows().last()
    private val finger = Finger { front }
    /** Two of the app's texts read so: both are told. */
    private val favorites = "the tab nav_favorites/recents_favorites"
    private val longPress = ViewConfiguration.getLongPressTimeout().toLong()

    @Before
    fun setUp() {
        auk.setUpPhone()
        prefs = auk.get()
        prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_CONTACTS)
    }

    private fun open(page: SettingsPage? = null) {
        if (page == null) screen.open() else screen.openSettings(page)
        auk.waitUntil("the app's texts are known") { ReflectionHelpers.getField<Map<String, String>>(TouchWatch, "labels").isNotEmpty() }
    }

    /** What the journal says of what [act] touches. */
    private fun told(act: () -> Unit): List<String> {
        val before = journal.lines.size
        act()
        screen.settle()
        return journal.lines.drop(before).filter { line -> listOf("touch:", "key:", "dialog", "MainActivity: ").any(line::startsWith) }
    }
    private fun tap(label: Int) = told { finger.tap(screen.placeOf(label)) }
    private fun tap(label: String) = told { finger.tap(screen.placeOf(label)) }

    @Test
    fun aButtonIsNamedByItsTextInTheCode() {
        open()
        assertEquals(listOf("touch: tap on $favorites, MainActivity"), tap(R.string.nav_favorites))
        assertEquals(listOf("touch: tap on $favorites (already selected), MainActivity"), tap(R.string.nav_favorites))
    }

    @Test
    fun aSwitchSaysWhatItWas() {
        open(SettingsPage.Recording)
        assertEquals("touch: tap on the switch settings_call_recording (was off), MainActivity", tap(R.string.settings_call_recording).first())
        assertEquals("touch: tap on the switch settings_call_recording (was on), MainActivity", tap(R.string.settings_call_recording).first())
    }

    @Test
    fun nobodyIsNamed() {
        auk.save("Alice Durand", "0612345678")
        open()
        screen.waitUntil("her") { screen.sees("Alice Durand") }
        assertEquals(listOf("touch: tap on a button whose text is not told, MainActivity"), tap("Alice Durand"))
        screen.waitUntil("her page") { screen.sees("06 12 34 56 78") }
        assertTrue(tap("06 12 34 56 78").single().startsWith("touch: tap on the button "))
        assertFalse(listOf("Alice", "Durand", "0612", "06 12").any { it in journal.copied })
    }

    @Test
    fun whatIsDialedIsNotTold() {
        prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_RECENTS)
        open()
        screen.tap(R.string.content_desc_dialpad)
        screen.settle(seconds = 16)
        val keypad = "touch: tap on a keypad, whose keys are not told, MainActivity"
        assertEquals(listOf(keypad), told { listOf("4", "7", "0", "#").forEach { finger.tap(screen.placeOf(it)) } })
        assertEquals("not even that there was one more", emptyList<String>(), tap("4"))
        assertTrue(tap(R.string.action_call).single().contains("action_call"))
        screen.settle(seconds = 16)
        assertEquals("back to it later", listOf(keypad), tap("4"))
    }

    @Test
    fun whatIsTypedIsNotTold() {
        open()
        tap(R.string.top_bar_search_placeholder)
        screen.type("Alice")
        assertEquals(listOf("touch: tap on a text field, MainActivity"), tap("Alice"))
        assertFalse("Alice" in journal.copied)
    }

    @Test
    fun eachGestureHasItsWord() {
        open()
        val middle = Offset(400f, 1000f)
        fun slide(by: Offset) = told { finger.slide(middle, middle + by) }.first()
        assertEquals("touch: swipe up, MainActivity", slide(Offset(50f, -400f)))
        assertEquals("touch: swipe down, MainActivity", slide(Offset(50f, 400f)))
        assertEquals("touch: swipe left, MainActivity", slide(Offset(-300f, 50f)))
        assertEquals("touch: swipe right, MainActivity", slide(Offset(300f, 50f)))
        assertEquals("touch: 2 fingers, MainActivity", told { finger.tapWithTwo(middle, middle + Offset(100f, 0f)) }.first())
        assertEquals("touch: taken over by the phone, on MainActivity", told { finger.down(middle); finger.cancel(middle) }.first())
        assertEquals("touch: tap on no button, MainActivity", told { finger.tap(Offset(400f, 4f)) }.first())
        val tab = screen.placeOf(R.string.nav_favorites)
        assertEquals("touch: long press on $favorites, MainActivity", told { finger.tap(tab, forMs = longPress) }.first())
    }

    @Test
    fun aDialogIsToldWithItsTextsAndItsButtons() {
        open(SettingsPage.Interface)
        val opened = told {
            screen.tap(R.string.settings_interface_transition_animation)
            screen.activity.window.callback.onWindowFocusChanged(false)
        }
        assertTrue("$opened", "MainActivity: something came over it" in opened)
        val dialog = opened.single { it.startsWith("dialog opened: ") }
        assertTrue(dialog, "settings_interface_transition_animation" in dialog)
        val left = tap(R.string.settings_interface_transition_fade)
        assertTrue("$left", left.any { it.startsWith("touch: tap on the ") && "settings_interface_transition_fade" in it && it.endsWith(", dialog") })
        assertTrue("$left", "dialog closed" in left)
        assertEquals(listOf("MainActivity: in front"), told { screen.activity.window.callback.onWindowFocusChanged(true) })
    }

    @Test
    fun thePhonesButtonsAreToldButNotTheKeyboard() {
        open()
        fun press(code: Int, repeat: Int = 0) = told {
            screen.activity.window.callback.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, repeat))
            screen.activity.window.callback.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        assertEquals(listOf("key: ${KeyEvent.keyCodeToString(KeyEvent.KEYCODE_VOLUME_DOWN)}, MainActivity"), press(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertEquals("held", emptyList<String>(), press(KeyEvent.KEYCODE_VOLUME_DOWN, repeat = 1))
        assertEquals(emptyList<String>(), press(KeyEvent.KEYCODE_A) + press(KeyEvent.KEYCODE_5) + press(KeyEvent.KEYCODE_ENTER))
    }

    @Test
    fun aMenuSaysWhatIsChosen() {
        auk.save("Alice Durand", "0612345678")
        open()
        screen.tap("Alice Durand")
        screen.waitUntil("her page") { screen.sees("06 12 34 56 78") }
        screen.hold("06 12 34 56 78")
        val chosen = tap(R.string.contact_copy_to_clipboard)
        assertTrue("$chosen", chosen.single().run { "contact_copy_to_clipboard" in this && endsWith(", menu") })
    }
}
