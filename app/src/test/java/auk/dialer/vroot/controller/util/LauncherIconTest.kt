package auk.dialer.vroot.controller.util

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Looper
import auk.dialer.vroot.controller.fakecall.FakeCallLauncherShortcut
import auk.dialer.vroot.controller.util.LauncherIconManager.Companion.ICONS
import auk.dialer.vroot.controller.util.LauncherIconManager.Companion.SELECTABLE_ICONS
import auk.dialer.vroot.testing.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class LauncherIconTest {
    private val prefs = PreferenceManager(app)
    private val icons = LauncherIconManager(app, prefs)
    private val packages = app.packageManager
    private val red = SELECTABLE_ICONS.first { it.suffix == "Red" }
    private val black = SELECTABLE_ICONS.first { it.suffix == "Black" }

    /** The app's entries in the launcher, as the phone shows them. */
    private val shown: List<String>
        get() = packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(app.packageName), 0)
            .map { it.activityInfo.name.substringAfterLast("LauncherAlias_") }

    private fun apply(color: Int): Boolean {
        var applied: Boolean? = null
        icons.apply(color) { applied = it }
        val deadline = System.currentTimeMillis() + 5000
        while (applied == null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            Thread.sleep(5)
        }
        return applied!!
    }

    @Test
    fun aNewInstallShowsTheVioletIcon() {
        assertEquals(listOf("Violet"), shown)
        assertEquals(LauncherIconManager.DEFAULT_COLOR, icons.currentColor())
        assertFalse(icons.isChangeNeeded(LauncherIconManager.DEFAULT_COLOR))
        assertTrue(icons.isChangeNeeded(red.color))
    }

    @Test
    fun everyColourOfferedHasItsIconAndItsCallScreen() {
        for (icon in SELECTABLE_ICONS) {
            assertTrue(icon.suffix, apply(icon.color))
            assertEquals("one icon at a time", listOf(icon.suffix), shown)
            assertEquals(icon.color, icons.currentColor())
            assertEquals(icon.color, prefs.getInt(PreferenceManager.KEY_APP_ICON_COLOR, 0))
            val callScreen = icons.callScreenComponent()
            assertEquals("auk.dialer.vroot.controller.CallAlias_${icon.suffix}", callScreen.className)
            packages.getActivityInfo(callScreen, 0)
        }
        assertEquals(SELECTABLE_ICONS.size, SELECTABLE_ICONS.map { it.preview }.distinct().size)
    }

    @Test
    @Config(sdk = [31])
    fun beforeAndroid13TheIconChangesToo() {
        assertTrue(apply(red.color))
        assertEquals(listOf("Red"), shown)
        assertTrue(apply(black.color))
        assertEquals(listOf("Black"), shown)
    }

    @Test
    fun aRestoredSettingDoesNotPassForTheIconShown() {
        prefs.setInt(PreferenceManager.KEY_APP_ICON_COLOR, red.color)
        assertEquals(LauncherIconManager.DEFAULT_COLOR, icons.currentColor())
        assertTrue(icons.isChangeNeeded(red.color))
    }

    @Test
    fun aColourWithoutAnIconTakesTheNearest() {
        assertEquals("Red", ICONS.first { it.color == LauncherIconManager.nearestColor(0xFFD03030.toInt()) }.suffix)
        assertEquals("the reds are on both ends of the wheel", "Red", ICONS.first { it.color == LauncherIconManager.nearestColor(Color.rgb(211, 40, 50)) }.suffix)
        assertEquals("Green", ICONS.first { it.color == LauncherIconManager.nearestColor(0xFF50B050.toInt()) }.suffix)
        assertEquals("Gray", ICONS.first { it.color == LauncherIconManager.nearestColor(0xFFA0A0A0.toInt()) }.suffix)
        assertEquals("a dull orange", "Brown", ICONS.first { it.color == LauncherIconManager.nearestColor(0xFF70503F.toInt()) }.suffix)
        for (icon in ICONS) assertEquals(icon.color, LauncherIconManager.nearestColor(icon.color))
        assertTrue(apply(0xFFD03030.toInt()))
        assertEquals(listOf("Red"), shown)
    }

    @Test
    fun theFakeCallShortcutFollowsTheIcon() {
        FakeCallLauncherShortcut.set(app, true)
        assertTrue(apply(red.color))
        assertTrue(FakeCallLauncherShortcut.isOn(app))
        val shortcut = app.getSystemService(android.content.pm.ShortcutManager::class.java).dynamicShortcuts.single()
        assertEquals("auk.dialer.vroot.LauncherAlias_Red", shortcut.activity!!.className)
        FakeCallLauncherShortcut.set(app, false)
        assertTrue(apply(black.color))
        assertFalse(FakeCallLauncherShortcut.isOn(app))
    }

    @Test
    fun twoIconsLeftByAMishapBecomeOneAgain() {
        packages.setComponentEnabledSetting(
            ComponentName(app.packageName, "auk.dialer.vroot.LauncherAlias_Blue"), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
        )
        assertEquals(2, shown.size)
        assertTrue(apply(red.color))
        assertEquals(listOf("Red"), shown)
    }
}
