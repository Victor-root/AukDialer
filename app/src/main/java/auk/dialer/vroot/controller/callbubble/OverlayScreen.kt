package auk.dialer.vroot.controller.callbubble

import android.content.Context
import android.graphics.Insets
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Gravity
import android.view.Surface
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.annotation.RequiresApi
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** The phone's screen as a window laid over every app has to know it. */
class OverlayScreen(context: Context) {
    private val display: Display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

    /** For the windows shown over the apps. */
    val windowContext: Context = context.createDisplayContext(display).let {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) it.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null) else it
    }
    private val windowManager = windowContext.getSystemService(WindowManager::class.java)

    /** The whole screen, bars included. */
    val bounds: Rect
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) windowManager.currentWindowMetrics.bounds else realSize().let { Rect(0, 0, it.x, it.y) }

    /** What the system bars, be they hidden for now, and the camera take on each side. */
    val insets: Insets
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
        } else {
            olderInsets()
        }

    /** Whether an app fills the screen, as a game or a film does. */
    suspend fun isFilled(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) isFilledNow() else withTimeoutOrNull(PROBE_MS) { startsAtTheTop() } ?: false

    @RequiresApi(Build.VERSION_CODES.R)
    private fun isFilledNow(): Boolean {
        val insets = windowManager.currentWindowMetrics.windowInsets
        // Android brings the status bar back over a full screen app while a call is under way, but
        // not the navigation bar, which some phones do not have at all.
        val navigationBar = WindowInsets.Type.navigationBars()
        return !insets.isVisible(WindowInsets.Type.statusBars()) ||
            (!insets.isVisible(navigationBar) && insets.getInsetsIgnoringVisibility(navigationBar) != Insets.NONE)
    }

    /** Before Android 11 a window only learns where the bars are by being laid out clear of them: one that is not seen does. */
    private suspend fun startsAtTheTop(): Boolean = suspendCancellableCoroutine { result ->
        val probe = object : View(windowContext) {
            override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                val at = IntArray(2).also(::getLocationOnScreen)
                post {
                    if (result.isActive) {
                        windowManager.removeViewImmediate(this)
                        result.resume(at[1] == 0)
                    }
                }
            }
        }
        val params = WindowManager.LayoutParams(
            1, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.LEFT }
        windowManager.addView(probe, params)
        result.invokeOnCancellation { probe.post { windowManager.removeViewImmediate(probe) } }
    }

    @Suppress("DEPRECATION")
    private fun realSize() = Point().also(display::getRealSize)

    @Suppress("DEPRECATION")
    private fun olderInsets(): Insets {
        val whole = realSize()
        val usable = Point().also(display::getSize)
        val across = whole.x - usable.x
        val onLeft = display.rotation == Surface.ROTATION_270
        val statusBar = windowContext.resources.run { getDimensionPixelSize(getIdentifier("status_bar_height", "dimen", "android")) }
        val bars = Insets.of(if (onLeft) across else 0, statusBar, if (onLeft) 0 else across, whole.y - usable.y)
        val camera = display.cutout?.run { Insets.of(safeInsetLeft, safeInsetTop, safeInsetRight, safeInsetBottom) } ?: Insets.NONE
        return Insets.max(bars, camera)
    }

    private companion object {
        const val PROBE_MS = 300L
    }
}
