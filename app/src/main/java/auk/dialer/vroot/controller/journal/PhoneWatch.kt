package auk.dialer.vroot.controller.journal

import androidx.annotation.RequiresApi
import android.os.Build
import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.view.Display
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.controller.util.PreferenceManager
import java.io.IOException
import java.util.Locale
import org.koin.core.context.GlobalContext

/** Notes what the phone does around the app: its screen, its lock, its sound, and whether it lets the app run. */
internal object PhoneWatch {
    private const val TICK_MS = 500L
    private const val STALLED_MS = 2_500L

    private lateinit var app: Application

    // Asking the phone for its state takes a call to it each time: never on the main thread.
    private val handler by lazy { Handler(HandlerThread("AukJournalWatch").apply { start() }.looper) }
    private var lastState = ""

    fun start(application: Application) {
        app = application
        Journal.note { "=== app process started, ${BuildConfig.VERSION_NAME} ===" }
        handler.post {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) noteEarlierEnds()
            noteState()
        }
        app.registerActivityLifecycleCallbacks(Activities)
        app.registerComponentCallbacks(Components)
        watchBroadcasts()
        watchSound()
        watchNetwork()
        GlobalContext.get().get<PreferenceManager>().watch(Settings)
        service<DisplayManager>().registerDisplayListener(Displays, handler)
    }

    private inline fun <reified T : Any> service(): T = app.getSystemService(T::class.java)

    /** Notes the phone's state if it changed since it was last noted. */
    fun noteState() {
        val state = state()
        if (state == lastState) return
        lastState = state
        Journal.note { "phone: $state" }
    }

    private fun state(): String {
        val display = displayState(service<DisplayManager>().getDisplay(Display.DEFAULT_DISPLAY)?.state)
        val awake = if (service<PowerManager>().isInteractive) "awake" else "asleep"
        val locked = if (service<KeyguardManager>().isKeyguardLocked) "locked" else "unlocked"
        val process = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        return "screen $display, $awake, $locked, app importance ${importance(process.importance)}, " +
            "audio mode ${audioMode(service<AudioManager>().mode)}"
    }

    private var lastAllowed: Map<String, Boolean>? = null

    /** Notes what was allowed or refused since the app was last seen: a dialog or a page of the phone does not say. */
    private fun noteAllowed() {
        val now = PhoneReport.allowedAndPermissions(app)
        lastAllowed?.let { before ->
            now.filter { (what, yes) -> before[what] != yes }
                .forEach { (what, yes) -> Journal.note { "phone: $what ${if (yes) "allowed" else "REFUSED"} from now on" } }
        }
        lastAllowed = now
    }

    // A call is followed step by step: what the phone does then, and whether it lets the app run at all.
    private val followed = mutableSetOf<String>()
    private var tickElapsed = 0L
    private var tickUptime = 0L

    /** Watches the phone closely for as long as [reason] stands. */
    fun follow(reason: String, stands: Boolean) = handler.post {
        val idle = followed.isEmpty()
        if (stands) followed += reason else followed -= reason
        if (idle && followed.isNotEmpty()) {
            tickElapsed = SystemClock.elapsedRealtime()
            tickUptime = SystemClock.uptimeMillis()
            handler.postDelayed(tick, TICK_MS)
        } else if (followed.isEmpty()) {
            handler.removeCallbacks(tick)
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val elapsed = SystemClock.elapsedRealtime()
            val uptime = SystemClock.uptimeMillis()
            val stalled = elapsed - tickElapsed
            if (stalled > STALLED_MS) {
                val asleep = stalled - (uptime - tickUptime)
                Journal.note { "phone: the app was not left to run for ${seconds(stalled)}, of which the phone slept ${seconds(asleep)}" }
            }
            noteState()
            tickElapsed = elapsed
            tickUptime = uptime
            handler.postDelayed(this, TICK_MS)
        }
    }

    private object Settings : SharedPreferences.OnSharedPreferenceChangeListener {
        override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) =
            Journal.note { if (key == null) "setting: all cleared" else "setting: ${setting(key, prefs.all[key])}" }
    }

    private object Displays : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Journal.note { "phone: another display appeared" }
        override fun onDisplayRemoved(displayId: Int) = Journal.note { "phone: another display went away" }
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) noteState()
        }
    }

    private object Activities : Application.ActivityLifecycleCallbacks {
        private fun note(activity: Activity, event: String) {
            Journal.note { "${activity.javaClass.simpleName}: $event" }
            handler.post(::noteState)
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            val intent = activity.intent
            // The action alone: the rest may hold a number.
            val action = intent?.action?.substringAfterLast('.') ?: "no action"
            note(activity, "created for $action" + (if (savedInstanceState != null) ", rebuilt" else ""))
            TouchWatch.watch(activity.window, activity.javaClass.simpleName)
        }

        override fun onActivityStarted(activity: Activity) = note(activity, "started")
        override fun onActivityResumed(activity: Activity) {
            note(activity, "resumed")
            handler.post(::noteAllowed)
        }

        override fun onActivityPaused(activity: Activity) = note(activity, "paused")
        override fun onActivityStopped(activity: Activity) = note(activity, "stopped")
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = note(
            activity,
            when {
                activity.isChangingConfigurations -> "destroyed to be rebuilt"
                activity.isFinishing -> "destroyed, finished"
                else -> "destroyed by the phone"
            }
        )
    }

    private object Components : ComponentCallbacks2 {
        private var last: Configuration? = null

        override fun onConfigurationChanged(newConfig: Configuration) {
            val before = last
            last = Configuration(newConfig)
            if (before != null && before.diff(newConfig) == 0) return
            Journal.note { "phone: display settings now ${display(newConfig)}" }
        }

        override fun onTrimMemory(level: Int) = Journal.note { "phone: asks the app to free memory, level $level" }

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Journal.note { "phone: short of memory" }
    }

    private fun watchBroadcasts() {
        val filter = IntentFilter()
        listOf(
            Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT,
            Intent.ACTION_USER_UNLOCKED, Intent.ACTION_SHUTDOWN,
            Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED,
            Intent.ACTION_BATTERY_LOW, Intent.ACTION_BATTERY_OKAY, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_AIRPLANE_MODE_CHANGED, Intent.ACTION_HEADSET_PLUG,
            PowerManager.ACTION_POWER_SAVE_MODE_CHANGED, PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED,
            NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED, AudioManager.RINGER_MODE_CHANGED_ACTION,
            VOLUME_CHANGED
        ).forEach(filter::addAction)
        app.registerReceiver(Broadcasts, filter, null, handler)
    }

    private object Broadcasts : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // What these held before the app started watching, told as it registers.
            if (isInitialStickyBroadcast) return
            Journal.note {
                "phone: " + when (intent.action) {
                    Intent.ACTION_USER_PRESENT -> "unlocked by the user"
                    Intent.ACTION_AIRPLANE_MODE_CHANGED -> "airplane mode ${onOff(intent.getBooleanExtra("state", false))}"
                    Intent.ACTION_HEADSET_PLUG -> if (intent.getIntExtra("state", 0) == 1) "wired headset plugged in" else "wired headset unplugged"
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> "battery saver ${onOff(service<PowerManager>().isPowerSaveMode)}"
                    PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED -> "deep sleep (Doze) ${onOff(service<PowerManager>().isDeviceIdleMode)}"
                    NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED ->
                        "Do Not Disturb now ${doNotDisturb(service<NotificationManager>().currentInterruptionFilter)}"
                    AudioManager.RINGER_MODE_CHANGED_ACTION -> "ringer now ${ringer(service<AudioManager>().ringerMode)}"
                    VOLUME_CHANGED -> {
                        val stream = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                        "volume of ${stream(stream)} now ${intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)}"
                    }
                    else -> intent.action.orEmpty().substringAfterLast('.').lowercase(Locale.ROOT).replace('_', ' ')
                }
            }
            noteState()
        }
    }

    private fun watchSound() {
        val audio = service<AudioManager>()
        audio.registerAudioDeviceCallback(AudioDevices, handler)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        audio.addOnModeChangedListener(handler::post) { mode -> Journal.note { "audio: mode now ${audioMode(mode)}" } }
        audio.addOnCommunicationDeviceChangedListener(handler::post) { device ->
            Journal.note { "audio: voice now through ${device?.let(::audioDevice) ?: "nothing"}" }
        }
    }

    private fun watchNetwork() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) service<TelephonyManager>().registerTelephonyCallback(handler::post, Network)
        }.noted { "phone: watching the network" }
        // The listener is called on the thread it is made on.
        handler.post {
            runCatching {
                @Suppress("DEPRECATION")
                service<SubscriptionManager>().addOnSubscriptionsChangedListener(Sims)
            }.noted { "phone: watching the SIMs" }
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private object Network : TelephonyCallback(), TelephonyCallback.ServiceStateListener {
        private var last = -1

        override fun onServiceStateChanged(state: ServiceState) {
            if (state.state == last) return
            last = state.state
            Journal.note { "phone: mobile network ${serviceState(state.state)}" }
        }
    }

    private object Sims : SubscriptionManager.OnSubscriptionsChangedListener() {
        private var last = -1

        override fun onSubscriptionsChanged() {
            // The first callback can arrive before the user grants phone access.
            val count = try {
                service<SubscriptionManager>().activeSubscriptionInfoCount
            } catch (_: SecurityException) {
                return
            }
            if (count == last) return
            last = count
            Journal.note { "phone: $count SIMs in use" }
        }
    }

    private object AudioDevices : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(devices: Array<out AudioDeviceInfo>) = note("available", devices)
        override fun onAudioDevicesRemoved(devices: Array<out AudioDeviceInfo>) = note("gone", devices)

        private fun note(what: String, devices: Array<out AudioDeviceInfo>) {
            if (devices.isNotEmpty()) Journal.note { "audio: ${devices.map(::audioDevice).distinct().sorted().joinToString()} $what" }
        }
    }

    /** Why the app's process last ended, which the phone tells only the next one. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun noteEarlierEnds() {
        val seen = app.createDeviceProtectedStorageContext().getSharedPreferences("journal", Context.MODE_PRIVATE)
        val seenUntil = seen.getLong(SEEN_UNTIL, 0L)
        val ends = service<ActivityManager>().getHistoricalProcessExitReasons(null, 0, KEPT_ENDS)
            .filter { it.timestamp > seenUntil }.sortedBy { it.timestamp }
        ends.forEach { end ->
            Journal.note {
                "earlier: the process ${end.processName.substringAfter(':', "of the app")} ended on ${moment(end.timestamp)}: " +
                    "${exitReason(end.reason)}, importance ${importance(end.importance)}, ${end.description?.takeIf(String::isNotBlank)?.let(::plainWords) ?: "nothing more said"}"
            }
            if (end.reason == ApplicationExitInfo.REASON_ANR) mainThreadOf(end)?.let { stack -> Journal.note { "earlier: it was stuck at $stack" } }
        }
        ends.lastOrNull()?.let { seen.edit().putLong(SEEN_UNTIL, it.timestamp).apply() }
    }

    /** Where the main thread stood when the phone found the app stuck. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun mainThreadOf(end: ApplicationExitInfo): String? = try {
        end.traceInputStream?.bufferedReader()?.useLines { lines ->
            lines.dropWhile { !it.startsWith("\"main\"") }.takeWhile(String::isNotBlank)
                .map(String::trim).filter { it.startsWith("at ") }.map { it.removePrefix("at ") }
                .take(STUCK_FRAMES).joinToString(" < ")
        }
    } catch (e: IOException) {
        null
    }

    private const val SEEN_UNTIL = "seen_until"
    private const val KEPT_ENDS = 8
    private const val STUCK_FRAMES = 25
    private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
}
