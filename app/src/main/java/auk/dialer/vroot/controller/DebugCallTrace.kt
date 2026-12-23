package auk.dialer.vroot.controller

import android.app.Activity
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.Application
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Display
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.controller.fakecall.VolumeButtonsService
import auk.dialer.vroot.controller.util.PreferenceManager
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What happened during the last fake or simulated calls, from the moment each was asked for, for a
 * tester to copy from the debug tools and send: whether the phone let the app run while the call was
 * waited for, whether the call screen showed and lit the screen, who ended the call. Neither names nor
 * numbers go in, and real calls never do. Kept in a file, as the phone may end the app while a call is
 * waited for. Only in debug and test builds.
 */
object DebugCallTrace {
    private const val TAG = "AukCallDebug"
    private const val KEPT_CALLS = 6
    private const val BETWEEN_CALLS = "\n\n"
    private const val TICK_MS = 500L
    private const val STALLED_MS = 2_500L
    private const val GIVE_UP_AFTER_MS = 10 * 60_000L

    private lateinit var app: Application
    private val handler = Handler(Looper.getMainLooper())
    private var active = false
    private var giveUpAt = 0L
    private var lastState = ""
    private var tickElapsed = 0L
    private var tickUptime = 0L

    var text by mutableStateOf("")
        private set

    /** Called as the process starts, with the time of the fake call it finds waited for, if any. */
    fun watch(application: Application, waitedFor: Long?) {
        if (!BuildConfig.DEBUG_TOOLS) return
        app = application
        text = try { file().readText() } catch (_: IOException) { "" }
        app.registerActivityLifecycleCallbacks(ActivityTrace)
        if (waitedFor == null || text.isEmpty()) return
        val neverRang = "app: the call planned for ${time(waitedFor)} never rang"
        if (System.currentTimeMillis() > waitedFor + GIVE_UP_AFTER_MS) {
            if (neverRang !in text) write(neverRang)
            return
        }
        activate(waitedFor)
        add("app: its process starts again, ${lastExit()}")
    }

    /** Opens the trace of a call, to ring at [plannedAt] or right away. */
    fun start(context: Context, prefs: PreferenceManager, kind: String, plannedAt: Long? = null) {
        if (!BuildConfig.DEBUG_TOOLS) return
        text = text.split(BETWEEN_CALLS).filter { it.isNotBlank() }.takeLast(KEPT_CALLS - 1)
            .plus(header(context, prefs, kind)).joinToString(BETWEEN_CALLS)
        activate(plannedAt ?: System.currentTimeMillis())
        add(if (plannedAt == null) "asked for, right away" else "asked for, planned for ${time(plannedAt)}")
    }

    fun add(event: String) {
        if (!active) return
        lastState = state()
        write("$event  [$lastState]")
    }

    fun end() {
        active = false
        handler.removeCallbacks(tick)
    }

    private fun activate(ringsAt: Long) {
        active = true
        giveUpAt = ringsAt + GIVE_UP_AFTER_MS
        lastState = state()
        tickElapsed = SystemClock.elapsedRealtime()
        tickUptime = SystemClock.uptimeMillis()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, TICK_MS)
    }

    /** Notes a change of the phone's state, and the time the app was not left to run. */
    private val tick = object : Runnable {
        override fun run() {
            val elapsed = SystemClock.elapsedRealtime()
            val uptime = SystemClock.uptimeMillis()
            val stalled = elapsed - tickElapsed
            if (stalled > STALLED_MS) {
                val asleep = stalled - (uptime - tickUptime)
                add("app: did not run for ${seconds(stalled)}, of which the phone slept ${seconds(asleep)}")
            } else if (state() != lastState) {
                add("phone: state changed")
            }
            tickElapsed = elapsed
            tickUptime = uptime
            if (System.currentTimeMillis() > giveUpAt) {
                add("trace: given up")
                end()
            } else {
                handler.postDelayed(this, TICK_MS)
            }
        }
    }

    private object ActivityTrace : Application.ActivityLifecycleCallbacks {
        private fun note(activity: Activity, event: String) = add("${activity.javaClass.simpleName}: $event")

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = note(activity, "created")
        override fun onActivityStarted(activity: Activity) = note(activity, "started")
        override fun onActivityResumed(activity: Activity) = note(activity, "resumed")
        override fun onActivityPaused(activity: Activity) = note(activity, "paused")
        override fun onActivityStopped(activity: Activity) = note(activity, "stopped")
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = note(activity, "destroyed")
    }

    private fun write(event: String) {
        val line = "${time(System.currentTimeMillis())}  $event"
        Log.d(TAG, "trace: $line")
        text += "\n$line"
        try {
            file().writeText(text)
        } catch (e: IOException) {
            Log.d(TAG, "trace not kept", e)
        }
    }

    private fun file() = File(app.noBackupFilesDir, "debug_call_trace")

    private fun time(at: Long) = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date(at))

    fun seconds(ms: Long): String = String.format(Locale.ROOT, "%.2f s", ms / 1000f)

    private inline fun <reified T : Any> service(): T = app.getSystemService(T::class.java)

    private fun state(): String {
        val display = when (service<DisplayManager>().getDisplay(Display.DEFAULT_DISPLAY).state) {
            Display.STATE_ON -> "on"
            Display.STATE_OFF -> "off"
            Display.STATE_DOZE, Display.STATE_DOZE_SUSPEND -> "always-on"
            else -> "other"
        }
        val awake = if (service<PowerManager>().isInteractive) "awake" else "asleep"
        val locked = if (service<KeyguardManager>().isKeyguardLocked) "locked" else "unlocked"
        val process = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        return "screen $display, $awake, $locked, importance ${process.importance}, audio ${service<AudioManager>().mode}"
    }

    /** What the phone allows the app, any of which may keep a call from ringing or from showing. */
    private fun header(context: Context, prefs: PreferenceManager, kind: String): String {
        val power = service<PowerManager>()
        val notifications = service<NotificationManager>()
        val fullScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || notifications.canUseFullScreenIntent()
        return "$kind, AukDialer ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
            "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${Build.DISPLAY}\n" +
            "gesture=${prefs.getInt(PreferenceManager.KEY_FAKE_CALL_GESTURE, 0)} " +
            "accessibility=${VolumeButtonsService.isOn(context)} " +
            "bubble=${prefs.getBoolean(PreferenceManager.KEY_CALL_BUBBLE, false)} " +
            "autoRecording=${prefs.getBoolean(PreferenceManager.KEY_CALL_RECORDING_AUTO, false)}\n" +
            "overlay=${Settings.canDrawOverlays(context)} fullScreen=$fullScreen " +
            "notifications=${notifications.areNotificationsEnabled()} " +
            "exactAlarms=${service<AlarmManager>().canScheduleExactAlarms()}\n" +
            "batteryUnrestricted=${power.isIgnoringBatteryOptimizations(context.packageName)} " +
            "backgroundRestricted=${service<ActivityManager>().isBackgroundRestricted} " +
            "standbyBucket=${service<UsageStatsManager>().appStandbyBucket} powerSave=${power.isPowerSaveMode}\n" +
            "ringer=${service<AudioManager>().ringerMode} doNotDisturb=${notifications.currentInterruptionFilter} " +
            "lockCode=${service<KeyguardManager>().isDeviceSecure}"
    }

    private fun lastExit(): String {
        val exit = service<ActivityManager>().getHistoricalProcessExitReasons(null, 0, 1).firstOrNull()
            ?: return "no earlier end known"
        return "ended at ${time(exit.timestamp)}, reason ${exit.reason}, importance ${exit.importance}, ${exit.description}"
    }
}
