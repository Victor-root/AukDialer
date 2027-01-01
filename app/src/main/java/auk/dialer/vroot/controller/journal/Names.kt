package auk.dialer.vroot.controller.journal

import android.app.ActivityManager.RunningAppProcessInfo
import android.app.ApplicationExitInfo
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import android.telephony.ServiceState
import android.provider.CallLog.Calls
import android.view.Display
import auk.dialer.vroot.controller.util.PreferenceManager
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Android's codes in words, so that a journal reads by itself. One unknown here keeps its number.

private val Moment = DateTimeFormatter.ofPattern("d MMMM HH:mm:ss.SSS", Locale.ENGLISH)

fun moment(at: Long): String = Moment.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

fun seconds(ms: Long): String = String.format(Locale.ROOT, "%.2f s", ms / 1000f)

fun onOff(on: Boolean) = if (on) "on" else "off"

fun displayState(state: Int?) = when (state) {
    Display.STATE_ON -> "on"
    Display.STATE_OFF -> "off"
    Display.STATE_DOZE, Display.STATE_DOZE_SUSPEND -> "always-on"
    else -> "in state $state"
}

/** How much the phone cares to keep the app running, from the screen in front to a process it may freeze. */
fun importance(importance: Int) = when (importance) {
    RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "foreground"
    RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "foreground service"
    RunningAppProcessInfo.IMPORTANCE_TOP_SLEEPING -> "in front, asleep"
    RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "visible"
    RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "perceptible"
    RunningAppProcessInfo.IMPORTANCE_SERVICE -> "service"
    RunningAppProcessInfo.IMPORTANCE_CACHED -> "cached (may be frozen)"
    else -> importance.toString()
}

/** How often the phone lets the app work in the background, by how much it is used. */
fun standby(bucket: Int) = when (bucket) {
    EXEMPTED -> "exempted"
    UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "active"
    UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "working set"
    UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "frequent"
    UsageStatsManager.STANDBY_BUCKET_RARE -> "rare"
    UsageStatsManager.STANDBY_BUCKET_RESTRICTED -> "RESTRICTED"
    else -> bucket.toString()
}

// Android's own number for an app its battery limits spare, hidden from apps.
private const val EXEMPTED = 5

fun audioMode(mode: Int) = when (mode) {
    AudioManager.MODE_NORMAL -> "normal"
    AudioManager.MODE_RINGTONE -> "ringing"
    AudioManager.MODE_IN_CALL -> "in call"
    AudioManager.MODE_IN_COMMUNICATION -> "in voice call"
    AudioManager.MODE_CALL_SCREENING -> "call screening"
    else -> mode.toString()
}

fun ringer(mode: Int) = when (mode) {
    AudioManager.RINGER_MODE_SILENT -> "silent"
    AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
    AudioManager.RINGER_MODE_NORMAL -> "sound"
    else -> mode.toString()
}

fun doNotDisturb(filter: Int) = when (filter) {
    NotificationManager.INTERRUPTION_FILTER_ALL -> "off"
    NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "on, priority only"
    NotificationManager.INTERRUPTION_FILTER_ALARMS -> "on, alarms only"
    NotificationManager.INTERRUPTION_FILTER_NONE -> "on, nothing gets through"
    else -> filter.toString()
}

fun stream(stream: Int) = when (stream) {
    AudioManager.STREAM_VOICE_CALL -> "calls"
    AudioManager.STREAM_SYSTEM -> "system sounds"
    AudioManager.STREAM_RING -> "ringing"
    AudioManager.STREAM_MUSIC -> "media"
    AudioManager.STREAM_ALARM -> "alarms"
    AudioManager.STREAM_NOTIFICATION -> "notifications"
    AudioManager.STREAM_DTMF -> "dialpad tones"
    AudioManager.STREAM_ACCESSIBILITY -> "accessibility"
    else -> "stream $stream"
}

/** The kind of [device], never its name, which often holds its owner's. */
fun audioDevice(device: AudioDeviceInfo) = when (device.type) {
    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "earpiece"
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "speaker (safe)"
    AudioDeviceInfo.TYPE_BUILTIN_MIC -> "microphone"
    AudioDeviceInfo.TYPE_TELEPHONY -> "telephony line"
    AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired headset"
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired headphones"
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth calls"
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth media"
    AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE headset"
    AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE speaker"
    AudioDeviceInfo.TYPE_HEARING_AID -> "hearing aid"
    AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
    AudioDeviceInfo.TYPE_USB_DEVICE -> "USB device"
    AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> "screen sharing"
    else -> "device of type ${device.type}"
}

fun exitReason(reason: Int) = when (reason) {
    ApplicationExitInfo.REASON_EXIT_SELF -> "it left by itself"
    ApplicationExitInfo.REASON_SIGNALED -> "killed by a signal"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "the phone was short of memory"
    ApplicationExitInfo.REASON_CRASH -> "it crashed"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "it crashed in native code"
    ApplicationExitInfo.REASON_ANR -> "it did not answer (ANR)"
    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "it could not start"
    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "a permission changed"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "it used too much"
    ApplicationExitInfo.REASON_USER_REQUESTED -> "the user or an update stopped it"
    ApplicationExitInfo.REASON_USER_STOPPED -> "the user's session stopped"
    ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "something it depends on died"
    ApplicationExitInfo.REASON_OTHER -> "the phone ended it"
    else -> "reason $reason"
}

