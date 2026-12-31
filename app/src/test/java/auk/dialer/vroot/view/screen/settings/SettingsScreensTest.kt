package auk.dialer.vroot.view.screen.settings

import android.content.Context
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addSim
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.setUpPhone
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
import org.robolectric.annotation.Config

/** The settings as a whole: every page opens, every setting is found, every switch and choice changes its own setting alone. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class SettingsScreensTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager

    @Before
    fun setUp() {
        auk.setUpPhone()
        prefs = auk.get()
    }

    private fun string(id: Int) = app.getString(id)
    private fun stored(): Map<String, *> = app.createDeviceProtectedStorageContext().getSharedPreferences("auk_prefs", Context.MODE_PRIVATE).all.toMap()

    /** What [action] leaves changed in the settings. */
    private fun changedBy(action: () -> Unit): Map<String, Any?> {
        val before = stored()
        action()
        val after = stored()
        return (before.keys + after.keys).filter { before[it] != after[it] }.associateWith { after[it] }
    }

    @Test
    fun everyPageOpensAndBackLeavesIt() {
        screen.openSettings()
        for (page in SettingsPage.entries.filter { it.parent == SettingsPage.Main }) {
            screen.tap(page.title)
            assertFalse("${page.name} is not open", screen.sees(R.string.settings_screenshot_mode) || screen.sees(R.string.settings_interface_supporting))
            screen.back()
            screen.waitUntil("back from ${page.name}") { screen.sees(page.title) }
        }
    }

    @Test
    fun screensFollowOneAnotherWhateverTheAnimation() {
        for (style in 0..3) {
            prefs.setInt(PreferenceManager.KEY_TRANSITION_STYLE, style)
            screen.openSettings(SettingsPage.Interface)
            assertFalse("$style", screen.sees(R.string.settings_title))
            assertEquals("$style: fully there", emptyList<String>(), screen.faintTexts())
            screen.back()
            assertTrue("$style: ${screen.texts()}", screen.sees(R.string.settings_title) && !screen.sees(R.string.settings_interface_primary_color))
            assertEquals("$style: fully back", emptyList<String>(), screen.faintTexts())
            screen.back()
            assertTrue("$style", screen.isOn(R.string.nav_recents))
        }
    }

    @Test
    fun everySettingIsFoundByItsNameAndLeadsToItsPage() {
        setSubscriptions(subscription(1, 0, "Perso", 0xFF00FF00.toInt()), subscription(2, 1, "Travail", 0xFF0000FF.toInt()))
        addSim("1")
        addSim("2")
        screen.openSettings()
        val lost = SettingsIndex.filter { it.page != SettingsPage.Main && !it.isPage }.mapNotNull { entry ->
            screen.tap(R.string.settings_search_placeholder)
            screen.type(string(entry.title))
            screen.tap(string(entry.title), 1)
            val leadsThere = runCatching {
                screen.waitUntil("a page") { !screen.sees(R.string.search_results_header) }
                screen.scrollTo(entry.shownBy ?: entry.title)
            }.isSuccess
            while (!screen.sees(R.string.search_results_header)) screen.back()
            screen.back()
            string(entry.title).takeUnless { leadsThere }
        }
        assertEquals(emptyList<String>(), lost)
    }

    @Test
    fun aSettingFoundIsBroughtInSightAndLitForAMoment() {
        val last = R.string.settings_interface_merge_favorites
        screen.openSettings(SettingsPage.Interface)
        assertFalse("it is far down its page", screen.sees(last))
        screen.openSettings()
        screen.tap(R.string.settings_search_placeholder)
        screen.type(string(last))
        // What each frame shows down the left of the cards, beside their words.
        val shown = mutableListOf<IntArray>()
        screen.drawEachFrame { picture ->
            shown += IntArray(picture.height).also { picture.getPixels(it, 0, 1, (20 * app.resources.displayMetrics.density).toInt(), 0, 1, picture.height) }
        }
        screen.tap(string(last), 1)
        screen.settle(2)
        assertTrue("${screen.texts()}", screen.sees(last) && !screen.sees(R.string.search_results_header))
        val row = screen.placeOf(last).y.toInt()
        val rest = shown.last()
        val lighting = shown.takeLastWhile { it[row / 2] == rest[row / 2] }.map { it[row] }
        assertTrue("it alone changes, little by little: ${lighting.distinct().size}", lighting.distinct().size > 10)
        assertTrue("then it is as any other", lighting.takeLast(3).all { it == rest[row] })
    }

    @Test
    fun aSearchReadsEveryWordWithoutAccents() {
        screen.openSettings()
        screen.tap(R.string.settings_search_placeholder)
        screen.type("CAPTEUR proximite")
        assertTrue("${screen.texts()}", screen.sees(R.string.settings_call_proximity_sensor))
        screen.type("capteur zzz")
        assertFalse(screen.sees(R.string.settings_call_proximity_sensor))
        assertTrue(screen.sees(R.string.settings_search_no_results_hint))
    }

    // Switches

    private class Switch(val label: Int, val key: String, val on: Boolean)

    /** Each of [switches] changes its own setting alone, there and back, and is found as it was left. */
    private fun check(page: SettingsPage, vararg switches: Switch) {
        screen.openSettings(page)
        for (switch in switches) {
            val name = string(switch.label)
            assertEquals("$name at first", switch.on, screen.isOn(name))
            assertEquals(name, mapOf(switch.key to !switch.on), changedBy { screen.tap(name) })
            assertEquals("$name once touched", !switch.on, screen.isOn(name))
        }
        screen.openSettings(page)
        for (switch in switches) {
            val name = string(switch.label)
            assertEquals("$name found again", !switch.on, screen.isOn(name))
            assertEquals(name, mapOf(switch.key to switch.on), changedBy { screen.tap(name) })
        }
    }

    @Test
    fun theSwitchesOfTheMainPage() = check(
        SettingsPage.Main,
        Switch(R.string.settings_screenshot_mode, PreferenceManager.KEY_SCREENSHOT_MODE, false)
    )

    @Test
    fun theSwitchesOfTheInterface() = check(
        SettingsPage.Interface,
        Switch(R.string.settings_interface_vivid_colors, PreferenceManager.KEY_VIVID_COLORS, true),
        Switch(R.string.settings_interface_amoled, PreferenceManager.KEY_AMOLED_MODE, false),
        Switch(R.string.settings_interface_show_picture, PreferenceManager.KEY_SHOW_PICTURE, true),
        Switch(R.string.settings_interface_colorful_avatars, PreferenceManager.KEY_COLORFUL_AVATARS, true),
        Switch(R.string.settings_interface_gradient_avatars, PreferenceManager.KEY_GRADIENT_AVATARS, false),
        Switch(R.string.settings_interface_side_menu, PreferenceManager.KEY_SIDE_MENU, false),
        Switch(R.string.settings_interface_merge_favorites, PreferenceManager.KEY_MERGE_FAVORITES_RECENTS, true)
    )

    @Test
    fun theSwitchesOfTheBars() = check(
        SettingsPage.Bars,
        Switch(R.string.settings_interface_hide_header, PreferenceManager.KEY_HIDE_HEADER_ON_SCROLL, false),
        Switch(R.string.settings_interface_icon_only_bar, PreferenceManager.KEY_ICON_ONLY_NAV, false),
        Switch(R.string.settings_interface_edge_to_edge, PreferenceManager.KEY_EDGE_TO_EDGE, false)
    )

    @Test
    fun theSwitchesOfSoundsAndVibrations() = check(
        SettingsPage.Sound,
        Switch(R.string.settings_sound_dtmf_tone, PreferenceManager.KEY_DTMF_TONE, true),
        Switch(R.string.settings_sound_dialpad_vibration, PreferenceManager.KEY_DIALPAD_VIBRATION, true),
        Switch(R.string.settings_sound_vibrate_on_answer, PreferenceManager.KEY_VIBRATE_ON_ANSWER, true),
        Switch(R.string.settings_sound_vibrate_on_hangup, PreferenceManager.KEY_VIBRATE_ON_HANGUP, false),
        Switch(R.string.settings_sound_haptic_scroll, PreferenceManager.KEY_HAPTIC_LIST_SCROLL, false),
        Switch(R.string.settings_sound_missed_call_notifications, PreferenceManager.KEY_MISSED_CALL_NOTIFICATIONS, true),
        Switch(R.string.settings_sound_flip_to_silence, PreferenceManager.KEY_FLIP_TO_SILENCE, false)
    )

    @Test
    fun theSwitchesOfCalls() {
        setSubscriptions(subscription(1, 0, "Perso", 0xFF00FF00.toInt()), subscription(2, 1, "Travail", 0xFF0000FF.toInt()))
        check(
            SettingsPage.Calls,
            Switch(R.string.settings_sim_show_name, PreferenceManager.KEY_SIM_SHOW_NAME, false),
            Switch(R.string.settings_call_t9_dialing, PreferenceManager.KEY_T9_DIALING, true),
            Switch(R.string.settings_call_proximity_sensor, PreferenceManager.KEY_PROXIMITY_SENSOR, true),
            Switch(R.string.settings_call_auto_redial, PreferenceManager.KEY_AUTO_REDIAL_BUSY, false),
            Switch(R.string.settings_call_background_contact_photo, PreferenceManager.KEY_CALL_BACKGROUND_CONTACT_PHOTO, true)
        )
    }

    @Test
    fun theSwitchesOfTheOtherPages() {
        check(SettingsPage.CallButtons, Switch(R.string.settings_call_buttons_show_action, "call_buttons_show_action", false))
        check(SettingsPage.SpeedDial, Switch(R.string.settings_speed_dial_enable, PreferenceManager.KEY_SPEED_DIAL, true))
        check(SettingsPage.Voicemail, Switch(R.string.settings_voicemail_vibration, PreferenceManager.KEY_VOICEMAIL_VIBRATION, true))
        check(SettingsPage.Blocked, Switch(R.string.settings_blocked_notifications, PreferenceManager.KEY_BLOCK_NOTIFICATION, true))
    }

    // Choices

    /** Each answer to the setting [label] is kept as its value, and the one in use is ticked. */
    private fun choices(label: Int, key: String, vararg answers: Pair<Int, Int>) {
        // The answer in use first would change nothing: the others first, then it.
        for ((answer, value) in answers.drop(1) + answers.first()) {
            assertEquals(string(answer), mapOf(key to value), changedBy {
                screen.tap(label)
                screen.tap(answer)
            })
            screen.tap(label)
            assertTrue("${string(answer)} is ticked", screen.isOn(answer))
            screen.back()
        }
    }

    @Test
    fun theChoicesOfTheInterface() {
        screen.openSettings(SettingsPage.Interface)
        choices(
            R.string.settings_interface_settings_icon_colors, PreferenceManager.KEY_SETTINGS_ICON_COLORS,
            R.string.number_tag_color_default to PreferenceManager.SETTINGS_ICON_COLORS_THEME, R.string.settings_interface_settings_icon_colors_section to PreferenceManager.SETTINGS_ICON_COLORS_SECTION
        )
        choices(
            R.string.settings_interface_settings_icon_shape, PreferenceManager.KEY_SETTINGS_ICON_SHAPE,
            R.string.settings_interface_settings_icon_shape_rounded to PreferenceManager.SETTINGS_ICON_SHAPE_ROUNDED, R.string.settings_interface_avatar_shape_circle to 1, R.string.settings_interface_avatar_shape_cookie to 3
        )
        choices(
            R.string.settings_interface_transition_animation, PreferenceManager.KEY_TRANSITION_STYLE,
            R.string.option_standard to 0, R.string.settings_interface_transition_zoom to 1, R.string.settings_interface_transition_fade to 2, R.string.settings_interface_transition_none to 3
        )
        choices(
            R.string.settings_interface_sheet_position, PreferenceManager.KEY_SORT_SHEET_POSITION,
            R.string.settings_interface_sheet_top to PreferenceManager.SHEET_POSITION_TOP, R.string.settings_interface_sheet_bottom to PreferenceManager.SHEET_POSITION_BOTTOM
        )
        choices(
            R.string.settings_interface_default_bottom_bar, PreferenceManager.KEY_DEFAULT_BOTTOM_NAV,
            R.string.nav_recents to PreferenceManager.TAB_RECENTS, R.string.nav_favorites to PreferenceManager.TAB_FAVORITES, R.string.nav_contacts to PreferenceManager.TAB_CONTACTS,
            R.string.nav_voicemail to PreferenceManager.TAB_VOICEMAIL, R.string.nav_recordings to PreferenceManager.TAB_RECORDINGS
        )
        choices(
            R.string.settings_interface_avatar_shape, PreferenceManager.KEY_AVATAR_SHAPE,
            R.string.settings_interface_avatar_shape_squircle to 0, R.string.settings_interface_avatar_shape_circle to 1, R.string.settings_interface_avatar_shape_square to 2,
            R.string.settings_interface_avatar_shape_cookie to 3, R.string.settings_interface_avatar_shape_clover to 4, R.string.settings_interface_avatar_shape_arch to 5,
            R.string.settings_interface_avatar_shape_pill to 6, R.string.settings_interface_avatar_shape_gem to 7, R.string.settings_interface_avatar_shape_sunny to 8,
            R.string.settings_interface_avatar_shape_heart to 9, R.string.settings_interface_avatar_shape_burst to 10
        )
    }

    @Test
    fun theChoicesOfTheBars() {
        screen.openSettings(SettingsPage.Bars)
        choices(
            R.string.settings_top_bar_style, PreferenceManager.KEY_TOP_BAR_STYLE,
            R.string.settings_bar_style_attached to PreferenceManager.TOP_BAR_ATTACHED, R.string.settings_top_bar_style_floating to PreferenceManager.TOP_BAR_FLOATING, R.string.settings_top_bar_style_minimal to PreferenceManager.TOP_BAR_MINIMAL
        )
        screen.tap(R.string.settings_bottom_nav_style)
        screen.tap(R.string.settings_bottom_nav_style_floating)
        assertTrue(prefs.floatingBottomNav())
        prefs.setBoolean(PreferenceManager.KEY_SIDE_MENU, true)
        screen.settle()
        assertTrue("${screen.texts()}", screen.sees(R.string.settings_bottom_nav_style_side_menu))
        assertFalse("there is no bottom bar", screen.isEnabled(string(R.string.settings_interface_icon_only_bar)))
    }

    @Test
    fun theChoicesOfCalls() {
        prefs.setBoolean(PreferenceManager.KEY_AUTO_REDIAL_BUSY, true)
        screen.openSettings(SettingsPage.Calls)
        choices(
            R.string.settings_call_incoming_ui, PreferenceManager.KEY_INCOMING_CALL_UI_MODE,
            R.string.settings_call_incoming_ui_horizontal_swipe to 0, R.string.settings_call_incoming_ui_buttons to 1, R.string.settings_call_incoming_ui_slide_ios to 2, R.string.settings_call_incoming_ui_vertical_swipe to 3
        )
        choices(
            R.string.settings_call_redial_attempts, PreferenceManager.KEY_REDIAL_ATTEMPTS,
            R.string.settings_call_redial_attempts_3 to 3, R.string.settings_call_redial_attempts_1 to 1, R.string.settings_call_redial_attempts_2 to 2, R.string.settings_call_redial_attempts_5 to 5, R.string.settings_call_redial_attempts_10 to 10
        )
        choices(
            R.string.settings_call_redial_delay, PreferenceManager.KEY_REDIAL_DELAY,
            R.string.settings_call_redial_delay_3s to 3000, R.string.settings_call_redial_delay_1s to 1000, R.string.settings_call_redial_delay_2s to 2000, R.string.settings_call_redial_delay_5s to 5000, R.string.settings_call_redial_delay_10s to 10000
        )
        for ((answer, value) in listOf(R.string.settings_call_auto_speaker_once_on to PreferenceManager.AUTO_SPEAKER_ONCE_ON, R.string.settings_call_auto_speaker_from_start to PreferenceManager.AUTO_SPEAKER_FROM_START, R.string.settings_call_auto_speaker_at_start_only to PreferenceManager.AUTO_SPEAKER_AT_START_ONLY)) {
            screen.tap(R.string.settings_call_auto_speaker)
            screen.tap(answer)
            assertEquals(value, prefs.autoSpeaker)
        }
    }

    @Test
    fun theChoiceOfBlockedCalls() {
        screen.openSettings(SettingsPage.Blocked)
        choices(R.string.settings_blocked_log_visibility, PreferenceManager.KEY_BLOCK_LOG_VISIBILITY, R.string.settings_blocked_log_hide to 0, R.string.settings_blocked_log_show to 1)
    }
}
