package auk.dialer.vroot.view.screen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
import java.io.File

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

    /** The colour in the middle, [down] the screen: by itself, where the page's own colour laid over a picture is thinnest. */
    private fun middle(down: Float = 0.58f): Color = screen.picture().run { Color(getPixel(width / 2, (height * down).toInt())) }

    @Test
    fun aPictureChosenForTheCallTakesTheWholeScreen() {
        val green = picture(Color.Green.toArgb()).toString()
        val red = picture(Color.Red.toArgb()).toString()
        for (style in moving + still + PreferenceManager.CALL_BACKGROUND_PHOTO) {
            show(style, photo = red, picture = green)
            auk.waitUntil("the picture over style $style") { middle().run { this.green > 0.95f && this.red < 0.6f } }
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
        auk.waitUntil("their photo") { middle().run { this.red > 0.95f && green < 0.6f } }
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
            return middle().run { this.red - blue > 0.15f }
        }
        assertTrue(reddish(photoBehind = true))
        assertFalse(reddish(photoBehind = false))
    }

    @Test
    fun theCallerStaysReadableOverAPhotoOfAnyColour() {
        stopAnimations()
        val black = picture(Color.Black.toArgb()).toString()
        for (style in listOf(PreferenceManager.CALL_BACKGROUND_PHOTO, PreferenceManager.CALL_BACKGROUND_ANIMATED)) {
            show(style, photo = black)
            auk.waitUntil("the photo over style $style") { middle().luminance() < 0.5f }
            for (down in listOf(0.38f, 0.42f, 0.46f, 0.5f)) {
                assertTrue("style $style at $down: ${middle(down)}", middle(down).luminance() > 0.25f)
            }
        }
    }

    @Test
    fun thePhotoIsBlurredWhateverTheAndroid() {
        stopAnimations()
        val halves = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.Red.toArgb())
            Canvas(this).drawRect(100f, 0f, 200f, 200f, Paint().apply { color = Color.Blue.toArgb() })
        }
        val file = File(app.cacheDir, "halves.png").apply { outputStream().use { halves.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        show(PreferenceManager.CALL_BACKGROUND_PHOTO, photo = Uri.fromFile(file).toString())
        auk.waitUntil("the photo") { middle().run { blue - green > 0.1f } }
        val row = screen.picture().run { List(width) { getPixel(it, (height * 0.58f).toInt()) } }
        assertTrue("${row.distinct().size} shades from red to blue", row.distinct().size > 20)
    }
}
