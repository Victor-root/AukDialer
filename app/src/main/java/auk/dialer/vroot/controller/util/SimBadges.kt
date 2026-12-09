package auk.dialer.vroot.controller.util

import android.content.Context
import android.telecom.Call
import android.telephony.SubscriptionManager
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.R
import auk.dialer.vroot.modal.data.SimBadge

/**
 * The SIMs as Android's settings show them: slot number, colour and name. Only on a phone with more than
 * one SIM: with a single one, which SIM it was tells nothing.
 */
object SimBadges {

    // The debug tools' simulated call comes on a test line of its own, one per SIM it can pose as:
    // Telecom hands the call screen the line, where the call's own extras would not get through.
    private const val DEBUG_LINE_ID = "auk_debug_test_call"
    private val DebugSimColors = intArrayOf(0xFF4285F4.toInt(), 0xFFFBBC04.toInt())
    private val DebugSimNames = intArrayOf(R.string.settings_debug_call_sim_name_1, R.string.settings_debug_call_sim_name_2)

    /** The id of the debug test line, the one posing as [sim] when it is 1 or 2. */
    fun debugLineId(sim: Int): String = if (sim in 1..DebugSimColors.size) "${DEBUG_LINE_ID}_sim$sim" else DEBUG_LINE_ID

    /**
     * Keyed by both ids a phone account can carry: the SIM's iccId on some devices, its
     * subscription id on others. Empty with a single SIM.
     */
    fun byAccountId(context: Context): Map<String, SimBadge> = try {
        val subs = context.getSystemService(SubscriptionManager::class.java)
            ?.activeSubscriptionInfoList
            ?.takeIf { it.size > 1 }
            .orEmpty()
        buildMap {
            subs.forEachIndexed { index, sub ->
                // An eSIM has no slot of its own: its place among the SIMs stands in.
                val sim = SimBadge(
                    number = (sub.simSlotIndex.takeIf { it >= 0 } ?: index) + 1,
                    color = sub.iconTint,
                    name = sub.displayName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                )
                sub.iccId?.takeIf { it.isNotBlank() }?.let { put(it, sim) }
                put(sub.subscriptionId.toString(), sim)
            }
        }
    } catch (_: Exception) {
        emptyMap()
    }

    /** The SIM a call came on or goes out on, null with a single SIM or when it cannot be told. */
    fun forCall(context: Context, details: Call.Details): SimBadge? {
        val accountId = details.accountHandle?.id ?: return null
        if (BuildConfig.DEBUG_TOOLS) {
            (1..DebugSimColors.size).firstOrNull { debugLineId(it) == accountId }
                ?.let { return SimBadge(it, DebugSimColors[it - 1], context.getString(DebugSimNames[it - 1])) }
        }
        return byAccountId(context)[accountId]
    }

    /** What to call [sim] in words: the name it was given, else its slot number. */
    fun label(context: Context, sim: SimBadge): String =
        sim.name ?: context.getString(R.string.call_screen_sim_label, sim.number.toString())
}
