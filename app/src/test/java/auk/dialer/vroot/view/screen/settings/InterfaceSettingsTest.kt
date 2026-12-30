package auk.dialer.vroot.view.screen.settings

import android.provider.Settings
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.AukHaptics
import auk.dialer.vroot.controller.util.DialpadTones
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.vibrator
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.view.theme.KEY_CUSTOM_PRIMARY_COLOR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The settings of the looks and the sounds that are more than a switch. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class InterfaceSettingsTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private lateinit var icons: LauncherIconManager
    private val names = app.resources.getStringArray(R.array.palette_color_names)
    private val colors = LauncherIconManager.ICONS.map { it.color }

    @Before
    fun setUp() {
        auk.setUpPhone()
        prefs = auk.get()
        icons = auk.get()
    }

    // Colours

    @Test
    fun theMainColourIsPickedAndTheIconLeftAlone() {
        screen.openSettings(SettingsPage.Interface)
        screen.tap(R.string.settings_interface_primary_color)
        screen.tap(names[1])
        assertEquals(colors[1], prefs.getInt(KEY_CUSTOM_PRIMARY_COLOR, 0))
        assertFalse(prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, true))
        assertEquals("the icon", colors[0], icons.currentColor())
        assertFalse(screen.sees(R.string.app_icon_change_title))
    }

    @Test
    fun theIconFollowsTheMainColourWhenAskedAndTheAppCloses() {
        prefs.setInt(KEY_CUSTOM_PRIMARY_COLOR, colors[2])
        screen.openSettings(SettingsPage.Interface)
        screen.tap(R.string.settings_interface_primary_color)
        screen.tap(R.string.settings_interface_apply_color_to_icon)
        assertTrue(prefs.getBoolean(PreferenceManager.KEY_APPLY_COLOR_TO_ICON, false))
        assertTrue("asked first", screen.sees(R.string.app_icon_change_title))
        screen.tap(R.string.action_cancel)
        assertEquals(colors[0], icons.currentColor())
        screen.tap(names[1])
        val shown = screen.activity
        screen.tap(R.string.app_icon_change_confirm)
        screen.waitUntil("the icon is changed") { icons.currentColor() == colors[1] }
        screen.waitUntil("the app closes") { shown.isFinishing }
    }

    @Test
    fun theSystemsColoursNeedTheAppClosed() {
        screen.openSettings(SettingsPage.Interface)
        screen.tap(R.string.settings_interface_primary_color)
        screen.tap(names[1])
        screen.tap(R.string.settings_interface_primary_color)
        screen.tap(R.string.settings_interface_material_you)
        assertTrue(screen.sees(R.string.theme_color_change_title))
        screen.tap(R.string.action_cancel)
        assertFalse(prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, true))
        assertFalse(screen.activity.isFinishing)
        screen.tap(R.string.settings_interface_primary_color)
        screen.tap(R.string.settings_interface_material_you)
        val shown = screen.activity
        screen.tap(R.string.app_icon_change_confirm)
        assertTrue(prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, false))
        assertTrue(shown.isFinishing)
        assertEquals("the icon was not asked for", colors[0], icons.currentColor())
    }

    @Test
    fun theIconHasColoursOfItsOwn() {
        screen.openSettings(SettingsPage.Interface)
        screen.tap(R.string.settings_interface_app_icon_color)
        screen.tap(names[0])
        screen.tap(R.string.action_confirm)
        assertFalse("already that one, the app is not closed for nothing", screen.sees(R.string.app_icon_change_title))
        screen.tap(R.string.settings_interface_app_icon_color)
        screen.tap(R.string.app_icon_black)
        screen.tap(R.string.action_confirm)
        screen.tap(R.string.app_icon_change_confirm)
        screen.waitUntil("the icon is changed") { icons.currentColor() != colors[0] }
        assertFalse("one of its own", icons.currentColor() in colors)
    }

    @Test
    fun theCallButtonHasItsColourOrThatOfTheTheme() {
        screen.openSettings(SettingsPage.Interface)
        screen.tap(R.string.settings_interface_call_button_color)
        screen.tap(names[3])
        val picked = prefs.getInt(PreferenceManager.KEY_CALL_BUTTON_COLOR, 0)
        assertTrue(picked != 0)
        screen.tap(R.string.settings_interface_call_button_color)
        screen.tap(names[4])
        assertFalse(prefs.getInt(PreferenceManager.KEY_CALL_BUTTON_COLOR, 0) in listOf(0, picked))
        screen.tap(R.string.settings_interface_call_button_color)
        screen.tap(R.string.number_tag_color_default)
        assertEquals(0, prefs.getInt(PreferenceManager.KEY_CALL_BUTTON_COLOR, -1))
    }

    @Test
    fun theIconTakesTheSystemsColourWithTheApp() {
        prefs.setBoolean(PreferenceManager.KEY_APPLY_COLOR_TO_ICON, true)
        prefs.setBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, false)
        prefs.setInt(KEY_CUSTOM_PRIMARY_COLOR, colors[0])
        screen.openSettings(SettingsPage.Interface)
        screen.tap(R.string.settings_interface_primary_color)
        screen.tap(R.string.settings_interface_material_you)
        val shown = screen.activity
        screen.tap(R.string.app_icon_change_confirm)
        assertTrue(prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, false))
        screen.waitUntil("the app closes") { shown.isFinishing }
    }

    @Test
    fun glassTakesTheColourOffTheBarsAndGivesItBack() {
        prefs.setBoolean(PreferenceManager.KEY_EDGE_TO_EDGE, true)
        screen.openSettings(SettingsPage.Bars)
        val none = R.string.settings_interface_bar_accent_none
        screen.scrollTo(R.string.settings_interface_bar_accent)
        screen.slideTo(6f)
        assertEquals(6, prefs.barAccent())
        screen.tap(R.string.settings_interface_glass_effect)
        assertTrue(prefs.hasGlassEffect() && prefs.barAccent() == 0)
        assertTrue("the page stays where it was: ${screen.texts()}", screen.sees(R.string.settings_interface_glass_effect))
        screen.scrollTo(R.string.settings_interface_bar_accent)
        assertTrue(screen.sees(none))
        screen.tap(R.string.settings_interface_glass_effect)
        assertFalse(prefs.hasGlassEffect())
        assertEquals(6, prefs.barAccent())
        screen.scrollTo(R.string.settings_interface_bar_accent)
        assertFalse(screen.sees(none))
    }

    @Test
    fun aNewAnimationOffersToStartAgain() {
        screen.openSettings(SettingsPage.Interface)
        screen.tap(R.string.settings_interface_transition_animation)
        screen.tap(R.string.settings_interface_transition_fade)
        val shown = screen.activity
        screen.tap(R.string.settings_interface_restart_action)
        assertTrue(shown.isChangingConfigurations || shown.isDestroyed)
    }

    @Test
    fun thePhonesSoundsAreASettingAway() {
        screen.openSettings(SettingsPage.Sound)
        screen.sent()
        screen.tap(R.string.settings_sound_ringtone_settings)
        assertEquals(Settings.ACTION_SOUND_SETTINGS, screen.sent().single().action)
    }

    // Sliders

    @Test
    fun cardsAreAsRoundAsTheSliderSays() {
        screen.openSettings(SettingsPage.Interface)
        screen.tap(R.string.settings_interface_card_roundness)
        assertTrue(screen.sees(app.getString(R.string.settings_interface_card_roundness_value, 28)))
        screen.slideTo(12.6f)
        assertTrue("${screen.texts()}", screen.sees(app.getString(R.string.settings_interface_card_roundness_value, 13)))
        screen.tap(R.string.action_done)
        assertEquals(13, prefs.getInt(PreferenceManager.KEY_CARD_ROUNDNESS, 28))
    }

    @Test
    fun theKeyTonesHaveTheirVolume() {
        screen.openSettings(SettingsPage.Sound)
        screen.tap(R.string.settings_sound_dtmf_volume)
        assertTrue(screen.sees(app.getString(R.string.settings_sound_vibration_intensity_value, 80)))
        screen.slideTo(30f)
        assertTrue(screen.sees(app.getString(R.string.settings_sound_vibration_intensity_value, 30)))
        screen.tap(R.string.action_done)
        assertEquals(30, DialpadTones.volume(prefs))
        screen.tap(R.string.settings_sound_dtmf_tone)
        screen.tap(R.string.settings_sound_dtmf_volume)
        assertFalse("without tones there is no volume to set", screen.sees(R.string.action_done))
    }

    @Test
    fun aPhoneThatVibratesAtOneStrengthSaysSo() {
        shadowOf(app.vibrator).setHasAmplitudeControl(false)
        screen.openSettings(SettingsPage.Sound)
        screen.scrollTo(R.string.settings_sound_vibration_intensity_unsupported)
        screen.tap(R.string.settings_sound_vibration_intensity)
        assertFalse(screen.sees(R.string.action_done))
    }

    @Test
    fun eachVibrationHasItsStrengthOrAllTheSame() {
        shadowOf(app.vibrator).setHasAmplitudeControl(true)
        screen.openSettings(SettingsPage.Sound)
        screen.tap(R.string.settings_sound_vibration_intensity)
        val kinds = AukHaptics.Vibration.entries
        fun strengths() = kinds.map { AukHaptics.intensityOf(prefs, it) }
        val before = strengths()
        kinds.indices.forEach { screen.slideTo(20f + it * 10, nth = it + 1) }
        assertTrue(before != strengths())
        assertEquals(kinds.indices.map { 20 + it * 10 }, strengths())
        screen.slideTo(60f)
        assertEquals(kinds.map { 60 }, strengths())
        assertEquals(kinds.size + 1, screen.texts().count { it == app.getString(R.string.settings_sound_vibration_intensity_value, 60) })
    }

    // The side menu

    @Test
    fun slidingTheMenuOpenGoesWithTheMenu() {
        screen.openSettings(SettingsPage.Interface)
        screen.scrollTo(R.string.settings_interface_side_menu_swipe)
        val swipe = app.getString(R.string.settings_interface_side_menu_swipe)
        assertFalse(screen.isEnabled(swipe))
        screen.tap(R.string.settings_interface_side_menu)
        assertTrue(screen.isEnabled(swipe))
        val before = screen.isOn(swipe)
        screen.tap(swipe)
        assertEquals(!before, prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU_SWIPE, before))
    }

    // The tabs

    private val tabs = listOf(R.string.nav_recents, R.string.nav_contacts, R.string.nav_favorites, R.string.nav_voicemail, R.string.nav_recordings)
    private val ids = listOf(
        PreferenceManager.TAB_RECENTS, PreferenceManager.TAB_CONTACTS, PreferenceManager.TAB_FAVORITES, PreferenceManager.TAB_VOICEMAIL, PreferenceManager.TAB_RECORDINGS
    )

    @Test
    fun theTabsAreHiddenButTheLast() {
        screen.openSettings(SettingsPage.Bars)
        screen.scrollTo(R.string.settings_bottom_nav_reset)
        assertEquals(ids, prefs.getBottomNavOrder())
        for (tab in tabs) screen.tap(app.getString(tab), nth = screen.placesOf(app.getString(tab)).size - 1)
        assertEquals("one always shows", 1, prefs.getVisibleBottomNavTabs().size)
        screen.tap(R.string.settings_bottom_nav_reset)
        assertEquals(ids, prefs.getVisibleBottomNavTabs())
    }

    @Test
    fun theTabsAreMovedByTheirHandleOrByAScreenReader() {
        screen.openSettings(SettingsPage.Bars)
        screen.scrollTo(R.string.settings_bottom_nav_reset)
        // The last one is the line that says how.
        fun handles() = screen.placesOf(app.getString(R.string.settings_bottom_nav_drag)).dropLast(1)
        assertEquals(tabs.size, handles().size)
        screen.slide(handles()[4], handles()[0])
        screen.slide(handles()[0], handles()[4])
        assertEquals("a finger that only scrolls moves none", ids, prefs.getBottomNavOrder())
        screen.scrollTo(R.string.settings_bottom_nav_reset)
        val handles = handles()
        screen.carry(handles[0], handles[2].copy(y = handles[2].y + 40))
        assertEquals(listOf(ids[1], ids[2], ids[0], ids[3], ids[4]), prefs.getBottomNavOrder())
        screen.carry(handles[4], handles[3].copy(y = handles[3].y - 40))
        assertEquals(listOf(ids[1], ids[2], ids[0], ids[4], ids[3]), prefs.getBottomNavOrder())
        screen.perform(app.getString(R.string.settings_bottom_nav_move_down))
        assertEquals(listOf(ids[2], ids[1], ids[0], ids[4], ids[3]), prefs.getBottomNavOrder())
        screen.perform(app.getString(R.string.settings_bottom_nav_move_up), 3)
        assertEquals(listOf(ids[2], ids[1], ids[0], ids[3], ids[4]), prefs.getBottomNavOrder())
        screen.open()
        val bar = tabs.map { screen.placesOf(app.getString(it)).last().x }
        assertEquals("the bar follows", listOf(2, 1, 0, 3, 4), bar.indices.sortedBy { bar[it] })
    }
}
