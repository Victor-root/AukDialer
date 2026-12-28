package auk.dialer.vroot.view.theme

import android.app.WallpaperManager
import android.graphics.Color
import android.provider.Settings
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeWallpaper
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.setUpPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The colours taken from the wallpaper, by way of Android's own when they follow it. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [FakeWallpaper::class])
class WallpaperColorsTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    @Before
    fun setUp() = FakeWallpaper.forget()

    // Android's own colours are blue here, as on a phone that no longer follows its wallpaper.
    private val blue = Color.rgb(20, 60, 230)
    private val red = Color.rgb(200, 30, 30)
    private val grey = Color.rgb(120, 122, 121)

    private fun record(key: String, value: String?) = Settings.Secure.putString(app.contentResolver, key, value)
    private fun recordAndroid(value: String?) = record("theme_customization_overlay_packages", value)
    private fun recordColorOs(value: String) = Settings.System.putString(app.contentResolver, "wall_paper_seed_color", value)

    private fun ColorScheme.told() = listOf(primary, secondaryContainer, tertiary).map { it.toArgb() }
    private fun assertAndroids(why: String) {
        assertEquals(why, dynamicLightColorScheme(app).told(), aukDynamicColorScheme(app, darkTheme = false).told())
        assertEquals("$why, dark", dynamicDarkColorScheme(app).told(), aukDynamicColorScheme(app, darkTheme = true).told())
    }
    private fun assertFrom(why: String, seed: Int) {
        for (dark in listOf(false, true)) assertEquals(why, aukColorSchemeFromSeed(seed, dark).told(), aukDynamicColorScheme(app, dark).told())
    }

    @Test
    fun androidsColoursAreKeptWhenTheyFollowTheWallpaper() {
        assertAndroids("nothing says otherwise")
        FakeWallpaper.show(blue)
        assertAndroids("a blue wallpaper")
        FakeWallpaper.show(grey)
        assertAndroids("a grey one, which has no colour to follow")
    }

    @Test
    fun coloursThatNoLongerFollowTheWallpaperAreMadeFromIt() {
        FakeWallpaper.show(red)
        assertFrom("a red wallpaper", red)
    }

    @Test
    fun aColourPickedInAndroidsSettingsWinsOverTheWallpaper() {
        FakeWallpaper.show(red)
        recordAndroid("""{"android.theme.customization.color_source":"preset","android.theme.customization.system_palette":"FF00AA00"}""")
        assertAndroids("one of its fixed colours")
        recordAndroid("""{"android.theme.customization.color_source":"home_wallpaper","android.theme.customization.system_palette":"#143CE6"}""")
        assertAndroids("a colour drawn from the wallpaper, but not its main one")
        recordAndroid("""{"android.theme.customization.accent_color":"143CE6"}""")
        assertAndroids("the same, as older versions write it")
        recordAndroid("""{"android.theme.customization.system_palette":"777777"}""")
        assertAndroids("no colour at all")
    }

    @Test
    fun aRecordThatDoesNotFitAndroidsColoursIsNotBelieved() {
        FakeWallpaper.show(red)
        for (record in listOf("""{"android.theme.customization.system_palette":"FF00AA00"}""", "{}", "not a record", """{"android.theme.customization.system_palette":"blue"}""")) {
            recordAndroid(record)
            assertFrom(record, red)
        }
    }

    @Test
    fun oppoPhonesKeepTheColourElsewhere() {
        recordColorOs("$red&1&home")
        assertFrom("with a live wallpaper, which has no colour", red)
        recordColorOs("none&1")
        assertAndroids("nothing written there")
        recordColorOs("$red&1&home")
        FakeWallpaper.show(blue)
        assertAndroids("the wallpaper's own colour comes first")
    }

    @Test
    @Config(sdk = [29])
    fun beforeAndroid12TheWallpapersFirstRealColourIsTaken() {
        assertFrom("no wallpaper", DEFAULT_PRIMARY_COLOR)
        FakeWallpaper.show(grey, Color.rgb(20, 4, 4), red)
        assertFrom("neither a grey nor almost black", red)
        FakeWallpaper.show(grey)
        assertFrom("nothing but grey", DEFAULT_PRIMARY_COLOR)
    }

    @Test
    fun theAppFollowsAChangeOfWallpaperWhileItIsOpen() {
        auk.setUpPhone()
        val prefs = auk.get<PreferenceManager>()
        prefs.setBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, true)
        prefs.setBoolean(PreferenceManager.KEY_VIVID_COLORS, false)
        var primary = 0
        screen.show { primary = MaterialTheme.colorScheme.primary.toArgb() }
        val before = primary
        FakeWallpaper.show(red, which = WallpaperManager.FLAG_LOCK)
        screen.settle()
        assertEquals("the lock screen's own", before, primary)
        FakeWallpaper.show(red)
        screen.settle()
        assertEquals(aukColorSchemeFromSeed(red, darkTheme = false).primary.toArgb(), primary)

        FakeWallpaper.show()
        val green = Color.rgb(20, 140, 40)
        recordColorOs("$green&1&home")
        app.contentResolver.notifyChange(Settings.System.getUriFor("wall_paper_seed_color"), null)
        screen.settle()
        assertEquals("told by the phone's record alone", aukColorSchemeFromSeed(green, darkTheme = false).primary.toArgb(), primary)

        prefs.setBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, false)
        screen.settle()
        assertNotEquals(aukColorSchemeFromSeed(green, darkTheme = false).primary.toArgb(), primary)
        assertEquals("no longer watched", 0, FakeWallpaper.watchers)
    }
}
