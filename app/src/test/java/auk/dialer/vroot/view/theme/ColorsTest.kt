package auk.dialer.vroot.view.theme

import android.graphics.Color.colorToHSV
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.testing.contrast
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Whether what is written can be read, whatever the colour picked and the way it is laid on. */
@RunWith(RobolectricTestRunner::class)
class ColorsTest {
    // The app's own twenty, then what a wallpaper may give: no colour at all, black, white, and the extremes.
    private val seeds = LauncherIconManager.ICONS.map { (seed, _) -> seed } +
        listOf(0xFF808080, 0xFF000000, 0xFFFFFFFF, 0xFFFFFF00, 0xFF0000FF, 0xFF00FF00, 0xFFFF0000).map { it.toInt() }

    private fun hex(color: Int) = "#%06X".format(color and 0xFFFFFF)

    private fun eachScheme(look: (name: String, seed: Int, dark: Boolean, vivid: Boolean, scheme: ColorScheme) -> Unit) {
        for (seed in seeds) for (dark in listOf(false, true)) for (black in listOf(false, true)) for (vivid in listOf(false, true)) {
            if (black && !dark) continue
            val neutral = aukColorSchemeFromSeed(seed, dark).withNeutralSurfaces(dark, black)
            val name = hex(seed) + (if (dark) " dark" else " light") + (if (black) " black" else "") + if (vivid) " vivid" else ""
            look(name, seed, dark, vivid, if (vivid) neutral.withVividContainers(dark) else neutral)
        }
    }

    /** Of the pairs of a text and what it stands on, those too close to be read. */
    private fun unreadable(least: Float, pairs: (seed: Int, dark: Boolean, vivid: Boolean, scheme: ColorScheme) -> Map<String, Pair<Color, Color>>): List<String> = buildList {
        eachScheme { name, seed, dark, vivid, scheme ->
            pairs(seed, dark, vivid, scheme).forEach { (pair, colors) ->
                val contrast = contrast(colors.first, colors.second)
                if (contrast < least) add("$name, $pair: %.2f".format(contrast))
            }
        }
    }

    @Test
    fun whatIsWrittenCanBeReadInEveryColour() {
        val bad = unreadable(least = 4.5f) { seed, dark, _, scheme ->
            // Worked out before the vivid colours, as the theme does.
            val soft = aukColorSchemeFromSeed(seed, dark).softAccentColors(dark)
            with(scheme) {
                mapOf(
                    "text on the page" to (onBackground to background), "text on a surface" to (onSurface to surface),
                    "small text on a card" to (onSurfaceVariant to surfaceContainerHigh), "small text on a field" to (onSurfaceVariant to surfaceVariant),
                    "text on a card" to (onSurface to surfaceContainerHighest), "a button" to (onPrimary to primary),
                    "a tile" to (onPrimaryContainer to primaryContainer), "a picked tab" to (onSecondaryContainer to secondaryContainer),
                    "a tertiary tile" to (onTertiaryContainer to tertiaryContainer), "an error" to (onError to error),
                    "an error tile" to (onErrorContainer to errorContainer), "a picked row" to (soft.onSelection to soft.selection),
                    "the label of the field typed in" to (soft.onField to soft.field), "what is typed in it" to (onSurface to soft.field),
                    "a text in the accent" to (accentTextColor(dark) to surfaceContainerLow), "one in a dialog" to (accentTextColor(dark) to surfaceContainerHigh)
                )
            }
        }
        assertEquals(emptyList<String>(), bad)
    }

    @Test
    fun theCallScreensButtonsCanBeRead() {
        val bad = unreadable(least = 4.5f) { _, dark, vivid, scheme ->
            with(aukCallColors(scheme, dark, vivid)) {
                mapOf(
                    "answer" to (onAnswer to answer), "answer tile" to (onAnswerContainer to answerContainer),
                    "decline" to (onDecline to decline), "decline tile" to (onDeclineContainer to declineContainer),
                    "hold" to (onHold to hold), "hold tile" to (onHoldContainer to holdContainer), "a control on" to (onAction to action)
                )
            }
        }
        assertEquals(emptyList<String>(), bad)
    }

