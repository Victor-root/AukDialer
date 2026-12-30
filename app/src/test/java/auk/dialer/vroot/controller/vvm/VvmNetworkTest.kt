package auk.dialer.vroot.controller.vvm

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TelephonyNetworkSpecifier
import auk.dialer.vroot.testing.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowConnectivityManager
import org.robolectric.shadows.ShadowNetwork

/** The phone's networks, mobile data coming up or not when it is asked for. */
@Implements(ConnectivityManager::class)
class FakeMobileData : ShadowConnectivityManager() {
    @Implementation
    override fun requestNetwork(request: NetworkRequest, callback: ConnectivityManager.NetworkCallback, timeoutMs: Int) {
        asked += request
        refusal?.let { throw it }
        super.requestNetwork(request, callback, timeoutMs)
        mobile?.let(callback::onAvailable) ?: callback.onUnavailable()
    }

    companion object {
        val asked = mutableListOf<NetworkRequest>()
        var mobile: Network? = null
        var refusal: RuntimeException? = null
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [FakeMobileData::class])
class VvmNetworkTest {
    private val networks = app.getSystemService(ConnectivityManager::class.java)
    private val wifi = ShadowNetwork.newInstance(7)
    private val routes = mutableListOf<VvmNetwork.Route>()

    @Before
    fun setUp() {
        FakeMobileData.asked.clear()
        FakeMobileData.refusal = null
        FakeMobileData.mobile = ShadowNetwork.newInstance(9)
        networks.bindProcessToNetwork(null)
    }

    private fun <T> onSim(capability: Int = NetworkCapabilities.NET_CAPABILITY_INTERNET, work: () -> T): T =
        VvmNetwork.onCellular(app, 3, capability, { routes += it }, work)

    @Test
    fun theMailboxIsReachedOverItsOwnSimAndTheRouteGivenBack() {
        networks.bindProcessToNetwork(wifi)
        assertEquals("done", onSim { assertEquals(FakeMobileData.mobile, networks.boundNetworkForProcess); "done" })
        assertEquals(listOf(VvmNetwork.Route.PINNED), routes)
        assertEquals("the app's other traffic goes on as before", wifi, networks.boundNetworkForProcess)
        assertTrue("the request is over", shadowOf(networks).networkCallbacks.isEmpty())
        val request = FakeMobileData.asked.single()
        assertTrue(request.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && request.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
        assertEquals(3, (request.networkSpecifier as TelephonyNetworkSpecifier).subscriptionId)
        onSim(NetworkCapabilities.NET_CAPABILITY_MMS) {}
        assertTrue(FakeMobileData.asked.last().hasCapability(NetworkCapabilities.NET_CAPABILITY_MMS))
    }

    @Test
    fun withoutMobileDataThePhonesOwnRouteIsTried() {
        FakeMobileData.mobile = null
        assertEquals("done", onSim { assertNull(networks.boundNetworkForProcess); "done" })
        assertEquals(listOf(VvmNetwork.Route.FELL_BACK), routes)
        assertTrue(shadowOf(networks).networkCallbacks.isEmpty())
    }

    @Test
    fun aPhoneThatRefusesTheRequestTriesItsOwnRouteToo() {
        FakeMobileData.refusal = SecurityException("no")
        assertEquals("done", onSim { "done" })
        assertEquals(listOf(VvmNetwork.Route.FELL_BACK), routes)
    }

    @Test
    fun onlyACarrierThatAsksForItIsReachedOverItsSim() {
        val config = VvmCarrierConfig(3, "Un", "vvm_type_omtp", "1", 1, "//VVM", sslEnabled = false, cellularDataRequired = false)
        assertEquals(1, VvmNetwork.forCarrier(app, config) { 1 })
        assertTrue(FakeMobileData.asked.isEmpty())
        assertEquals(2, VvmNetwork.forCarrier(app, config.copy(cellularDataRequired = true)) { 2 })
        assertEquals(1, FakeMobileData.asked.size)
    }

    @Test
    fun workThatFailsIsNotDoneTwice() {
        var done = 0
        runCatching { onSim { done++; error("failed") } }
        assertEquals(1, done)
    }
}
