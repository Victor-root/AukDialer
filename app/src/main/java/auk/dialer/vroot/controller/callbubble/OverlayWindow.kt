package auk.dialer.vroot.controller.callbubble

import auk.dialer.vroot.controller.journal.TouchWatch
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * A window of its own over every app, holding [content]. It never takes the keyboard's focus, so the
 * app below keeps it, along with its full screen. [onTouch] sees the touches before the content does,
 * and keeps those it returns true for.
 */
class OverlayWindow(
    context: Context,
    private val onTouch: (MotionEvent) -> Boolean = { false },
    content: @Composable () -> Unit
) : LifecycleOwner, SavedStateRegistryOwner {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT
    ).apply {
        // Placed in the whole screen, whether the app below shows the system bars or not.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    // A window context follows the phone's language, not the one chosen for the app.
    private val viewContext = ContextThemeWrapper(context, 0).apply {
        applyOverrideConfiguration(Configuration().apply { setLocales(context.applicationContext.resources.configuration.locales) })
    }

    val view: View = object : FrameLayout(viewContext) {
        private val gesture = TouchWatch.Gesture()

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            gesture.follow(event, this, "bubble")
            return onTouch(event) || super.dispatchTouchEvent(event)
        }
    }.apply {
        setViewTreeLifecycleOwner(this@OverlayWindow)
        setViewTreeSavedStateRegistryOwner(this@OverlayWindow)
        addView(ComposeView(viewContext).apply { setContent(content) })
    }

    fun open() {
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        windowManager.addView(view, params)
    }

    fun update() {
        if (view.isAttachedToWindow) windowManager.updateViewLayout(view, params)
    }

    fun close() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        windowManager.removeViewImmediate(view)
    }
}
