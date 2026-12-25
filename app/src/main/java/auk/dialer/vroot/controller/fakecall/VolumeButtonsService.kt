package auk.dialer.vroot.controller.fakecall

import auk.dialer.vroot.controller.journal.Journal
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import auk.dialer.vroot.controller.util.PreferenceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/**
 * Watches the volume buttons for the gesture that asks for the fake call. The only way Android leaves
 * an app to see them while another is in front; the service asks for nothing else, neither the screen's
 * content nor what is typed. With the screen off, [ScreenOffVolumeButtons] hears them instead.
 */
class VolumeButtonsService : AccessibilityService() {
    private val prefs: PreferenceManager by inject()
    private val fakeCalls: FakeCalls by inject()
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var detector: VolumeGestureDetector? = null
    private var screenOff: ScreenOffVolumeButtons? = null
    private val down = linkedSetOf<VolumeButton>()
    private var lastButtonAt = 0L

    private val timer = object : VolumeGestureDetector.Timer {
        private val handler = Handler(Looper.getMainLooper())

        override fun start(delayMs: Long, action: () -> Unit) {
            cancel()
            handler.postDelayed(action, delayMs)
        }

        override fun cancel() = handler.removeCallbacksAndMessages(null)
    }

    override fun onServiceConnected() {
        val audio = getSystemService(AudioManager::class.java)
        scope.launch {
            prefs.settingsChanged.map { gesture(prefs) }.distinctUntilChanged().collect { gesture ->
                detector?.reset()
                screenOff?.stop()
                Journal.note { "volume buttons: watched for $gesture" }
                detector = VolumeGestureDetector(gesture, timer, audio::isMusicActive, ::changeVolume) {
                    Journal.note { "volume buttons: $gesture recognised" }
                    if (gesture == VolumeGesture.BothHeld) bothHeldAt = SystemClock.elapsedRealtime()
                    fakeCalls.start()
                }
                screenOff = if (gesture == VolumeGesture.None) null else ScreenOffVolumeButtons(
                    this@VolumeButtonsService,
                    onDown = { onScreenOffButton(it, down = true) },
                    // Which one was let go is not told.
                    onUp = { down.firstOrNull()?.let { onScreenOffButton(it, down = false) } }
                ).also { it.start() }
            }
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val button = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> VolumeButton.Up
            KeyEvent.KEYCODE_VOLUME_DOWN -> VolumeButton.Down
            else -> return false
        }
        // During a call the buttons are for its ringing and its volume alone.
        if (FakeCalls.isInCall()) {
            Journal.note { "volume buttons: $button ${pressed(event)}, left to the call" }
            down.clear()
            detector?.reset()
            return false
        }
        val kept = onButton(button, event.action == KeyEvent.ACTION_DOWN)
        Journal.note {
            val playing = getSystemService(AudioManager::class.java).isMusicActive
            "volume buttons: $button ${pressed(event)}${if (kept) ", kept from Android" else ""}${if (playing) ", while sound plays" else ""}"
        }
        return kept
    }

    private fun onScreenOffButton(button: VolumeButton, down: Boolean) {
        Journal.note { "volume buttons: $button ${if (down) "down" else "up"}, screen off" }
        onButton(button, down)
    }

    /** A button seen by either way, says whether to keep it from Android. The screen may go off between its press and its release. */
    private fun onButton(button: VolumeButton, isDown: Boolean): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (isDown && down.isNotEmpty() && now - lastButtonAt > RELEASE_LOST_MS) {
            down.clear()
            detector?.reset()
        }
        lastButtonAt = now
        if (isDown) down += button else down -= button
        return detector?.onButton(button, isDown) ?: false
    }

    private fun pressed(event: KeyEvent) = if (event.action == KeyEvent.ACTION_DOWN) "down" else "up"

    /** What a press kept from Android would have done: nothing while the phone sleeps. */
    private fun changeVolume(button: VolumeButton) {
        if (!getSystemService(PowerManager::class.java).isInteractive) return
        getSystemService(AudioManager::class.java).adjustSuggestedStreamVolume(
            if (button == VolumeButton.Up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            AudioManager.USE_DEFAULT_STREAM_TYPE,
            AudioManager.FLAG_SHOW_UI
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        Journal.note { "volume buttons: no longer watched" }
        detector?.reset()
        screenOff?.stop()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Longer than Android waits, both buttons held, before it runs its own shortcut. */
        private const val BOTH_HELD_MS = 5000L
        private const val RELEASE_LOST_MS = 3000L
        private var bothHeldAt: Long? = null

        fun hasJustSeenBothHeld(): Boolean =
            bothHeldAt?.let { SystemClock.elapsedRealtime() - it < BOTH_HELD_MS } ?: false

        fun gesture(prefs: PreferenceManager): VolumeGesture =
            VolumeGesture.of(prefs.getInt(PreferenceManager.KEY_FAKE_CALL_GESTURE, VolumeGesture.None.value))

        /** Whether the user turned the service on in the accessibility settings. */
        fun isOn(context: Context): Boolean = context.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.name == VolumeButtonsService::class.java.name }
    }
}
