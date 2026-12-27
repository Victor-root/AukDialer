package auk.dialer.vroot.controller.util

import android.content.Context
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import auk.dialer.vroot.controller.journal.Journal

/** The SIMs in use. Empty without the phone permission. */
fun activeSims(context: Context): List<SubscriptionInfo> {
    if (!checkPhonePermission(context)) return emptyList()
    return try {
        context.getSystemService(SubscriptionManager::class.java)?.activeSubscriptionInfoList.orEmpty()
    } catch (e: Exception) {
        Journal.failed(e) { "SIMs" }
        emptyList()
    }
}