/** What of [configuration] shapes the screens. */
fun display(configuration: Configuration) = buildString {
    append(configuration.screenWidthDp).append('x').append(configuration.screenHeightDp).append(" dp, ")
    append(if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) "landscape" else "portrait")
    append(", density ").append(configuration.densityDpi)
    append(", text x").append(configuration.fontScale)
    append(if (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) ", dark" else ", light")
    append(", language ").append(configuration.locales[0].toLanguageTag())
}

fun serviceState(state: Int?) = when (state) {
    ServiceState.STATE_IN_SERVICE -> "in service"
    ServiceState.STATE_OUT_OF_SERVICE -> "without service"
    ServiceState.STATE_EMERGENCY_ONLY -> "for emergency calls only"
    ServiceState.STATE_POWER_OFF -> "off"
    else -> "unknown"
}

fun callState(state: Int) = when (state) {
    Call.STATE_NEW -> "new"
    Call.STATE_DIALING -> "dialing"
    Call.STATE_RINGING -> "ringing"
    Call.STATE_HOLDING -> "on hold"
    Call.STATE_ACTIVE -> "active"
    Call.STATE_DISCONNECTED -> "disconnected"
    Call.STATE_SELECT_PHONE_ACCOUNT -> "waiting for a SIM"
    Call.STATE_CONNECTING -> "connecting"
    Call.STATE_DISCONNECTING -> "disconnecting"
    Call.STATE_PULLING_CALL -> "pulled from another device"
    Call.STATE_AUDIO_PROCESSING -> "screened"
    Call.STATE_SIMULATED_RINGING -> "ringing after screening"
    else -> "state $state"
}

fun direction(direction: Int) = when (direction) {
    Call.Details.DIRECTION_INCOMING -> "incoming"
    Call.Details.DIRECTION_OUTGOING -> "outgoing"
    else -> "of unknown direction"
}

fun presentation(presentation: Int) = when (presentation) {
    TelecomManager.PRESENTATION_ALLOWED -> "shown"
    TelecomManager.PRESENTATION_RESTRICTED -> "hidden"
    TelecomManager.PRESENTATION_UNKNOWN -> "unknown"
    TelecomManager.PRESENTATION_PAYPHONE -> "payphone"
    else -> presentation.toString()
}

/** What had Android block a call. */
fun blockReason(reason: Int) = when (reason) {
    Calls.BLOCK_REASON_NOT_BLOCKED -> "no reason given"
    Calls.BLOCK_REASON_CALL_SCREENING_SERVICE -> "a call filter app"
    Calls.BLOCK_REASON_DIRECT_TO_VOICEMAIL -> "the contact is set to go to voicemail"
    Calls.BLOCK_REASON_BLOCKED_NUMBER -> "the number is in the block list"
    Calls.BLOCK_REASON_UNKNOWN_NUMBER -> "unknown numbers are blocked"
    Calls.BLOCK_REASON_RESTRICTED_NUMBER -> "hidden numbers are blocked"
    Calls.BLOCK_REASON_PAY_PHONE -> "payphones are blocked"
    Calls.BLOCK_REASON_NOT_IN_CONTACTS -> "numbers that are no contact's are blocked"
    else -> reason.toString()
}

/** Why a call ended. The network's reason is its own code; its words, made for the user, are left out. */
fun ending(cause: DisconnectCause?): String {
    if (cause == null) return "no cause given"
    val kind = when (cause.code) {
        DisconnectCause.ERROR -> "error"
        DisconnectCause.LOCAL -> "hung up here"
        DisconnectCause.REMOTE -> "hung up at the other end"
        DisconnectCause.CANCELED -> "canceled"
        DisconnectCause.MISSED -> "missed"
        DisconnectCause.REJECTED -> "declined"
        DisconnectCause.BUSY -> "busy"
        DisconnectCause.RESTRICTED -> "restricted"
        DisconnectCause.OTHER -> "other"
        DisconnectCause.ANSWERED_ELSEWHERE -> "answered on another device"
        DisconnectCause.CALL_PULLED -> "pulled to another device"
        else -> "unknown"
    }
    val reason = cause.reason?.takeIf { it.isNotBlank() }?.let { ", network reason: ${plainWords(it)}" }.orEmpty()
    return "$kind$reason"
}

@Suppress("DEPRECATION")
fun routes(mask: Int): String = CallAudioState.audioRouteToString(mask).lowercase(Locale.ROOT)

fun tabName(tab: Int) = when (tab) {
    PreferenceManager.TAB_RECENTS -> "recents"
    PreferenceManager.TAB_CONTACTS -> "contacts"
    PreferenceManager.TAB_FAVORITES -> "favorites"
    PreferenceManager.TAB_VOICEMAIL -> "voicemail"
    PreferenceManager.TAB_RECORDINGS -> "recordings"
    else -> tab.toString()
}
