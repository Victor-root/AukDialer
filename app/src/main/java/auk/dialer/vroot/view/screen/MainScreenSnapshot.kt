package auk.dialer.vroot.view.screen

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/**
 * How the main screen looked as another screen came over it, kept for the way back: the screen is
 * built again then, and that work, done as the other one slides away, stalls the slide. Showing the
 * picture meanwhile and building the screen once the slide has ended leaves the slide nothing to wait for.
 */
@Stable
class MainScreenSnapshot {
    var image: ImageBitmap? = null
}

val LocalMainScreenSnapshot = staticCompositionLocalOf { MainScreenSnapshot() }

/** Records the screen it is on into [layer] when asked, to take a picture of it. */
@Stable
class MainScreenCapture(private val layer: GraphicsLayer) {
    /** Only while a picture is being taken: a recording modifier on the screen all the time costs the frames of the slide over it. */
    var requested by mutableStateOf(false)
        private set
    private var recorded = false

    val modifier: Modifier = Modifier.drawWithContent {
        drawContent()
        if (!recorded) {
            layer.record(size = IntSize(size.width.roundToInt(), size.height.roundToInt())) {
                this@drawWithContent.drawContent()
            }
            recorded = true
        }
    }

    suspend fun take(): ImageBitmap? {
        recorded = false
        requested = true
        // One frame for the request to invalidate the content, the next for it to be drawn.
        withFrameNanos {}
        withFrameNanos {}
        val image = if (recorded && layer.size != IntSize.Zero) layer.toImageBitmap() else null
        requested = false
        return image
    }
}
