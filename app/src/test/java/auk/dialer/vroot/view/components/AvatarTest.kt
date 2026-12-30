package auk.dialer.vroot.view.components

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.contrast
import auk.dialer.vroot.testing.setUpPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The round picture of someone who has none. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class AvatarTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    // One name for each of the twelve hues.
    private val names = generateSequence(0) { it + 1 }.map { "Nom $it" }.distinctBy(::aukAvatarHueIndex).take(AukAvatarDefaults.HueCount).toList()

    @Before
    fun setUp() = auk.setUpPhone()

    private fun set(key: String, on: Boolean) = auk.get<PreferenceManager>().setBoolean(key, on)

    @Test
    fun theLettersCanBeReadInEveryColour() {
        val bad = mutableListOf<String>()
        for (dark in listOf(false, true)) for (vivid in listOf(false, true)) {
            screen.show(dark) {
                for (name in names) aukAvatarColors(name, vivid = vivid).run {
                    val contrast = contrast(content, container)
                    // White on a full colour is the look chosen, which its large letters allow.
                    if (contrast < if (vivid) 2.6f else 4.5f) bad += "$name dark $dark vivid $vivid: $contrast"
                }
            }
        }
        assertEquals(emptyList<String>(), bad)
    }

    @Test
    fun theLettersCanBeReadOnAGradient() {
        set(PreferenceManager.KEY_GRADIENT_AVATARS, true)
        val bad = mutableListOf<String>()
        for (dark in listOf(false, true)) for (vivid in listOf(false, true)) {
            set(PreferenceManager.KEY_VIVID_COLORS, vivid)
            screen.show(dark) { Column { for (name in names) AukAvatar(name, modifier = Modifier.size(48.dp)) } }
            val picture = screen.picture()
            for ((index, name) in names.withIndex()) {
                // Its lightest part, above the letters.
                val behind = Color(picture.getPixel(48, index * 96 + 20))
                val best = Bitmap.createBitmap(picture, 24, index * 96 + 30, 48, 36).colours().maxOf { contrast(it, behind) }
                if (best < 2.4f) bad += "$name dark $dark vivid $vivid: $best"
            }
        }
        assertEquals(emptyList<String>(), bad)
    }

    private fun Bitmap.colours(): List<Color> = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.map { Color(it) }

    @Test
    fun theSameLineHasTheSameColourHoweverItIsWritten() {
        assertEquals(aukAvatarColorKey("+33 6 12 34 56 78"), aukAvatarColorKey("0612345678"))
        assertEquals(aukAvatarColorKey("06 12 34 56 78"), aukAvatarColorKey("0612345678"))
        assertNotEquals(aukAvatarColorKey("0612345679"), aukAvatarColorKey("0612345678"))
        assertEquals("a name has its own, digits or not", "Taxi 2000", aukAvatarColorKey("Taxi 2000"))
        assertEquals("a short number too", "115", aukAvatarColorKey("115"))
        assertEquals("nothing to tell it by", null, aukAvatarColorKey("12"))
        assertEquals(null, aukAvatarColorKey(""))
    }

    @Test
    fun itsLettersAreTheFirstOfTheNameOrOfEachWord() {
        val given = listOf("alice durand", "Émile", "2 Rue des Lilas", "(Zoé)", "Jean-Luc Marc Paul")
        fun letters(): List<String> {
            screen.show { Column { for (name in given) AukAvatar(name, modifier = Modifier.size(48.dp)) } }
            return screen.written()
        }
        assertEquals(listOf("A", "É", "R", "Z", "J"), letters())
        set(PreferenceManager.KEY_GRADIENT_AVATARS, true)
        assertEquals("two on a gradient", listOf("AD", "ÉM", "RD", "ZO", "JM"), letters())
        set(PreferenceManager.KEY_SHOW_FIRST_LETTER, false)
        assertEquals("none wanted", emptyList<String>(), letters())
    }

    @Test
    fun aNumberHasNoLetters() {
        screen.show { AukAvatar("0612345678", modifier = Modifier.size(48.dp)) }
        assertEquals(emptyList<String>(), screen.written())
    }

    @Test
    fun withoutColoursEveryoneLooksTheSame() {
        fun shown(): Int {
            val found = mutableSetOf<AukAvatarColors>()
            screen.show { for (name in names) found += aukAvatarColors(name, aukAvatarStyle().colorful) }
            return found.size
        }
        assertEquals(names.size, shown())
        set(PreferenceManager.KEY_COLORFUL_AVATARS, false)
        assertEquals(1, shown())
    }

    @Test
    fun aGradientIsOneAndAPlainColourIsNot() {
        fun colours(): Int {
            screen.show { AukAvatar("0612345678", modifier = Modifier.size(200.dp)) }
            return Bitmap.createBitmap(screen.picture(), 40, 100, 80, 40).colours().distinct().size
        }
        assertEquals(1, colours())
        set(PreferenceManager.KEY_GRADIENT_AVATARS, true)
        assertTrue(colours() > 10)
    }
}
