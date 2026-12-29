package auk.dialer.vroot.view.screen

import android.provider.Settings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.picture
import auk.dialer.vroot.testing.setUpPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What is behind a call. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class CallBackgroundsTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private val moving = listOf(
        PreferenceManager.CALL_BACKGROUND_ANIMATED, PreferenceManager.CALL_BACKGROUND_WAVES, PreferenceManager.CALL_BACKGROUND_RINGS,
        PreferenceManager.CALL_BACKGROUND_BUBBLES, PreferenceManager.CALL_BACKGROUND_AURORA
    )
    private val still = listOf(PreferenceManager.CALL_BACKGROUND_PLAIN, PreferenceManager.CALL_BACKGROUND_GRADIENT)

    @Before
    fun setUp() = auk.setUpPhone()

    private fun show(style: Int, photo: String? = null, picture: String? = null, photoBehind: Boolean = true) =
        screen.show { ExpressiveBackground(photo, picture, style, photoBehindAnimation = photoBehind) }

    private fun stopAnimations() = Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

    private fun pixels(): List<Int> = screen.picture().run { IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) } }.toList()

    @Test
    fun eachLooksLikeNoOther() {
        val seen = (moving + still).associateWith { show(it); pixels() }
        assertEquals("the plain one is of one colour", 1, seen.getValue(PreferenceManager.CALL_BACKGROUND_PLAIN).distinct().size)
        for (style in seen.keys - PreferenceManager.CALL_BACKGROUND_PLAIN) assertTrue("style $style", seen.getValue(style).distinct().size > 20)
        assertEquals(seen.size, seen.values.distinct().size)
    }

    @Test
    fun theMovingOnesMoveAndTheOthersDoNot() {
        for (style in moving + still) {
            show(style)
            val before = pixels()
            screen.settle(seconds = 3)
            assertEquals("style $style moves", style in moving, before != pixels())
        }
    }

    @Test
    fun nothingMovesOnAPhoneWithoutAnimations() {
        stopAnimations()
        for (style in moving) {
            show(style)
            val before = pixels()
            screen.settle(seconds = 3)
            assertTrue("style $style", before == pixels())
        }
    }

    // The page's own colour is laid over the top and the bottom of a picture, for the texts, not over this part.
    private fun middle(): Color = screen.picture().run { Color(getPixel(width / 2, height * 2 / 5)) }

    @Test
    fun aPictureChosenForTheCallTakesTheWholeScreen() {
        val green = picture(Color(0xFF00C000).toArgb()).toString()
        val red = picture(Color.Red.toArgb()).toString()
        for (style in moving + still + PreferenceManager.CALL_BACKGROUND_PHOTO) {
            show(style, photo = red, picture = green)
            auk.waitUntil("the picture over style $style") { middle() == Color(0xFF00C000) }
        }
    }

    @Test
    fun aPictureThatCannotBeReadLeavesTheStyleChosen() {
        show(PreferenceManager.CALL_BACKGROUND_WAVES, picture = "file:///nowhere.png")
        auk.waitUntil("the waves") { pixels().distinct().size > 20 }
    }

    @Test
    fun thePhotoStyleShowsTheContactsPhotoOrElseTheMovingOne() {
        // The two are not drawn at the very same moment: moving, they would differ by a shade.
        stopAnimations()
        val red = picture(Color.Red.toArgb()).toString()
        show(PreferenceManager.CALL_BACKGROUND_PHOTO, photo = red)
        auk.waitUntil("their photo") { middle().run { this.red > 0.95f && green < 0.05f } }
        show(PreferenceManager.CALL_BACKGROUND_PHOTO)
        val without = pixels()
        show(PreferenceManager.CALL_BACKGROUND_ANIMATED)
        assertEquals(pixels(), without)
    }

    @Test
    fun behindTheMovingOneThePhotoIsAHintOrNotThere() {
        val red = picture(Color.Red.toArgb()).toString()
        fun reddish(photoBehind: Boolean): Boolean {
            show(PreferenceManager.CALL_BACKGROUND_ANIMATED, photo = red, photoBehind = photoBehind)
            repeat(20) { screen.settle(); Thread.sleep(20) }
            return middle().run { this.red - blue > 0.25f }
        }
        assertTrue(reddish(photoBehind = true))
        assertFalse(reddish(photoBehind = false))
    }
}
