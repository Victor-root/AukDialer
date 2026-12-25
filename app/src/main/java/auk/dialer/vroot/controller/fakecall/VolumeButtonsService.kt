package auk.dialer.vroot.controller.fakecall

import auk.dialer.vroot.controller.journal.Journal
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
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
 * content nor what is typed.
 */
class VolumeButtonsService : AccessibilityService() {
    private val prefs: PreferenceManager by inject()
    private val fakeCalls: FakeCalls by inject()
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var detector: VolumeGestureDetector? = null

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
                Journal.note { "volume buttons: watched for $gesture" }
                detector = VolumeGestureDetector(gesture, timer, audio::isMusicActive, ::changeVolume) {
                    Journal.note { "volume buttons: $gesture recognised" }
                    if (gesture == VolumeGesture.BothHeld) bothHeldAt = SystemClock.elapsedRealtime()
                    fakeCalls.start()
                }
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
            detector?.reset()
            return false
        }
        val kept = detector?.onButton(button, event.action == KeyEvent.ACTION_DOWN) ?: false
        Journal.note {
            val playing = getSystemService(AudioManager::class.java).isMusicActive
            "volume buttons: $button ${pressed(event)}${if (kept) ", kept from Android" else ""}${if (playing) ", while sound plays" else ""}"
        }
        return kept
    }

    private fun pressed(event: KeyEvent) = if (event.action == KeyEvent.ACTION_DOWN) "down" else "up"

    /** What a press kept from Android would have done. */
    private fun changeVolume(button: VolumeButton) {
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
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Longer than Android waits, both buttons held, before it runs its own shortcut. */
        private const val BOTH_HELD_MS = 5000L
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
