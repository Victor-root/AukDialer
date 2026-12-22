package auk.dialer.vroot.controller

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.PrivacyMask
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.controller.vvm.VvmNotifier

/**
 * Backs the debug-only "Simulate an incoming call" Settings button. Guarded by BuildConfig.DEBUG_TOOLS so
 * it never registers a test call line or reaches DebugCallConnectionService outside a debug build.
 */
object DebugCallSimulator {
    private const val TAG = "AukCallDebug"
    private const val TEST_NUMBER = "0600000000"
    const val SECOND_CALLER_NUMBER = "0611111111"

    fun simulateIncomingCall(context: Context, scenario: DebugCallScenario) {
        Log.d(TAG, "simulateIncomingCall: called, BuildConfig.DEBUG_TOOLS=${BuildConfig.DEBUG_TOOLS}")
        if (!BuildConfig.DEBUG_TOOLS) return

        val callerAddress = scenario.number.ifBlank { TEST_NUMBER }
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        val handle = PhoneAccountHandle(
            ComponentName(context, DebugCallConnectionService::class.java),
            SimBadges.debugLineId(scenario.sim)
        )

        try {
            val account = PhoneAccount.builder(handle, "Auk test line")
                .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
                .build()
            telecomManager.registerPhoneAccount(account)
            Log.d(TAG, "simulateIncomingCall: registerPhoneAccount succeeded for $handle")
        } catch (e: Exception) {
            Log.e(TAG, "simulateIncomingCall: registerPhoneAccount failed", e)
            return
        }

        val extras = Bundle().apply {
            putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, Uri.fromParts("tel", callerAddress, null))
            // Handed as they are to the line's onCreateIncomingConnection, in its request's extras.
            putAll(scenario.toBundle())
        }
        // A delay leaves time to lock the phone or leave the app, to see the call arrive there.
        Handler(Looper.getMainLooper()).postDelayed({
            if (CallService.allCalls.value.isEmpty()) DebugCallTrace.start(context, PreferenceManager(context), "Simulated call")
            try {
                telecomManager.addNewIncomingCall(handle, extras)
                Log.d(TAG, "simulateIncomingCall: addNewIncomingCall called")
            } catch (e: Exception) {
                Log.e(TAG, "simulateIncomingCall: addNewIncomingCall failed", e)
            }
        }, scenario.delaySeconds * 1000L)
    }

    /** One of each notification the app posts out of a call, to see how the phone shows them. */
    fun showNotifications(context: Context, prefs: PreferenceManager) {
        if (!BuildConfig.DEBUG_TOOLS) return
        val privacy = PrivacyMask.of(context, prefs)
        MissedCallNotifier.notify(context, TEST_NUMBER, privacy.number(TEST_NUMBER), photo = null, simLabel = null)
        BlockedCallNotifier.notify(context, SECOND_CALLER_NUMBER, TelecomManager.PRESENTATION_ALLOWED, privacy)
        VvmNotifier(context).notifyNewVoicemails(1)
    }
}
