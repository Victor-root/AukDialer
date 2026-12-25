package auk.dialer.vroot.controller.vvm

import android.os.Build
import auk.dialer.vroot.controller.journal.Journal
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TelephonyNetworkSpecifier
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Runs carrier mailbox traffic over a specific SIM's mobile data.
 *
 * Many voicemail servers sit inside the carrier network and are unreachable
 * from Wi-Fi, and on a dual-SIM phone the default data connection may belong to
 * the other line entirely. Where the carrier says so, the work has to be pinned
 * to a cellular network tied to that subscription.
 */
object VvmNetwork {

    private const val REQUEST_TIMEOUT_MS = 20_000
    private const val AWAIT_TIMEOUT_SECONDS = 25L

    /** Which network [onCellular] ended up running on, as opposed to asking for. */
    enum class Route {
        /** Pinned to the requested subscription, as intended. */
        PINNED,

        /** No such network came up in time, so the default route was used instead. */
        FELL_BACK,
    }

    /**
     * Runs [block] with process traffic pinned to [subscriptionId]'s mobile
     * data, restoring the previous routing afterwards. Falls back to running on
     * the default network if no such connection can be obtained, since an
     * attempt that might work beats refusing outright.
     *
     * [onRoute] reports which of the two actually happened. A carrier mailbox
     * that is only reachable from its own network fails in exactly the same way
     * whether it was unreachable or never reached for, and the two need telling
     * apart when reading a failure after the fact.
     *
     * Binding is process-wide, which is blunt: it is kept to the shortest
     * possible window and always undone in a finally.
     */
    fun <T> onCellular(
        context: Context,
        subscriptionId: Int,
        // Which of the SIM's mobile connections: its internet one unless told otherwise.
        capability: Int = NetworkCapabilities.NET_CAPABILITY_INTERNET,
        onRoute: (Route) -> Unit = {},
        block: () -> T,
    ): T {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
            ?: run {
                onRoute(Route.FELL_BACK)
                return block()
            }

        val holder = NetworkHolder()
        val callback = holder.callback
        return try {
            connectivityManager.requestNetwork(
                cellularRequest(subscriptionId, capability),
                callback,
                REQUEST_TIMEOUT_MS,
            )
            val network = holder.await()
            if (network == null) {
                Journal.note { "voicemail: no mobile network, goes through the phone's own route" }
                onRoute(Route.FELL_BACK)
                return block()
            }
            val previous = connectivityManager.boundNetworkForProcess
            connectivityManager.bindProcessToNetwork(network)
            try {
                onRoute(Route.PINNED)
                block()
            } finally {
                connectivityManager.bindProcessToNetwork(previous)
            }
        } catch (e: Exception) {
            Journal.failed(e) { "voicemail" }
            onRoute(Route.FELL_BACK)
            block()
        } finally {
            try {
                connectivityManager.unregisterNetworkCallback(callback)
            } catch (e: Exception) {
                Journal.failed(e) { "voicemail" }
            }
        }
    }

    /** Runs [block] on the carrier's own network when [config] demands one, on the default one otherwise. */
    fun <T> forCarrier(context: Context, config: VvmCarrierConfig, block: () -> T): T =
        if (config.cellularDataRequired) onCellular(context, config.subscriptionId, block = block) else block()

    private fun cellularRequest(subscriptionId: Int, capability: Int): NetworkRequest {
        return NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addCapability(capability)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setNetworkSpecifier(TelephonyNetworkSpecifier.Builder().setSubscriptionId(subscriptionId).build())
                } else {
                    @Suppress("DEPRECATION")
                    setNetworkSpecifier(subscriptionId.toString())
                }
            }
            .build()
    }

    private class NetworkHolder {
        private val latch = CountDownLatch(1)

        @Volatile
        private var network: Network? = null

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(available: Network) {
                network = available
                latch.countDown()
            }

            override fun onUnavailable() {
                latch.countDown()
            }
        }

        fun await(): Network? {
            latch.await(AWAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            return network
        }
    }
}