    @Test
    fun tagsAndCallButtonsCanBeRead() {
        val bad = unreadable(least = 4.5f) { seed, dark, vivid, scheme ->
            val tag = tagTonesFromSeed(seed, dark)
            val button = callButtonColorsFromSeed(seed, dark, vivid)
            mapOf(
                "a tag" to (tag.text to scheme.surface), "a tag's pill" to (tag.onContainer to tag.container),
                "the call button of a list" to (button.icon to scheme.surface), "the dialpad's" to (button.onContainer to button.container)
            )
        }
        assertEquals(emptyList<String>(), bad)
    }

    @Test
    fun aSettingsTileCarriesAWhiteIcon() {
        for (seed in seeds) assertTrue(hex(seed), contrast(Color.White, sectionTileColorFromSeed(seed)) >= 3f)
    }

    @Test
    fun onAMixedToneTheClearerOfBlackAndWhiteIsTaken() {
        for (grey in 0..255) {
            val background = Color(grey, grey, grey)
            val taken = contrast(readableOn(background), background)
            assertEquals("grey $grey", maxOf(contrast(Color.Black, background), contrast(Color.White, background)), taken, 0.001f)
        }
    }

    @Test
    fun answeringIsGreenAndHangingUpRedWhateverTheAccent() = eachScheme { name, _, dark, vivid, scheme ->
        fun hue(color: Color) = FloatArray(3).also { colorToHSV(color.toArgb(), it) }[0]
        val colors = aukCallColors(scheme, dark, vivid)
        assertTrue("$name: ${hue(colors.answer)}", hue(colors.answer) in 85f..175f)
        assertTrue("$name: ${hue(colors.decline)}", abs((hue(colors.decline) + 180) % 360 - 180) < 25f)
    }

    @Test
    fun inTheDarkOnlyVividButtonsKeepTheFullTonesOfTheDay() = eachScheme { name, seed, dark, vivid, scheme ->
        val calls = aukCallColors(scheme, dark, vivid)
        for ((button, color) in listOf("answer" to calls.answer, "hang up" to calls.decline, "dialpad" to callButtonColorsFromSeed(seed, dark, vivid).container)) {
            assertEquals("$name, $button: ${color.luminance()}", dark && !vivid, color.luminance() > 0.4f)
        }
    }

    @Test
    fun theColourPickedIsTheOneSeen() {
        fun hue(color: Int) = FloatArray(3).also { colorToHSV(color, it) }[0]
        for ((seed, _) in LauncherIconManager.ICONS) {
            val accent = aukColorSchemeFromSeed(seed, darkTheme = false).accentBarColor(dark = false)
            assertEquals("the swatch of ${hex(seed)}", accent.toArgb(), accentColorFromSeed(seed).toArgb())
            assertEquals("the same bar in the dark", accent.toArgb(), aukColorSchemeFromSeed(seed, darkTheme = true).accentBarColor(dark = true).toArgb())
            val gap = abs(hue(seed) - hue(accent.toArgb())).let { minOf(it, 360 - it) }
            assertTrue("${hex(seed)} became ${hex(accent.toArgb())}", gap < 25f)
        }
    }

    @Test
    fun pagesHaveNoTintAndTheBlackModeIsBlack() = eachScheme { name, _, dark, _, scheme ->
        with(scheme) {
            for (color in listOf(background, surface, onSurface, surfaceContainer, surfaceContainerHigh, surfaceVariant, onSurfaceVariant, outline)) {
                assertTrue("$name: ${hex(color.toArgb())}", color.red == color.green && color.green == color.blue)
            }
            if (" black" in name) assertEquals(Color.Black, background)
            else if (!dark) assertEquals(Color.White, background)
        }
    }
}
