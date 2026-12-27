package auk.dialer.vroot.controller.util

import auk.dialer.vroot.controller.journal.Journal
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.Call
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.R
import auk.dialer.vroot.modal.data.CallLine
import auk.dialer.vroot.modal.data.SimBadge

/**
 * The SIMs as Android's settings show them: slot number, colour and name, the name one the user
 * may replace in the app's settings. Only on a phone with more than one SIM: with a single one,
 * which SIM it was tells nothing.
 */
object SimBadges {

    private const val UNKNOWN_SIM_COLOR = 0xFF757575.toInt()

    // The debug tools' simulated call comes on a test line of its own, one per SIM it can pose as:
    // Telecom hands the call screen the line, where the call's own extras would not get through.
    private const val DEBUG_LINE_ID = "auk_debug_test_call"
    private val DebugSimColors = intArrayOf(0xFF4285F4.toInt(), 0xFFFBBC04.toInt())
    private val DebugSimNames = intArrayOf(R.string.settings_debug_call_sim_name_1, R.string.settings_debug_call_sim_name_2)

    /** The id of the debug test line, the one posing as [sim] when it is 1 or 2. */
    fun debugLineId(sim: Int): String = if (sim in 1..DebugSimColors.size) "${DEBUG_LINE_ID}_sim$sim" else DEBUG_LINE_ID

    private fun debugSim(context: Context, prefs: PreferenceManager, sim: Int): SimBadge =
        badge(prefs, debugLineId(sim), sim, DebugSimColors[sim - 1], context.getString(DebugSimNames[sim - 1]))

    private fun badge(prefs: PreferenceManager, key: String, number: Int, color: Int, systemName: String?) = SimBadge(
        key = key,
        number = number,
        color = color,
        systemName = systemName,
        name = prefs.getString(PreferenceManager.simNameKey(key), null)?.trim()?.takeIf { it.isNotEmpty() } ?: systemName
    )

    /** The phone's SIMs, each with its account ids: none with a single SIM. */
    private fun phoneSims(context: Context, prefs: PreferenceManager): List<Pair<SimBadge, List<String>>> = try {
        val subs = context.getSystemService(SubscriptionManager::class.java)
            ?.activeSubscriptionInfoList
            ?.takeIf { it.size > 1 }
            .orEmpty()
        subs.mapIndexed { index, sub ->
            val sim = badge(
                prefs = prefs,
                key = sub.subscriptionId.toString(),
                // An eSIM has no slot of its own: its place among the SIMs stands in.
                number = (sub.simSlotIndex.takeIf { it >= 0 } ?: index) + 1,
                color = sub.iconTint,
                systemName = sub.displayName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            )
            // A phone account carries the SIM's iccId on some devices, its subscription id on others.
            sim to listOfNotNull(sub.iccId?.takeIf { it.isNotBlank() }, sub.subscriptionId.toString())
        }
    } catch (e: Exception) {
        Journal.failed(e) { "SIMs" }
        emptyList()
    }

    /**
     * The SIMs whose name can be changed in the settings. A debug build on a phone with a single
     * SIM lists the simulated call's two test SIMs instead, so that the settings can be tried.
     */
    fun all(context: Context, prefs: PreferenceManager): List<SimBadge> {
        val sims = phoneSims(context, prefs).map { it.first }
        if (sims.isEmpty() && BuildConfig.DEBUG_TOOLS && !BuildConfig.TRIAL) {
            return (1..DebugSimColors.size).map { debugSim(context, prefs, it) }
        }
        return sims
    }

    /** Keyed by every account id each SIM can go by. Empty with a single SIM. */
    fun byAccountId(context: Context, prefs: PreferenceManager): Map<String, SimBadge> = buildMap {
        phoneSims(context, prefs).forEach { (sim, ids) -> ids.forEach { put(it, sim) } }
    }

    /**
     * The lines a call can go out on, by SIM number. A line that is no SIM Android lists, such as an
     * internet calling account, is numbered by its place instead, and so are the others with it.
     */
    fun callLines(context: Context, prefs: PreferenceManager): List<CallLine> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        return try {
            val telecom = context.getSystemService(TelecomManager::class.java)
            val accounts = telecom.callCapablePhoneAccounts
            val sims = phoneSims(context, prefs).map { it.first }
            val lines = accounts.mapNotNull { account ->
                val id = subscriptionIdOf(context, account)?.toString()
                sims.find { it.key == id }?.let { CallLine(account, it) }
            }
            if (lines.size == accounts.size) return lines.sortedBy { it.sim.number }
            accounts.mapIndexed { index, handle ->
                val account = telecom.getPhoneAccount(handle)
                CallLine(
                    handle,
                    badge(
                        prefs = prefs,
                        key = handle.id,
                        number = index + 1,
                        color = account?.highlightColor?.takeIf { it != PhoneAccount.NO_HIGHLIGHT_COLOR } ?: UNKNOWN_SIM_COLOR,
                        systemName = account?.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    )
                )
            }
        } catch (e: Exception) {
            Journal.failed(e) { "SIMs" }
            emptyList()
        }
    }

    /** The SIM a call came on or goes out on, null with a single SIM or when it cannot be told. */
    fun forCall(context: Context, prefs: PreferenceManager, details: Call.Details): SimBadge? {
        val accountId = details.accountHandle?.id ?: return null
        if (BuildConfig.DEBUG_TOOLS) {
            (1..DebugSimColors.size).firstOrNull { debugLineId(it) == accountId }
                ?.let { return debugSim(context, prefs, it) }
        }
        return byAccountId(context, prefs)[accountId]
    }

    /** Whether [sim] is one of the debug tools' test SIMs, not one in the phone. */
    fun isTestSim(sim: SimBadge): Boolean = sim.key.startsWith(DEBUG_LINE_ID)

    /** What to call [sim] in words: its name, else its slot number. */
    fun label(context: Context, sim: SimBadge): String =
        sim.name ?: context.getString(R.string.call_screen_sim_label, sim.number.toString())
}

/**
 * The SIM a phone account belongs to, as Android itself resolves it. Null when it is not a SIM's.
 *
 * [PhoneAccountHandle.getId] cannot tell: it holds the subscription id on some versions, and on
 * others the SIM's serial number with a trailing padding that SubscriptionInfo leaves out.
 */
fun subscriptionIdOf(context: Context, account: PhoneAccountHandle): Int? = try {
    context.getSystemService(TelephonyManager::class.java)
        ?.createForPhoneAccountHandle(account)
        // The subscription id, under the only name Android 10 gives it.
        ?.networkSpecifier
        ?.toIntOrNull()
} catch (e: Exception) {
    Journal.failed(e) { "SIMs" }
    null
}
