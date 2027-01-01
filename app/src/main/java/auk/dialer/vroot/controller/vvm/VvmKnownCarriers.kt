package auk.dialer.vroot.controller.vvm

import auk.dialer.vroot.controller.journal.Journal
import android.content.Context
import android.telephony.TelephonyManager

/**
 * Voicemail settings for carriers whose values are published, keyed by the
 * SIM's MCC and MNC.
 *
 * The database a phone normally answers this from is not part of Android and
 * ships with the vendor, so a device whose vendor left a carrier out reports no
 * voicemail service at all. A small table of the carriers that are documented
 * covers those devices, exactly as the AOSP dialer carries one of its own.
 *
 * Every entry must come from a source that can be cited. A destination number
 * costs a real SMS to a real recipient, so a guessed one is worse than none.
 */
object VvmKnownCarriers {

    data class Entry(
        val destinationNumber: String,
        val portNumber: Int,
        val cellularDataRequired: Boolean,
        val sslEnabled: Boolean,
        /** False for a server that offers STARTTLS without managing it. */
        val startTlsUsable: Boolean = true,
    )

    private val BY_MCC_MNC: Map<String, Entry> = buildMap {
        // Orange France, from AOSP's own table in
        // packages/services/Telephony/res/xml/vvm_config.xml.
        val orangeFrance = Entry("21101", 20481, cellularDataRequired = true, sslEnabled = false)
        put("20801", orangeFrance)
        put("20802", orangeFrance)

        // The three below come from the table of Android 10's own dialer, in
        // packages/apps/Dialer/java/com/android/voicemail/impl/res/xml/vvm_config.xml.
        val bouyguesTelecom = Entry("22344", 5499, cellularDataRequired = false, sslEnabled = false)
        put("20820", bouyguesTelecom)
        put("20821", bouyguesTelecom)
        put("20888", bouyguesTelecom)

        // Orange Belgium, asked by plain text SMS, hence no port.
        put("20610", Entry("8082", 0, cellularDataRequired = true, sslEnabled = false, startTlsUsable = false))

        // Telus Canada.
        put("302220", Entry("7723", 5499, cellularDataRequired = true, sslEnabled = false))

        // Free Mobile France, read off a device whose vendor database does
        // carry the entry, since no published table lists it. The same SIM in a
        // handset whose database omits it reports no voicemail service at all,
        // which is what this covers.
        put("20815", Entry("2051", 5499, cellularDataRequired = true, sslEnabled = true))
    }

    // Free Mobile gives its mailbox only to the clients it knows: one that reached it, in 2013,
    // asked as Free's own app, "STATUS:pv=13;ct=free.VVM.10;pt=5499;//VVM"
    // (talk.maemo.org/showthread.php?t=89093).
    //
    // Bouygues Telecom names itself "OMTP" to its own visual voicemail app (fr.bouyguestelecom.vvmandroid
    // 6.0.28, res/xml/service_setup.xml: client type OMTP, client prefix //VVM, destination 22344, for
    // the SIMs 208-20, 208-21 and 208-88).
    private val CLIENT_TYPE_BY_MCC_MNC: Map<String, String> = mapOf(
        "20815" to "free.VVM.10",
        "20820" to "OMTP",
        "20821" to "OMTP",
        "20888" to "OMTP",
    )

    fun lookup(context: Context, subscriptionId: Int): Entry? =
        BY_MCC_MNC[simOperator(context, subscriptionId)]

    /** The client type a carrier expects its requests to name, null for one that does not say. */
    fun clientType(context: Context, subscriptionId: Int): String? =
        CLIENT_TYPE_BY_MCC_MNC[simOperator(context, subscriptionId)]

    private fun simOperator(context: Context, subscriptionId: Int): String? {
        return try {
            context.getSystemService(TelephonyManager::class.java)
                ?.createForSubscriptionId(subscriptionId)
                ?.simOperator
                ?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Journal.failed(e) { "voicemail" }
            null
        }
    }
}
