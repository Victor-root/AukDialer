package auk.dialer.vroot.controller

import android.os.Bundle
import android.telecom.TelecomManager
import auk.dialer.vroot.controller.util.PreferenceManager

/**
 * How the debug tools' simulated incoming call presents itself, set in Settings: who calls and how
 * the number shows, the SIM it seems to come on, whether it was forwarded, when it rings and when
 * the caller gives up, and a second call ringing while this one is answered. Travels to [DebugCallConnectionService] in the call's extras.
 */
data class DebugCallScenario(
    val number: String = "",
    /** One of TelecomManager's PRESENTATION_ values. */
    val presentation: Int = TelecomManager.PRESENTATION_ALLOWED,
    /** 0 for the test line alone, else SIM 1 or 2 as on a dual SIM phone. */
    val sim: Int = 0,
    val forwarding: Int = FORWARDING_NONE,
    val forwardedFrom: String = "",
    val delaySeconds: Int = 0,
    /** 0 for never: the call then lasts until it is answered and hung up. */
    val hangUpAfterSeconds: Int = 0,
    /** 0 for never, else how long after this call is answered a second one rings, on the same line. */
    val secondCallAfterSeconds: Int = 0,
    val secondCallNumber: String = ""
) {
    fun save(prefs: PreferenceManager) {
        prefs.setString(PreferenceManager.KEY_DEBUG_CALL_NUMBER, number)
        prefs.setInt(PreferenceManager.KEY_DEBUG_CALL_PRESENTATION, presentation)
        prefs.setInt(PreferenceManager.KEY_DEBUG_CALL_SIM, sim)
        prefs.setInt(PreferenceManager.KEY_DEBUG_CALL_FORWARDING, forwarding)
        prefs.setString(PreferenceManager.KEY_DEBUG_CALL_FORWARDED_FROM, forwardedFrom)
        prefs.setInt(PreferenceManager.KEY_DEBUG_CALL_DELAY, delaySeconds)
        prefs.setInt(PreferenceManager.KEY_DEBUG_CALL_HANG_UP, hangUpAfterSeconds)
        prefs.setInt(PreferenceManager.KEY_DEBUG_CALL_SECOND_AFTER, secondCallAfterSeconds)
        prefs.setString(PreferenceManager.KEY_DEBUG_CALL_SECOND_NUMBER, secondCallNumber)
    }

    fun toBundle(): Bundle = Bundle().apply {
        putInt(KEY_PRESENTATION, presentation)
        putInt(KEY_FORWARDING, forwarding)
        putString(KEY_FORWARDED_FROM, forwardedFrom)
        putInt(KEY_HANG_UP, hangUpAfterSeconds)
        putInt(KEY_SIM, sim)
        putInt(KEY_SECOND_AFTER, secondCallAfterSeconds)
        putString(KEY_SECOND_NUMBER, secondCallNumber)
    }

    companion object {
        const val FORWARDING_NONE = 0
        /** The network only says that the call was forwarded. */
        const val FORWARDING_NOTICE = 1
        /** The network gives the number it was forwarded from. */
        const val FORWARDING_FROM_NUMBER = 2

        private const val KEY_PRESENTATION = "auk.dialer.vroot.debug.PRESENTATION"
        private const val KEY_FORWARDING = "auk.dialer.vroot.debug.FORWARDING"
        private const val KEY_FORWARDED_FROM = "auk.dialer.vroot.debug.FORWARDED_FROM"
        private const val KEY_HANG_UP = "auk.dialer.vroot.debug.HANG_UP"
        private const val KEY_SIM = "auk.dialer.vroot.debug.SIM"
        private const val KEY_SECOND_AFTER = "auk.dialer.vroot.debug.SECOND_AFTER"
        private const val KEY_SECOND_NUMBER = "auk.dialer.vroot.debug.SECOND_NUMBER"

        fun load(prefs: PreferenceManager) = DebugCallScenario(
            number = prefs.getString(PreferenceManager.KEY_DEBUG_CALL_NUMBER, "") ?: "",
            presentation = prefs.getInt(PreferenceManager.KEY_DEBUG_CALL_PRESENTATION, TelecomManager.PRESENTATION_ALLOWED),
            sim = prefs.getInt(PreferenceManager.KEY_DEBUG_CALL_SIM, 0),
            forwarding = prefs.getInt(PreferenceManager.KEY_DEBUG_CALL_FORWARDING, FORWARDING_NONE),
            forwardedFrom = prefs.getString(PreferenceManager.KEY_DEBUG_CALL_FORWARDED_FROM, "") ?: "",
            delaySeconds = prefs.getInt(PreferenceManager.KEY_DEBUG_CALL_DELAY, 0),
            hangUpAfterSeconds = prefs.getInt(PreferenceManager.KEY_DEBUG_CALL_HANG_UP, 0),
            secondCallAfterSeconds = prefs.getInt(PreferenceManager.KEY_DEBUG_CALL_SECOND_AFTER, 0),
            secondCallNumber = prefs.getString(PreferenceManager.KEY_DEBUG_CALL_SECOND_NUMBER, "") ?: ""
        )

        /** The part of the scenario the call itself needs, back from its extras. */
        fun fromBundle(extras: Bundle?) = DebugCallScenario(
            presentation = extras?.getInt(KEY_PRESENTATION, TelecomManager.PRESENTATION_ALLOWED) ?: TelecomManager.PRESENTATION_ALLOWED,
            forwarding = extras?.getInt(KEY_FORWARDING, FORWARDING_NONE) ?: FORWARDING_NONE,
            forwardedFrom = extras?.getString(KEY_FORWARDED_FROM).orEmpty(),
            hangUpAfterSeconds = extras?.getInt(KEY_HANG_UP, 0) ?: 0,
            sim = extras?.getInt(KEY_SIM, 0) ?: 0,
            secondCallAfterSeconds = extras?.getInt(KEY_SECOND_AFTER, 0) ?: 0,
            secondCallNumber = extras?.getString(KEY_SECOND_NUMBER).orEmpty()
        )
    }
}
