package auk.dialer.vroot.view.screen.settings

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.Uri
import android.provider.Settings
import android.telecom.TelecomManager
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.CallBackgroundStore
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addSim
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.picture
import auk.dialer.vroot.testing.placedCalls
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
import auk.dialer.vroot.testing.subscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

/** The settings of calls that are more than a switch. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class CallSettingsTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager

    @Before
    fun setUp() {
        auk.setUpPhone()
        prefs = auk.get()
    }

    // The SIM cards

    @Test
    fun theDefaultSimIsChosenAmongThoseInThePhone() {
        addSim("1", "Orange")
        addSim("2", "Free")
        screen.openSettings(SettingsPage.Calls)
        assertTrue("asked at first", screen.sees(R.string.sim_ask_every_time))
        for ((label, value) in listOf("Free" to 2, "Orange" to 1, app.getString(R.string.sim_ask_every_time) to 0)) {
            screen.tap(R.string.settings_call_default_sim)
            screen.tap(label)
            assertEquals(label, value, prefs.getInt("default_sim", 0))
            assertTrue("the page says so", screen.sees(label))
        }
    }

    @Test
    fun twoSimsOfOneCarrierAreToldApart() {
        addSim("1", "Orange")
        addSim("2", "Orange")
        screen.openSettings(SettingsPage.Calls)
        for (sim in listOf(2, 1)) {
            screen.tap(R.string.settings_call_default_sim)
            screen.tap(app.getString(R.string.sim_slot_supporting, sim))
            assertEquals(sim, prefs.getInt("default_sim", 0))
        }
    }

    @Test
    fun withASingleSimThereIsNothingToChoose() {
        addSim("1", "Orange")
        screen.openSettings(SettingsPage.Calls)
        assertFalse(screen.sees(R.string.settings_call_default_sim))
    }

    @Test
    fun aSimGoesByTheNameGivenUntilItIsTakenBack() {
        setSubscriptions(subscription(1, 0, "Orange", Color.GREEN), subscription(2, 1, null, Color.BLUE))
        val key = PreferenceManager.simNameKey("1")
        screen.openSettings(SettingsPage.Calls)
        screen.tap("Orange")
        assertTrue(screen.sees(app.getString(R.string.settings_sim_rename_hint_android, "Orange")))
        screen.type(R.string.settings_sim_rename_label, " Boulot ")
        screen.tap(R.string.action_cancel)
        assertNull("given up", prefs.getString(key, null))
        screen.tap("Orange")
        screen.type(R.string.settings_sim_rename_label, " Boulot ")
        screen.tap(R.string.action_save)
        assertEquals("Boulot", prefs.getString(key, null))
        assertFalse(screen.sees("Orange"))
        screen.tap("Boulot")
        screen.type(R.string.settings_sim_rename_label, "Orange")
        screen.tap(R.string.action_save)
        assertNull("the name Android gives it is none of the app's own", prefs.getString(key, null))
        screen.tap("Orange")
        screen.type(R.string.settings_sim_rename_label, "  ")
        screen.tap(R.string.action_save)
        assertNull(prefs.getString(key, null))
        assertTrue(screen.sees("Orange"))
        assertTrue("without a name of its own it goes by its place", screen.sees(app.getString(R.string.call_screen_sim_label, "2")))
    }

    // Speed dial

    @Test
    fun aKeyIsGivenAContactThenAnotherThenNone() {
        auk.save("Alice Durand", "0612345678")
        auk.save("Bob Martin", "0476000001")
        screen.openSettings(SettingsPage.SpeedDial)
        assertEquals("keys 2 to 9", (2..9).map(Int::toString), (0..9).map(Int::toString).filter(screen::holds))
        screen.scrollTo("2")
        screen.tap(R.string.content_desc_assign)
        screen.type(R.string.search_contacts_placeholder, "zzz")
        assertTrue(screen.sees(R.string.search_no_results_title))
        screen.type("durand")
        assertFalse(screen.sees("Bob Martin"))
        screen.tap("Alice Durand")
        assertEquals("Alice Durand|0612345678", prefs.getString("speed_dial_2", null))
        assertTrue(screen.sees("06 12 34 56 78"))
        screen.tap(R.string.content_desc_assign, 1)
        screen.tap("Bob Martin")
        assertEquals("Bob Martin|0476000001", prefs.getString("speed_dial_3", null))
        screen.tap(R.string.action_clear)
        assertNull(prefs.getString("speed_dial_2", null))
        assertFalse(screen.sees("Alice Durand"))
        assertNotNull(prefs.getString("speed_dial_3", null))
    }

    // Call waiting

    @Test
    fun callWaitingIsAskedOfTheCarrierByItsCodes() {
        screen.openSettings(SettingsPage.Calls)
        for ((choice, code) in listOf(
            R.string.settings_call_waiting_enable to "*43#", R.string.settings_call_waiting_disable to "#43#", R.string.settings_call_waiting_check to "*#43#"
        )) {
            screen.tap(R.string.settings_call_waiting)
            screen.tap(choice)
            assertEquals("tel:$code", Uri.decode(placedCalls.last().first))
            assertFalse("the window is closed", screen.sees(R.string.settings_call_waiting_check))
        }
        assertEquals(3, placedCalls.size)
    }

    // The bubble

    @Test
    fun theBubbleIsOnOnceAndroidAllowsIt() {
        screen.openSettings(SettingsPage.Calls)
        val label = app.getString(R.string.call_bubble_title)
        assertFalse(screen.isOn(label))
        screen.tap(label)
        assertTrue(screen.sees(R.string.contact_save_open_settings))
        screen.tap(R.string.action_cancel)
        assertFalse(screen.isOn(label))
        screen.tap(label)
        screen.sent()
        screen.tap(R.string.contact_save_open_settings)
        val request = screen.sent().single()
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION to "package:${app.packageName}", request.action to request.dataString)
        screen.leave()
        screen.comeBack()
        assertFalse("not allowed", screen.isOn(label))
        screen.tap(label)
        screen.tap(R.string.contact_save_open_settings)
        screen.leave()
        ShadowSettings.setCanDrawOverlays(true)
        screen.comeBack()
        assertTrue(screen.isOn(label))
        assertTrue(prefs.getBoolean(PreferenceManager.KEY_CALL_BUBBLE, false))
        screen.tap(label)
        assertFalse(screen.isOn(label))
        screen.tap(label)
        assertTrue("allowed already, nothing is asked", screen.isOn(label))
    }

    // What is behind a call

    @Test
    fun aPictureCanBePutBehindEveryCallAndTakenOff() {
        screen.openSettings(SettingsPage.Calls)
        screen.tap(R.string.settings_call_default_background_choose)
        screen.answer(screen.sent().last(), Activity.RESULT_OK, Intent().setData(picture(Color.RED)))
        screen.waitUntil("it is kept") { CallBackgroundStore.defaultModel(app) != null }
        screen.waitUntil("the page says so") { screen.sees(R.string.settings_call_default_background_set) }
        assertTrue(screen.sees(R.string.settings_call_default_background_change))
        screen.tap(R.string.action_remove)
        assertNull(CallBackgroundStore.defaultModel(app))
        assertTrue(screen.sees(R.string.settings_call_default_background_none))
        assertFalse(screen.sees(R.string.action_remove))
    }

    @Test
    fun theStyleShownIsTheOneChosen() {
        screen.openSettings(SettingsPage.Calls)
        screen.tap(R.string.settings_call_background_style)
        val shown = screen.placeOf(R.string.settings_call_background_style_animated)
        screen.slide(shown, shown.copy(x = shown.x - 500))
        screen.tap(R.string.action_cancel)
        assertEquals(PreferenceManager.CALL_BACKGROUND_ANIMATED, prefs.getInt(PreferenceManager.KEY_CALL_BACKGROUND_STYLE, PreferenceManager.CALL_BACKGROUND_ANIMATED))
        screen.tap(R.string.settings_call_background_style)
        screen.slide(shown, shown.copy(x = shown.x - 500))
        screen.tap(R.string.settings_call_background_style_choose)
        assertEquals(PreferenceManager.CALL_BACKGROUND_WAVES, prefs.getInt(PreferenceManager.KEY_CALL_BACKGROUND_STYLE, -1))
        assertTrue(screen.sees(R.string.settings_call_background_style_waves))
        assertFalse("waves show no photo", screen.sees(R.string.settings_call_background_contact_photo))
    }

    @Test
    fun eachStyleGoesByItsOwnName() {
        screen.openSettings(SettingsPage.Calls)
        val named = listOf(
            PreferenceManager.CALL_BACKGROUND_WAVES to R.string.settings_call_background_style_waves,
            PreferenceManager.CALL_BACKGROUND_RINGS to R.string.settings_call_background_style_rings,
            PreferenceManager.CALL_BACKGROUND_BUBBLES to R.string.settings_call_background_style_bubbles,
            PreferenceManager.CALL_BACKGROUND_AURORA to R.string.settings_call_background_style_aurora,
            PreferenceManager.CALL_BACKGROUND_PLAIN to R.string.settings_call_background_style_plain,
            PreferenceManager.CALL_BACKGROUND_GRADIENT to R.string.settings_call_background_style_gradient,
            PreferenceManager.CALL_BACKGROUND_PHOTO to R.string.settings_call_background_style_photo
        )
        var before = R.string.settings_call_background_style_animated
        for ((style, name) in named) {
            screen.tap(R.string.settings_call_background_style)
            val shown = screen.placeOf(before)
            screen.slide(shown, shown.copy(x = shown.x - 500))
            assertTrue(app.getString(name), screen.sees(name))
            screen.tap(R.string.settings_call_background_style_choose)
            assertEquals(style, prefs.getInt(PreferenceManager.KEY_CALL_BACKGROUND_STYLE, -1))
            assertTrue(screen.sees(name) && !screen.sees(before))
            before = name
        }
    }

    @Test
    fun theSettingsOfAutomaticRedialComeWithIt() {
        screen.openSettings(SettingsPage.Calls)
        screen.scrollTo(R.string.settings_call_auto_redial)
        assertFalse(screen.sees(R.string.settings_call_redial_attempts))
        screen.tap(R.string.settings_call_auto_redial)
        assertTrue(screen.sees(R.string.settings_call_redial_attempts))
        assertTrue(screen.sees(R.string.settings_call_redial_delay))
    }

    @Test
    fun androidsOwnCallSettingsCanBeOpened() {
        screen.openSettings(SettingsPage.Calls)
        screen.sent()
        screen.tap(R.string.settings_call_calling_accounts)
        assertEquals(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS, screen.sent().single().action)
    }

    /** A phone where only [action], among what the app may ask for, has a page. */
    private fun onlyHas(action: String) {
        val page = ComponentName("com.android.settings", "Page")
        shadowOf(app.packageManager).run {
            addActivityIfNotPresent(page)
            addIntentFilterForActivity(page, IntentFilter(action).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        }
        shadowApp.checkActivities(true)
    }

    @Test
    fun aPhoneWithoutAPageOfItsOwnForCallsOpensItsSettings() {
        for (action in listOf("android.telecom.action.SHOW_CALL_SETTINGS", Settings.ACTION_SETTINGS)) {
            screen.openSettings(SettingsPage.Calls)
            onlyHas(action)
            screen.sent()
            screen.tap(R.string.settings_call_calling_accounts)
            assertEquals(action, screen.sent().last().action)
            shadowApp.checkActivities(false)
            shadowOf(app.packageManager).removeActivity(ComponentName("com.android.settings", "Page"))
        }
    }

    @Test
    fun aSimTakesAnotherColourUntilAndroidsIsPickedAgain() {
        setSubscriptions(subscription(1, 0, "Orange", Color.GREEN), subscription(2, 1, "Free", Color.BLUE))
        fun color() = SimBadges.all(app, prefs).first().color
        val amber = 0xFFFFC107.toInt()
        val amberName = app.resources.getStringArray(R.array.palette_color_names)[LauncherIconManager.ICONS.indexOfFirst { it.color == amber }]
        screen.openSettings(SettingsPage.Calls)
        screen.tap("Orange")
        screen.tap(amberName)
        screen.tap(R.string.action_cancel)
        assertEquals("given up", Color.GREEN, color())
        screen.tap("Orange")
        screen.tap(amberName)
        screen.tap(R.string.action_save)
        assertEquals(amber, color())
        assertNull("its name is left alone", prefs.getString(PreferenceManager.simNameKey("1"), null))
        screen.tap("Orange")
        screen.tap(R.string.settings_sim_color_android)
        screen.tap(R.string.action_save)
        assertEquals(Color.GREEN, color())
    }

    @Test
    fun aSimRenamedGoesByItsNewNameEverywhere() {
        setSubscriptions(subscription(1, 0, "Orange", Color.GREEN), subscription(2, 1, "Free", Color.BLUE))
        addSim("1", "Orange")
        addSim("2", "Free")
        prefs.setString(PreferenceManager.simNameKey("1"), "Boulot")
        prefs.setInt("default_sim", 1)
        screen.openSettings(SettingsPage.Calls)
        assertFalse("${screen.texts()}", screen.sees("Orange"))
        screen.tap(R.string.settings_call_default_sim)
        assertFalse("${screen.texts()}", screen.sees("Orange"))
        assertTrue("${screen.texts()}", screen.sees("Boulot"))
    }
}
