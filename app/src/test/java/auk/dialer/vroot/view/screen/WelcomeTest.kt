package auk.dialer.vroot.view.screen

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageInfo
import android.os.PowerManager
import android.provider.Settings
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.ESSENTIAL_PERMISSIONS
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.goOnInWelcome
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.openWelcome
import auk.dialer.vroot.testing.restInWelcome
import auk.dialer.vroot.testing.setDefaultDialer
import auk.dialer.vroot.testing.setUpFirstStart
import auk.dialer.vroot.testing.shadowApp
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

/** The pages of the first start. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class WelcomeTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private val pages = listOf(
        R.string.onboarding_welcome_title, R.string.onboarding_essentials_title, R.string.onboarding_colors_title, R.string.onboarding_navigation_title,
        R.string.onboarding_call_title, R.string.onboarding_contacts_title, R.string.onboarding_options_title, R.string.onboarding_ready_title
    )
    private val welcomed get() = prefs.getBoolean(PreferenceManager.KEY_ONBOARDING_SHOWN, false)

    @Before
    fun setUp() {
        auk.setUpFirstStart()
        prefs = auk.get()
    }

    @Test
    fun eachPageLeadsToTheNextAndBack() {
        screen.open()
        for (page in pages.dropLast(1)) {
            assertTrue("${app.getString(page)}: ${screen.texts()}", screen.sees(page) && screen.sees(R.string.onboarding_skip))
            screen.goOnInWelcome()
        }
        assertTrue(screen.sees(pages.last()))
        assertFalse(screen.sees(R.string.onboarding_skip) || screen.sees(R.string.onboarding_next))
        for (page in pages.dropLast(1).reversed()) {
            if (page == R.string.onboarding_options_title) screen.back() else screen.tap(R.string.action_back)
            screen.restInWelcome()
            assertTrue(app.getString(page), screen.sees(page))
        }
        assertFalse("nothing before the first", screen.sees(R.string.action_back))
        assertFalse(welcomed)
    }

    @Test
    fun turningThePhoneKeepsThePage() {
        screen.openWelcome(R.string.onboarding_navigation_title)
        screen.rebuild()
        assertTrue(screen.sees(R.string.onboarding_navigation_title))
        screen.back()
        assertTrue(screen.sees(R.string.onboarding_colors_title))
    }

    @Test
    fun itEndsOnTheAppAndNeverComesBack() {
        screen.openWelcome(R.string.onboarding_ready_title)
        screen.tap(R.string.onboarding_finish)
        assertTrue(welcomed)
        assertTrue(screen.isOn(R.string.nav_recents))
        screen.open()
        assertTrue(screen.isOn(R.string.nav_recents))
    }

    @Test
    fun itMayBeSkipped() {
        screen.openWelcome(R.string.onboarding_essentials_title)
        screen.tap(R.string.onboarding_skip)
        assertTrue(welcomed && screen.isOn(R.string.nav_recents))
    }

    @Test
    fun whatTheAppNeedsIsAskedForThenTicked() {
        setDefaultDialer(false)
        shadowOf(app.getSystemService(RoleManager::class.java)).addAvailableRole(RoleManager.ROLE_DIALER)
        shadowApp.denyPermissions(*ESSENTIAL_PERMISSIONS)
        screen.openWelcome(R.string.onboarding_essentials_title)
        fun ticks() = screen.texts().count { it == app.getString(R.string.onboarding_essentials_done) }
        assertEquals(0, ticks())
        screen.sent()
        screen.tap(R.string.onboarding_essentials_allow, 0)
        setDefaultDialer()
        screen.answer(screen.sent().single(), Activity.RESULT_OK)
        assertEquals(1, ticks())
        screen.tap(R.string.onboarding_essentials_allow, 0)
        assertEquals(ESSENTIAL_PERMISSIONS.toList(), shadowOf(screen.activity).lastRequestedPermission.requestedPermissions.toList())
        grant(*ESSENTIAL_PERMISSIONS)
        screen.answerPermissions(true)
        assertEquals(2, ticks())
        screen.sent()
        screen.tap(R.string.onboarding_essentials_allow, 0)
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, screen.sent().single().action)
        screen.leave()
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        screen.comeBack()
        assertEquals("read again on the way back", 3, ticks())
        assertFalse(screen.sees(R.string.onboarding_essentials_allow))
        screen.tap(R.string.onboarding_essentials_background)
        assertTrue("already done", screen.sent().isEmpty())
    }

    @Test
    fun whereThePhoneHasItsOwnBatteryPageTheStepsAreGivenFirst() {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = "com.oplus.battery" })
        screen.openWelcome(R.string.onboarding_essentials_title)
        screen.sent()
        screen.tap(R.string.onboarding_essentials_allow)
        assertTrue(screen.sees(R.string.background_activity_how_to))
        screen.tap(R.string.action_cancel)
        assertTrue(screen.sent().isEmpty() && !screen.sees(R.string.background_activity_how_to))
        screen.tap(R.string.onboarding_essentials_allow)
        screen.tap(R.string.contact_save_open_settings)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, screen.sent().single().action)
        assertFalse(screen.sees(R.string.background_activity_how_to))
    }

    @Test
    fun aColourIsTakenAtOnceAndTheWallpapersAtTheEnd() {
        screen.openWelcome(R.string.onboarding_colors_title)
        val names = app.resources.getStringArray(R.array.palette_color_names)
        screen.tap(names[3])
        assertEquals(LauncherIconManager.ICONS[3].color, prefs.getInt(KEY_CUSTOM_PRIMARY_COLOR, 0))
        assertTrue(screen.isOn(names[3]))
        assertFalse(screen.sees(R.string.onboarding_colors_wallpaper_later))
        screen.tap(R.string.settings_interface_material_you)
        assertTrue(prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, false))
        assertFalse(screen.isOn(names[3]))
        screen.scrollTo(R.string.onboarding_colors_wallpaper_later)
        screen.tap(R.string.settings_interface_vivid_colors)
        assertFalse(prefs.getBoolean(PreferenceManager.KEY_VIVID_COLORS, true))
        screen.tap(R.string.settings_interface_amoled)
        assertTrue(prefs.getBoolean(PreferenceManager.KEY_AMOLED_MODE, false))
        val shown = screen.activity
        screen.tap(R.string.onboarding_skip)
        assertTrue("built anew with them", shown.isDestroyed || shown.isChangingConfigurations)
    }

    @Test
    fun theNavigationIsChosen() {
        screen.openWelcome(R.string.onboarding_navigation_title)
        screen.tap(R.string.settings_interface_icon_only_bar)
        assertTrue(prefs.getBoolean(PreferenceManager.KEY_ICON_ONLY_NAV, false))
        screen.tap(R.string.settings_interface_side_menu)
        assertTrue(prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU, false))
        assertFalse(screen.sees(R.string.settings_interface_icon_only_bar))
        screen.tap(R.string.settings_interface_side_menu_swipe)
        assertTrue(prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU_SWIPE, false))
        screen.tap(R.string.onboarding_navigation_start_tab)
        screen.tap(R.string.nav_voicemail)
        assertEquals(PreferenceManager.TAB_VOICEMAIL, prefs.getInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, -1))
        while (!screen.sees(R.string.onboarding_ready_title)) screen.goOnInWelcome()
        assertTrue("told at the end", screen.sees(R.string.settings_interface_side_menu))
        screen.tap(R.string.onboarding_finish)
        assertTrue(screen.sees(R.string.content_desc_open_menu) && screen.sees(R.string.nav_voicemail))
    }

    @Test
    fun theWayToAnswerIsChosenAndToldAtTheEnd() {
        screen.openWelcome(R.string.onboarding_call_title)
        screen.tap(R.string.settings_call_incoming_ui)
        screen.tap(R.string.settings_call_incoming_ui_buttons)
        assertEquals(1, prefs.getInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, 0))
        screen.tap(R.string.settings_call_background_style)
        val shown = screen.placeOf(R.string.settings_call_background_style_animated)
        screen.slide(shown, shown.copy(x = shown.x - 500))
        screen.tap(R.string.settings_call_background_style_choose)
        assertEquals(PreferenceManager.CALL_BACKGROUND_WAVES, prefs.getInt(PreferenceManager.KEY_CALL_BACKGROUND_STYLE, -1))
        while (!screen.sees(R.string.onboarding_ready_title)) screen.goOnInWelcome()
        assertTrue("${screen.texts()}", screen.sees("${app.getString(R.string.settings_call_background_style_waves)} · ${app.getString(R.string.settings_call_incoming_ui_buttons)}"))
    }

    @Test
    fun recordingStaysOffWithoutShizuku() {
        screen.openWelcome(R.string.onboarding_options_title)
        screen.tap(R.string.settings_call_recording)
        assertTrue("${screen.texts()}", screen.sees(R.string.onboarding_options_recording_unavailable))
        assertFalse(prefs.getBoolean(PreferenceManager.KEY_CALL_RECORDING, false) || screen.isOn(R.string.settings_call_recording))
        screen.tap(R.string.settings_sound_dtmf_tone)
        screen.tap(R.string.settings_sound_dialpad_vibration)
        assertFalse(prefs.getBoolean(PreferenceManager.KEY_DTMF_TONE, true) || prefs.getBoolean(PreferenceManager.KEY_DIALPAD_VIBRATION, true))
    }

    @Test
    fun theProjectIsOneTapAway() {
        screen.open()
        screen.sent()
        screen.tap(screen.texts().single { it.endsWith(app.getString(R.string.onboarding_welcome_star)) })
        val link = screen.sent().single()
        assertEquals(Intent.ACTION_VIEW to "github.com", link.action to link.data!!.host)
    }
}
