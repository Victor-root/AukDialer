package auk.dialer.vroot.controller.callbubble

import auk.dialer.vroot.controller.journal.Journal
import android.app.KeyguardManager
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Insets
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.telecom.Call
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.controller.CallService
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.CallBubbleContent
import auk.dialer.vroot.view.components.CallBubblePanel
import auk.dialer.vroot.view.components.CallBubbleSize
import auk.dialer.vroot.view.components.CallBubblePanelWidth
import auk.dialer.vroot.view.theme.AukStaticMotion
import auk.dialer.vroot.view.theme.AukTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The call under way as a small bubble over the other apps, once the call screen is left. It can be
 * dragged anywhere and settles on the nearest side; a tap opens a panel beside it with the controls.
 */
class CallBubble(
    private val context: Context,
    private val prefs: PreferenceManager,
    private val launcherIconManager: LauncherIconManager
) {
    private val scope = CoroutineScope(AndroidUiDispatcher.Main + SupervisorJob())
    private var watching: Job? = null
    private var bubble: Bubble? = null

    fun isOn(): Boolean = prefs.getBoolean(PreferenceManager.KEY_CALL_BUBBLE, false) && Settings.canDrawOverlays(context)

    /** Whether a call in [state] is one the bubble shows whatever is on screen, which a ringing one is not. */
    fun shows(state: Int): Boolean = when (state) {
        Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_ACTIVE, Call.STATE_HOLDING -> isOn()
        else -> false
    }

    /** Whether a call coming in now is to ring in the bubble: the call screen would break into an app that fills the screen. */
    fun takesIncomingCall(): Boolean {
        val reason = when {
            !isOn() -> "it is off, or not allowed over other apps"
            !context.getSystemService(PowerManager::class.java).isInteractive -> "the phone sleeps"
            context.getSystemService(KeyguardManager::class.java).isKeyguardLocked -> "the phone is locked"
            !anAppFillsTheScreen() -> "no app fills the screen"
            else -> return true
        }
        Journal.note { "bubble: does not take the ringing call, $reason" }
        return false
    }

    private fun anAppFillsTheScreen(): Boolean {
        val insets = overlayContext().getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
        // Android brings the status bar back over a full screen app while a call is under way, but
        // not the navigation bar, which some phones do not have at all.
        val navigationBar = WindowInsets.Type.navigationBars()
        return !insets.isVisible(WindowInsets.Type.statusBars()) ||
            (!insets.isVisible(navigationBar) && insets.getInsetsIgnoringVisibility(navigationBar) != Insets.NONE)
    }

    private fun overlayContext(): Context = context
        .createDisplayContext(context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY))
        .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)

    /** Follows the calls from now on. Called as each series of calls begins, and harmless again. */
    fun watch() {
        if (watching != null) return
        watching = scope.launch {
            combine(
                CallService.currentCallSession,
                CallService.callScreenLeft,
                CallService.ringingInBubble,
                prefs.settingsChanged
            ) { session, left, ringing, _ ->
                left && session != null && (shows(session.state) || session.call == ringing)
            }.distinctUntilChanged().collectLatest { shown ->
                if (shown || bubble != null) Journal.note { "bubble: ${if (shown) "comes up" else "goes away"}" }
                if (shown) {
                    // The call screen stops and starts again within an instant when it is rebuilt.
                    delay(SHOW_DELAY_MS)
                    val current = bubble ?: Bubble().also { bubble = it }
                    current.visible.targetState = true
                } else {
                    bubble?.dismiss()
                }
            }
        }
    }

    /** The bubble on screen, from its first appearance until it has shrunk away. */
    private inner class Bubble : ComponentCallbacks {
        val visible = MutableTransitionState(false)
        private val windowContext = overlayContext()
        private val windowManager = windowContext.getSystemService(WindowManager::class.java)
        private var session by mutableStateOf(CallService.currentCallSession.value)
        private val position = Animatable(Offset.Zero, Offset.VectorConverter)
        private var moving: Job? = null
        private val sessions = scope.launch {
            // The last one stays while the bubble shrinks away.
            CallService.currentCallSession.collect { if (it != null) session = it }
        }
        private var panel: Panel? = null
        // A call that rings brings the panel along, which closes once it no longer does.
        private val ringing = scope.launch {
            CallService.ringingInBubble.collect { call -> if (call == null) panel?.dismiss() else openUnasked() }
        }
        private var pressed by mutableStateOf(false)

        private val window: OverlayWindow = OverlayWindow(windowContext, ::onTouch) {
            AukTheme(systemBars = false) {
                session?.let { CallBubbleContent(it, visible, pressed, onGone = ::remove) }
            }
        }

        init {
            window.params.gravity = Gravity.TOP or Gravity.LEFT
            window.params.width = px(CallBubbleSize.width)
            window.params.height = px(CallBubbleSize.height)
            window.view.setOnClickListener { togglePanel() }
            place(restingPlace())
            window.open()
            windowContext.registerComponentCallbacks(this)
        }

        fun dismiss() {
            visible.targetState = false
            panel?.dismiss()
        }

        private fun remove() {
            if (bubble !== this) return
            bubble = null
            moving?.cancel()
            sessions.cancel()
            ringing.cancel()
            panel?.remove()
            windowContext.unregisterComponentCallbacks(this)
            window.close()
        }

        private fun px(size: Dp): Int = (size.value * windowContext.resources.displayMetrics.density).roundToInt()

        /** Where the bubble's top left corner may be, clear of the system bars and the camera. */
        private fun area(): Rect {
            val metrics = windowManager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            return Rect(
                insets.left,
                insets.top,
                metrics.bounds.width() - insets.right - window.params.width,
                metrics.bounds.height() - insets.bottom - window.params.height
            )
        }

        /** Where the bubble was last left, the same share of the way down whatever the screen's shape now. */
        private fun restingPlace(): Offset {
            val area = area()
            val left = prefs.getBoolean(PreferenceManager.KEY_CALL_BUBBLE_LEFT, false)
            val down = prefs.getInt(PreferenceManager.KEY_CALL_BUBBLE_DOWN, DEFAULT_DOWN) / 1000f
            return Offset((if (left) area.left else area.right).toFloat(), area.top + area.height() * down)
        }

        private fun place(at: Offset) {
            moving?.cancel()
            moving = scope.launch { position.snapTo(at) }
            moveWindow(at)
        }

        private fun moveWindow(to: Offset) {
            window.params.x = to.x.roundToInt()
            window.params.y = to.y.roundToInt()
            window.update()
        }

        private fun settle(velocity: Offset) {
            val area = area()
            val from = Offset(window.params.x.toFloat(), window.params.y.toFloat())
            // Thrown, it goes to the side it is headed for.
            val left = from.x + velocity.x * THROW_SECONDS < area.exactCenterX()
            val top = (from.y + velocity.y * THROW_SECONDS).coerceIn(area.top.toFloat(), area.bottom.toFloat())
            prefs.setBoolean(PreferenceManager.KEY_CALL_BUBBLE_LEFT, left)
            prefs.setInt(PreferenceManager.KEY_CALL_BUBBLE_DOWN, ((top - area.top) / area.height().coerceAtLeast(1) * 1000).roundToInt())
            moving?.cancel()
            moving = scope.launch {
                position.snapTo(from)
                position.animateTo(
                    Offset((if (left) area.left else area.right).toFloat(), top),
                    AukStaticMotion.spatialDefault(),
                    velocity
                ) { moveWindow(value) }
            }
        }

        private val touchSlop = ViewConfiguration.get(windowContext).scaledTouchSlop
        private val velocityTracker = VelocityTracker.obtain()
        private var touchStart = Offset.Zero
        private var windowStart = Offset.Zero
        private var dragging = false

        // Followed on the screen rather than in the window, which moves under the finger.
        private fun onTouch(event: MotionEvent): Boolean {
            val finger = Offset(event.rawX, event.rawY)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    moving?.cancel()
                    velocityTracker.clear()
                    touchStart = finger
                    windowStart = Offset(window.params.x.toFloat(), window.params.y.toFloat())
                    dragging = false
                    pressed = true
                }
                MotionEvent.ACTION_MOVE -> {
                    val moved = finger - touchStart
                    if (!dragging && hypot(moved.x, moved.y) > touchSlop) {
                        dragging = true
                        touchStart = finger
                        panel?.dismiss()
                    }
                    if (dragging) {
                        val area = area()
                        val to = windowStart + finger - touchStart
                        moveWindow(
                            Offset(
                                to.x.coerceIn(area.left.toFloat(), area.right.toFloat()),
                                to.y.coerceIn(area.top.toFloat(), area.bottom.toFloat())
                            )
                        )
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    pressed = false
                    if (!dragging && event.actionMasked == MotionEvent.ACTION_UP) {
                        window.view.performClick()
                    }
                    velocityTracker.addScreenMovement(event)
                    velocityTracker.computeCurrentVelocity(1000)
                    settle(if (dragging) Offset(velocityTracker.xVelocity, velocityTracker.yVelocity) else Offset.Zero)
                    return true
                }
                else -> return true
            }
            velocityTracker.addScreenMovement(event)
            return true
        }

        private fun togglePanel() {
            window.view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            val open = panel
            if (open == null) panel = Panel() else open.visible.targetState = !open.visible.targetState
        }

        private fun openUnasked() {
            Journal.note { "bubble: its controls open by themselves for a ringing call" }
            panel?.remove()
            panel = Panel(unasked = true)
        }

        /**
         * The controls beside the bubble, gone at the first touch elsewhere, which the app below gets all
         * the same. A ringing call's stay through those: a game gets them all the time. [unasked], they
         * came up by themselves, perhaps under a finger busy with the app below.
         */
        private inner class Panel(unasked: Boolean = false) {
            private val touchableAt = if (unasked) SystemClock.uptimeMillis() + UNASKED_TOUCH_DELAY_MS else 0L
            val visible = MutableTransitionState(false).apply { targetState = true }
            private val bounds = windowManager.currentWindowMetrics.bounds
            private val anchor = this@Bubble.window.params
            private val onRight = anchor.x + anchor.width / 2 > bounds.width() / 2
            private val window: OverlayWindow = OverlayWindow(windowContext, ::onTouch) {
                AukTheme(systemBars = false) {
                    session?.let {
                        CallBubblePanel(
                            session = it,
                            visible = visible,
                            fromRight = onRight,
                            onOpenCall = ::openCallScreen,
                            onClose = ::dismiss,
                            onGone = ::remove
                        )
                    }
                }
            }

            init {
                val beside = if (onRight) bounds.width() - anchor.x else anchor.x + anchor.width
                val area = area()
                // Level with the bubble, short of the screen's top and bottom.
                val half = px(PANEL_HALF_HEIGHT)
                val lowest = (area.bottom + anchor.height - half).coerceAtLeast(area.top + half)
                val level = (anchor.y + anchor.height / 2).coerceIn(area.top + half, lowest)
                window.params.gravity = (if (onRight) Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL
                window.params.x = beside
                window.params.y = level - bounds.height() / 2
                window.params.width = minOf(px(CallBubblePanelWidth), bounds.width() - beside)
                window.params.flags = window.params.flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                window.open()
            }

            fun dismiss() {
                visible.targetState = false
            }

            fun remove() {
                if (panel !== this) return
                panel = null
                window.close()
            }

            private fun onTouch(event: MotionEvent): Boolean {
                if (event.actionMasked != MotionEvent.ACTION_OUTSIDE) {
                    return !visible.targetState || event.downTime < touchableAt
                }
                if (CallService.ringingInBubble.value != null) return true
                // A touch on the bubble is for the bubble, which closes the panel itself.
                val onBubble = Rect(anchor.x, anchor.y, anchor.x + anchor.width, anchor.y + anchor.height)
                    .contains(event.rawX.toInt(), event.rawY.toInt())
                if (!onBubble) dismiss()
                return true
            }

            private fun openCallScreen() {
                dismiss()
                context.startActivity(
                    Intent()
                        .setComponent(launcherIconManager.callScreenComponent())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                )
            }
        }

        // The screen turned, or its size or text size changed.
        override fun onConfigurationChanged(newConfig: Configuration) {
            val panelToMove = panel?.takeIf { it.visible.targetState && CallService.ringingInBubble.value != null }
            panel?.remove()
            window.params.width = px(CallBubbleSize.width)
            window.params.height = px(CallBubbleSize.height)
            place(restingPlace())
            if (panelToMove != null) openUnasked()
        }

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }

    private companion object {
        const val SHOW_DELAY_MS = 250L
        /** How far ahead a throw is followed to tell where the bubble was sent. */
        const val THROW_SECONDS = 0.12f
        /** Thousandths of the way down the screen. */
        const val DEFAULT_DOWN = 250
        val PANEL_HALF_HEIGHT = 84.dp
        const val UNASKED_TOUCH_DELAY_MS = 600L
    }
}

/** Adds [event] as it went over the screen: in its window, which follows the finger, it hardly moves. */
private fun VelocityTracker.addScreenMovement(event: MotionEvent) {
    val onScreen = MotionEvent.obtain(event)
    onScreen.setLocation(event.rawX, event.rawY)
    addMovement(onScreen)
    onScreen.recycle()
}
