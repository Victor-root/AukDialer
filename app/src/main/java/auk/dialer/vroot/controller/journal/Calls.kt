package auk.dialer.vroot.controller.journal

import auk.dialer.vroot.controller.util.currentState
import android.content.Context
import android.telecom.Call
import android.telecom.CallAudioState
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.controller.fakecall.FakeCalls
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.modal.data.Contact
import java.util.Locale
import java.util.WeakHashMap

private val numbers = WeakHashMap<Call, Int>()
private var lastNumber = 0

/** Tells the calls apart in the journal without saying whose they are: "call 1", "call 2", in the order they came. */
fun callName(call: Call): String = synchronized(numbers) { "call ${numbers.getOrPut(call) { ++lastNumber }}" }

/** What kind of call [call] is, without who is at the other end. */
fun callKind(context: Context, prefs: PreferenceManager, call: Call): String {
    val details = call.details
    val line = when {
        FakeCalls.isFakeCall(context, details) -> "fake call"
        details.accountHandle?.componentName?.packageName == BuildConfig.APPLICATION_ID -> "simulated call"
        details.hasProperty(Call.Details.PROPERTY_SELF_MANAGED) -> "call of another app"
        else -> SimBadges.forCall(context, prefs, details)?.let { "on SIM ${it.number}" } ?: "on the only SIM"
    }
    return "${direction(details.callDirection)}, ${callState(call.currentState)}, $line, " +
        "number ${presentation(details.handlePresentation)}${if (details.handle == null) " but missing" else ""}, " +
        named(Call.Details.capabilitiesToString(details.callCapabilities)) + ", " +
        named(Call.Details.propertiesToString(details.callProperties))
}

/** Android's "[Capabilities: CAPABILITY_HOLD CAPABILITY_MUTE]" as "capabilities: hold mute". */
private fun named(flags: String): String =
    flags.trim('[', ']').replace("CAPABILITY_", "").replace("PROPERTY_", "").lowercase(Locale.ROOT).trim().let { if (it.endsWith(":")) "$it none" else it }

/** What the address books hold about a caller. */
fun contactKind(contact: Contact?): String = when {
    contact == null -> "no contact"
    contact.id.startsWith("p") -> "a private contact"
    else -> "a contact"
}

/** Where a contact is kept: on the phone, or in an account by its kind alone (Google, Exchange...). */
fun accountKind(type: String?): String = if (type == null) "on the phone itself" else "in an account of $type"

/** Where a call is heard and may be, the Bluetooth devices by their kind: their names often hold their owner's. */
@Suppress("DEPRECATION")
fun audioState(state: CallAudioState?): String {
    if (state == null) return "no audio state"
    val bluetooth = try {
        state.supportedBluetoothDevices.map { device ->
            val kind = device.bluetoothClass?.deviceClass?.let { "class 0x" + it.toString(16) } ?: "class unknown"
            if (device == state.activeBluetoothDevice) "$kind in use" else kind
        }
    } catch (e: SecurityException) {
        listOf("kinds not allowed to be known")
    }
    return "on ${routes(state.route)}; possible: ${routes(state.supportedRouteMask)}; microphone ${if (state.isMuted) "MUTED" else "open"}" +
        if (bluetooth.isEmpty()) "" else "; Bluetooth: ${bluetooth.joinToString()}"
}
