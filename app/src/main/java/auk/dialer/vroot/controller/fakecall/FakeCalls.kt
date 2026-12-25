package auk.dialer.vroot.controller.fakecall

import auk.dialer.vroot.controller.journal.seconds
import auk.dialer.vroot.controller.journal.moment
import auk.dialer.vroot.controller.journal.Journal
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.telecom.Call
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.widget.Toast
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallService
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.isAlreadyDefaultDialer
import auk.dialer.vroot.controller.util.isUnrestrictedInBackground

/**
 * Fake incoming calls, to get out of a conversation or a place. The call comes in on a self-managed
 * Telecom line of the app's own ([FakeCallConnectionService]): the call screen, the ringing and the
 * audio routes are those of a real call, nothing reaches a SIM, and Telecom leaves such a line out of
 * the call log.
 */
class FakeCalls(private val context: Context, private val prefs: PreferenceManager) {

    val callerName: String get() = prefs.getString(PreferenceManager.KEY_FAKE_CALL_NAME, null).orEmpty()
    val callerNumber: String get() = prefs.getString(PreferenceManager.KEY_FAKE_CALL_NUMBER, null).orEmpty()
    val delaySeconds: Int get() = prefs.getInt(PreferenceManager.KEY_FAKE_CALL_DELAY, DEFAULT_DELAY_SECONDS)

    /** When the call that has not rung yet was to ring, in the clock's time, be it in the past. */
    val askedAt: Long? get() = prefs.getString(PreferenceManager.KEY_FAKE_CALL_AT, null)?.toLongOrNull()

    /** When the call waited for rings, in the clock's time, or null when none is. */
    val scheduledAt: Long? get() = askedAt?.takeIf { it > System.currentTimeMillis() }

    /** Has the call ring after the chosen delay, in place of one already waited for. */
    fun start() {
        Journal.note { "fake call: asked for, after $delaySeconds s" }
        if (!isAlreadyDefaultDialer(context)) {
            Journal.note { "fake call: refused, not the default phone app" }
            // Only the default phone app is handed calls to show.
            Toast.makeText(context, R.string.fake_call_needs_default, Toast.LENGTH_LONG).show()
            return
        }
        if (!isUnrestrictedInBackground(context)) {
            Journal.note { "fake call: refused, the phone may put the app to sleep" }
            // The phone could put the app to sleep before the call rings.
            Toast.makeText(context, R.string.fake_call_needs_background, Toast.LENGTH_LONG).show()
            return
        }
        cancel()
        if (delaySeconds <= 0) {
            ring()
            return
        }
        val at = System.currentTimeMillis() + delaySeconds * 1000L
        val alarms = context.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && !alarms.canScheduleExactAlarms()) {
            Journal.note { "fake call: exact alarms are not allowed, it may be late" }
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent())
        } else {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent())
        }
        setScheduledAt(at)
        Journal.note { "fake call: planned for ${moment(at)}" }
        Journal.follow(WAITED_FOR, true)
        FakeCallWaitService.start(context)
        acknowledge()
    }

    /** At the app's start: a call still waited for, or one that was and never rang, the phone having ended the app. */
    fun noteOneMissed() {
        val at = askedAt ?: return
        val waiting = at > System.currentTimeMillis()
        Journal.note { "fake call: ${if (waiting) "still waited for, planned for" else "never rang, it was planned for"} ${moment(at)}" }
        Journal.follow(WAITED_FOR, waiting)
    }

    fun cancel() {
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent())
        if (askedAt != null) {
            Journal.note { "fake call: called off" }
            Journal.follow(WAITED_FOR, false)
        }
        setScheduledAt(null)
        FakeCallWaitService.stop()
    }

    /** Has the call ring now. Not over a call under way, which it would put on hold. */
    fun ring() {
        askedAt?.let { Journal.note { "fake call: its alarm came ${seconds(System.currentTimeMillis() - it)} late" } }
        Journal.follow(WAITED_FOR, false)
        setScheduledAt(null)
        if (isInCall()) Journal.note { "fake call: dropped, a call is under way" } else tellTelecom()
        FakeCallWaitService.stop()
    }

    private fun tellTelecom() {
        try {
            val telecom = context.getSystemService(TelecomManager::class.java)
            val line = PhoneAccountHandle(lineComponent(context), LINE_ID)
            telecom.registerPhoneAccount(
                PhoneAccount.builder(line, context.getString(R.string.fake_call_title))
                    .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
                    .build()
            )
            val extras = Bundle()
            callerNumber.takeIf { it.isNotBlank() }?.let {
                extras.putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, Uri.fromParts("tel", it, null))
            }
            telecom.addNewIncomingCall(line, extras)
            Journal.note { "fake call: Telecom told of it" }
        } catch (e: SecurityException) {
            Journal.failed(e) { "fake call" }
        }
    }

    private fun setScheduledAt(at: Long?) {
        prefs.setString(PreferenceManager.KEY_FAKE_CALL_AT, at?.toString())
        FakeCallTileService.refresh(context)
    }

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, FakeCallReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** A short pulse: the call may have been asked for with the phone in a pocket, and nothing shows. */
    private fun acknowledge() {
        val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
        val pulse = VibrationEffect.createOneShot(ACKNOWLEDGE_MS, VibrationEffect.DEFAULT_AMPLITUDE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(pulse, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK))
        } else {
            vibrator.vibrate(pulse)
        }
    }

    companion object {
        const val DEFAULT_DELAY_SECONDS = 10
        private const val WAITED_FOR = "fake call waited for"
        private const val LINE_ID = "auk_fake_call"
        private const val ACKNOWLEDGE_MS = 40L

        private fun lineComponent(context: Context) = ComponentName(context, FakeCallConnectionService::class.java)

        fun isFakeCall(context: Context, details: Call.Details): Boolean =
            details.accountHandle?.componentName == lineComponent(context)

        fun isInCall(): Boolean = CallService.allCalls.value.any { it.details.state != Call.STATE_DISCONNECTED }
    }
}
