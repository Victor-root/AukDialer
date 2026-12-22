package auk.dialer.vroot.controller

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.controller.util.PreferenceManager
import java.util.Locale

/**
 * What happened during the last fake or simulated call, for a tester to copy from the debug tools and
 * send: who ended it, and after how long. Neither names nor numbers go in, and real calls never do.
 * Only in debug and test builds.
 */
object DebugCallTrace {
    private const val TAG = "AukCallDebug"
    // Null outside of such a call, so that a real one that follows leaves nothing here.
    private var startedAt: Long? = null
    private var audio: AudioManager? = null

    var text by mutableStateOf("")
        private set

    fun start(context: Context, prefs: PreferenceManager, kind: String) {
        if (!BuildConfig.DEBUG_TOOLS) return
        startedAt = SystemClock.elapsedRealtime()
        audio = context.getSystemService(AudioManager::class.java)
        text = "$kind, AukDialer ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
            "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${Build.DISPLAY}\n" +
            "gesture=${prefs.getInt(PreferenceManager.KEY_FAKE_CALL_GESTURE, 0)} " +
            "bubble=${prefs.getBoolean(PreferenceManager.KEY_CALL_BUBBLE, false)} " +
            "autoRecording=${prefs.getBoolean(PreferenceManager.KEY_CALL_RECORDING_AUTO, false)}"
        add("asked for")
    }

    fun add(event: String) {
        val start = startedAt ?: return
        val seconds = (SystemClock.elapsedRealtime() - start) / 1000f
        val line = String.format(Locale.ROOT, "%.2f s  %s [audio mode %d]", seconds, event, audio?.mode ?: -1)
        Log.d(TAG, "trace: $line")
        text += "\n$line"
    }

    fun end() {
        startedAt = null
    }
}
