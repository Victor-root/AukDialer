package auk.dialer.vroot.controller.util

import android.content.Context
import android.provider.CallLog
import android.telecom.Call
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.fakecall.FakeCalls

/**
 * What to call a caller who left no number to show, null for one who did. [presentation] is the
 * call log's, or Telecom's, which uses the same values. Some phones log such a call with Android's
 * old placeholder numbers instead: "-1" unknown, "-2" withheld, "-3" payphone.
 */
fun hiddenCallerLabel(context: Context, number: String?, presentation: Int): String? = when {
    presentation == CallLog.Calls.PRESENTATION_RESTRICTED || number == "-2" ->
        context.getString(R.string.label_private_number)
    presentation == CallLog.Calls.PRESENTATION_PAYPHONE || number == "-3" ->
        context.getString(R.string.label_payphone)
    presentation != CallLog.Calls.PRESENTATION_ALLOWED || number.isNullOrBlank() || number == "-1" ->
        context.getString(R.string.label_unknown_number)
    else -> null
}

/**
 * What to call the caller of a call under way when no contact has their number: the name given to a
 * fake call's, else what stands for a number that does not show.
 */
fun callerLabel(context: Context, details: Call.Details): String? =
    details.callerDisplayName?.takeIf { it.isNotBlank() && FakeCalls.isFakeCall(context, details) }
        ?: hiddenCallerLabel(context, details)

/** [hiddenCallerLabel] for a call under way, from what Telecom says of its caller. */
fun hiddenCallerLabel(context: Context, details: Call.Details): String? =
    hiddenCallerLabel(context, details.handle?.schemeSpecificPart, details.handlePresentation)
