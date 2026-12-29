package auk.dialer.vroot.controller

import android.content.Context
import android.os.SystemClock
import android.telecom.PhoneAccountHandle
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.makeCall
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Calls a busy number again, as many times as the settings say. Kept out of [CallService], which
 * Telecom lets go two seconds after the last call: most delays are longer than that.
 */
class BusyRedial(private val context: Context, private val prefs: PreferenceManager) {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var pending: Job? = null
    private var attempts = 0
    // The number being redialled: its new calls are attempts of the same series, not a fresh start.
    private var number: String? = null

    /** A call, whichever it is, takes the place of the one about to be placed. */
    fun onCallAdded(number: String) {
        pending?.cancel()
        if (number != this.number) reset()
    }

    fun reset() {
        pending?.cancel()
        attempts = 0
        number = null
    }

    fun onBusy(number: String, account: PhoneAccountHandle?) {
        if (number.isBlank() || !prefs.getBoolean(PreferenceManager.KEY_AUTO_REDIAL_BUSY, false)) return
        val most = prefs.getInt(PreferenceManager.KEY_REDIAL_ATTEMPTS, 3)
        if (attempts >= most) {
            // Series over: a later call to that number starts a new one.
            reset()
            return
        }
        attempts++
        this.number = number
        val delayMs = prefs.getInt(PreferenceManager.KEY_REDIAL_DELAY, 3000).toLong()
        Journal.note { "app: busy, redials in $delayMs ms, attempt $attempts of $most" }
        val due = SystemClock.elapsedRealtime() + delayMs
        pending = scope.launch {
            delay(delayMs)
            // Android can hold the app still in the background: nobody expects the call much later.
            if (SystemClock.elapsedRealtime() - due > LATEST_MS) {
                Journal.note { "app: too late to redial" }
                reset()
                return@launch
            }
            // Placed straight through Telecom, on the same SIM: an app in the background may not
            // start an activity.
            try {
                makeCall(context, number, account)
            } catch (e: Exception) {
                Journal.failed(e) { "app: redialing" }
            }
        }
    }

    private companion object {
        const val LATEST_MS = 5_000L
    }
}
