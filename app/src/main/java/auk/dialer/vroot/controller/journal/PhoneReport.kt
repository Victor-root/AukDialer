package auk.dialer.vroot.controller.journal

import android.annotation.SuppressLint
import auk.dialer.vroot.controller.RecordingStorage
import auk.dialer.vroot.controller.util.currentState
import auk.dialer.vroot.controller.util.simPlaces
import auk.dialer.vroot.controller.util.mayBeExact
import android.Manifest
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.UserManager
import android.os.Vibrator
import android.provider.CallLog.Calls
import android.provider.Settings
import android.telecom.Call
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.controller.CallRecorder
import auk.dialer.vroot.controller.CallService
import auk.dialer.vroot.controller.ShizukuBridge
import auk.dialer.vroot.controller.fakecall.VolumeButtonsService
import auk.dialer.vroot.controller.util.AukHaptics
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.isAirplaneModeOn
import auk.dialer.vroot.controller.util.isAlreadyDefaultDialer
import auk.dialer.vroot.controller.util.isUnrestrictedInBackground
import auk.dialer.vroot.controller.util.vibrator
import org.koin.core.context.GlobalContext

/** The phone and the app as they stand when the journal is copied: what it lets the app do, and how the app is set. */
internal object PhoneReport {
    private val Permissions = listOf(
        Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALL_LOG,
        Manifest.permission.WRITE_CALL_LOG, Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.RECORD_AUDIO, Manifest.permission.SEND_SMS
    ) + (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf(Manifest.permission.BLUETOOTH_CONNECT) else emptyList()) +
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()) +
        RecordingStorage.sharedAccessPermission

    private val ChannelNumber = Regex("_-?[0-9a-f]{4,8}(?=_|$)")

    fun build(context: Context): String = buildString {
        // Each part by itself: a phone that refuses one still gives the others.
        fun part(name: String, content: () -> String) {
            append(name).append(": ").append(runCatching(content).getOrElse { "not told, ${describe(it)}" }).append('\n')
        }
        part("copied") { moment(System.currentTimeMillis()) }
        part("app") { "${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), installed ${installed(context)}" }
        part("phone") { "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), ${Build.DISPLAY}, security ${Build.VERSION.SECURITY_PATCH}" }
        part("display") { display(context.resources.configuration) }
        part("allowed") { allowed(context) }
        part("permissions") { permissions(context) }
        part("battery") { battery(context) }
        part("sound") { sound(context) }
        part("vibration") { vibration(context) }
        part("sensors") { sensors(context) }
        part("sims") { sims(context) }
        part("calls") { calls() }
        part("blocked lately") { blockedLately(context) }
        part("recording") { "Shizuku ${ShizukuBridge.status.value}, recording ${CallRecorder.isRecording.value}" }
        part("settings changed from the start") {
            GlobalContext.get().get<PreferenceManager>().all().toSortedMap().map { (key, value) -> setting(key, value) }.distinct().joinToString(" ")
        }
    }

    private inline fun <reified T : Any> Context.service(): T = getSystemService(T::class.java)

    private fun installed(context: Context): String {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return "${moment(info.firstInstallTime)}, updated ${moment(info.lastUpdateTime)}"
    }

    private fun allowed(context: Context): String =
        rights(context).entries.joinToString { (what, yes) -> "$what ${if (yes) "yes" else "NO"}" } +
            blockedChannels(context.service<NotificationManager>())

    /** What the user or the phone may give the app and take back, by name. */
    fun allowedAndPermissions(context: Context): Map<String, Boolean> =
        rights(context) + Permissions.associate { it.substringAfterLast('.') to isGiven(context, it) }

    private fun rights(context: Context): Map<String, Boolean> {
        val notifications = context.service<NotificationManager>()
        return mapOf(
            "default phone app" to isAlreadyDefaultDialer(context),
            "over other apps" to Settings.canDrawOverlays(context),
            "full screen calls" to
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || notifications.canUseFullScreenIntent()),
            "notifications" to notifications.areNotificationsEnabled(),
            "exact alarms" to context.service<AlarmManager>().mayBeExact(),
            "volume buttons service" to VolumeButtonsService.isOn(context),
            "unrestricted in the background" to isUnrestrictedInBackground(context),
            "lock code" to context.service<KeyguardManager>().isDeviceSecure,
            "unlocked since it started" to context.service<UserManager>().isUserUnlocked
        )
    }

    private fun isGiven(context: Context, permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun blockedChannels(notifications: NotificationManager): String =
        notifications.notificationChannels.filter { it.importance == NotificationManager.IMPORTANCE_NONE }
            // One of them is numbered after its ringtone.
            .joinToString("") { ", notifications of ${it.id.replace(ChannelNumber, "")} turned off" }

    private fun permissions(context: Context): String {
        val (given, refused) = Permissions.partition { isGiven(context, it) }
        fun names(list: List<String>) = list.joinToString { it.substringAfterLast('.') }.ifEmpty { "none" }
        return "given ${names(given)}; REFUSED ${names(refused)}"
    }

    private fun battery(context: Context): String {
        val power = context.service<PowerManager>()
        val battery = context.service<BatteryManager>()
        val activity = context.service<ActivityManager>()
        return "${battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} %" +
            (if (battery.isCharging) ", charging" else "") +
            ", restricted by the user ${yes(activity.isBackgroundRestricted)}" +
            ", standby ${standby(context.service<UsageStatsManager>().appStandbyBucket)}" +
            ", battery saver ${onOff(power.isPowerSaveMode)}"
    }

    private fun sound(context: Context): String {
        val audio = context.service<AudioManager>()
        val volumes = listOf(AudioManager.STREAM_RING, AudioManager.STREAM_VOICE_CALL, AudioManager.STREAM_MUSIC)
            .joinToString { "${stream(it)} ${audio.getStreamVolume(it)}/${audio.getStreamMaxVolume(it)}" }
        val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map(::audioDevice).distinct().joinToString()
        val voice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audio.availableCommunicationDevices.map(::audioDevice).distinct().joinToString()
        } else "not told"
        return "ringer ${ringer(audio.ringerMode)}, " +
            "Do Not Disturb ${doNotDisturb(context.service<NotificationManager>().currentInterruptionFilter)}, " +
            "volumes: $volumes, mode ${audioMode(audio.mode)}, outputs: $outputs, for calls: $voice"
    }

    private fun vibration(context: Context): String {
        val vibrator = context.vibrator
        fun yesOrNo(what: Int) = when (what) {
            Vibrator.VIBRATION_EFFECT_SUPPORT_YES -> "yes"
            Vibrator.VIBRATION_EFFECT_SUPPORT_NO -> "no"
            else -> "not told"
        }
        val effects = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            AukHaptics.Effect.entries.joinToString("") {
                ", ${it.name} effect ${yesOrNo(vibrator.areAllEffectsSupported(it.predefined))} primitive ${yes(vibrator.areAllPrimitivesSupported(it.primitive))}"
            }
        } else ", effects not told"
        return "vibrator ${yes(vibrator.hasVibrator())}, strength can be varied ${yes(vibrator.hasAmplitudeControl())}$effects"
    }

    private fun sensors(context: Context): String {
        val sensors = context.service<SensorManager>()
        val near = sensors.getSensorList(Sensor.TYPE_PROXIMITY) +
            listOfNotNull(sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY, true)).filter { it !in sensors.getSensorList(Sensor.TYPE_PROXIMITY) }
        val proximity = near.joinToString("; ") {
            "${it.name} (${it.vendor}), up to ${it.maximumRange}, ${if (it.isWakeUpSensor) "wakes the phone" else "does not wake the phone"}"
        }.ifEmpty { "none" }
        val screenOff = context.service<PowerManager>().isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)
        return "proximity: $proximity; screen off at the ear ${yes(screenOff)}; " +
            "accelerometer ${yes(sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null)}"
    }

    /** The SIMs by their place in the phone alone: neither their names, their numbers nor their networks. */
    // Refused phone access is told by build(). Without the location, Android only leaves the cell out of the service state.
    @SuppressLint("MissingPermission")
    private fun sims(context: Context): String {
        val telephony = context.service<TelephonyManager>()
        val sims = context.service<SubscriptionManager>().activeSubscriptionInfoList.orEmpty().joinToString { sim ->
            val line = telephony.createForSubscriptionId(sim.subscriptionId)
            val service = serviceState(line.serviceState?.state)
            "SIM ${sim.simSlotIndex + 1} ${if (sim.isEmbedded) "eSIM" else "card"}, $service, calls over network type ${line.voiceNetworkType}"
        }.ifEmpty { "none" }
        return "$sims; ${telephony.simPlaces} places, airplane mode ${onOff(isAirplaneModeOn(context))}"
    }

    private fun calls(): String =
        CallService.allCalls.value.joinToString { call: Call -> "${callName(call)} ${callState(call.currentState)}" }.ifEmpty { "none" }

    /** When and why, and the filter app that did it, never whose calls. */
    private fun blockedLately(context: Context): String = context.contentResolver.query(
        Calls.CONTENT_URI,
        arrayOf(Calls.DATE, Calls.BLOCK_REASON, Calls.CALL_SCREENING_APP_NAME),
        "${Calls.TYPE} = ?", arrayOf(Calls.BLOCKED_TYPE.toString()), "${Calls.DATE} DESC"
    )?.use { calls ->
        generateSequence { calls.takeIf { it.moveToNext() } }.take(BLOCKED_TOLD).joinToString("; ") {
            "${moment(it.getLong(0))} ${blockReason(it.getInt(1))}${it.getString(2)?.let { app -> " ($app)" }.orEmpty()}"
        }.ifEmpty { "none" }
    } ?: "not told"

    private const val BLOCKED_TOLD = 5

    private fun yes(yes: Boolean) = if (yes) "yes" else "no"
}
