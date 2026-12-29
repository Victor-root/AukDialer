package auk.dialer.vroot.controller

import android.app.NotificationManager
import android.os.Looper
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.telecom
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The debug tools' own calls, from the scenario set to the line Telecom rings them on. */
@RunWith(RobolectricTestRunner::class)
class DebugCallsTest {
    @get:Rule val auk = AppRule()
    private val calls get() = shadowOf(telecom).allIncomingCalls

    @Before
    fun setUp() = auk.setUpPhone()

    private fun pass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))

    /** Has Telecom ring [scenario], and gives the line's end of the call. */
    private fun ring(scenario: DebugCallScenario): Connection {
        DebugCallSimulator.simulateIncomingCall(app, scenario)
        pass(scenario.delaySeconds.toLong())
        return connect(calls.last().phoneAccount) { line, request -> onCreateIncomingConnection(line, request) }
    }

    private fun connect(line: PhoneAccountHandle, create: DebugCallConnectionService.(PhoneAccountHandle, ConnectionRequest) -> Connection): Connection {
        val extras = calls.last().extras
        @Suppress("DEPRECATION")
        val request = ConnectionRequest(line, extras.getParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS), extras)
        return Robolectric.setupService(DebugCallConnectionService::class.java).create(line, request)
    }

    @Test
    fun aCallRingsFromTheNumberSetOnTheLineSet() {
        val call = ring(DebugCallScenario(number = "0476000001", sim = 2, presentation = TelecomManager.PRESENTATION_RESTRICTED))
        assertEquals(Connection.STATE_RINGING, call.state)
        assertEquals("tel:0476000001", call.address.toString())
        assertEquals("hidden, as set", TelecomManager.PRESENTATION_RESTRICTED, call.addressPresentation)
        assertEquals(SimBadges.debugLineId(2), calls.single().phoneAccount.id)
        assertEquals("one made up", "tel:0600000000", ring(DebugCallScenario()).address.toString())
        assertEquals(SimBadges.debugLineId(0), calls.last().phoneAccount.id)
    }

    @Test
    fun itRingsOnlyOnceTheDelayIsOver() {
        DebugCallSimulator.simulateIncomingCall(app, DebugCallScenario(delaySeconds = 10))
        pass(9)
        assertTrue(calls.isEmpty())
        pass(1)
        assertEquals(1, calls.size)
    }

    @Test
    fun itGoesTheWayAnyCallDoes() {
        val call = ring(DebugCallScenario())
        call.onAnswer()
        assertEquals(Connection.STATE_ACTIVE, call.state)
        call.onHold()
        assertEquals(Connection.STATE_HOLDING, call.state)
        call.onUnhold()
        assertEquals(Connection.STATE_ACTIVE, call.state)
        call.onDisconnect()
        assertEquals(DisconnectCause.LOCAL, call.disconnectCause.code)

        fun ended(end: Connection.() -> Unit) = ring(DebugCallScenario()).apply(end).run { state to disconnectCause.code }
        assertEquals(Connection.STATE_DISCONNECTED to DisconnectCause.REJECTED, ended { onReject() })
        assertEquals(Connection.STATE_DISCONNECTED to DisconnectCause.REJECTED, ended { onReject(android.telecom.Call.REJECT_REASON_DECLINED) })
        assertEquals(Connection.STATE_DISCONNECTED to DisconnectCause.CANCELED, ended { onAbort() })
    }

    @Test
    fun theCallerGivesUpWhenSet() {
        val missed = ring(DebugCallScenario(hangUpAfterSeconds = 20))
        pass(19)
        assertEquals(Connection.STATE_RINGING, missed.state)
        pass(1)
        assertEquals(DisconnectCause.MISSED, missed.disconnectCause.code)
        val answered = ring(DebugCallScenario(hangUpAfterSeconds = 20))
        answered.onAnswer()
        pass(20)
        assertEquals(DisconnectCause.REMOTE, answered.disconnectCause.code)
        val hungUp = ring(DebugCallScenario(hangUpAfterSeconds = 20))
        hungUp.onDisconnect()
        pass(20)
        assertEquals("already over", DisconnectCause.LOCAL, hungUp.disconnectCause.code)
        val patient = ring(DebugCallScenario())
        pass(600)
        assertEquals(Connection.STATE_RINGING, patient.state)
    }

    @Test
    fun aSecondCallRingsOnceTheFirstIsAnswered() {
        val first = ring(DebugCallScenario(sim = 1, secondCallAfterSeconds = 5, secondCallNumber = "0476000002"))
        pass(60)
        assertEquals("not answered yet", 1, calls.size)
        first.onAnswer()
        pass(5)
        assertEquals(2, calls.size)
        val second = connect(calls.last().phoneAccount) { line, request -> onCreateIncomingConnection(line, request) }
        assertEquals("tel:0476000002", second.address.toString())
        assertEquals("on the same line", calls.first().phoneAccount, calls.last().phoneAccount)
        second.onAnswer()
        pass(60)
        assertEquals("once only", 2, calls.size)
    }

    @Test
    fun aForwardedCallSaysFromWhere() {
        fun from(scenario: DebugCallScenario) = ring(scenario).extras?.getStringArrayList(Connection.EXTRA_LAST_FORWARDED_NUMBER)
        assertNull(from(DebugCallScenario()))
        assertNull(from(DebugCallScenario(forwarding = DebugCallScenario.FORWARDING_NOTICE)))
        assertEquals(listOf("0476000009"), from(DebugCallScenario(forwarding = DebugCallScenario.FORWARDING_FROM_NUMBER, forwardedFrom = "0476000009")))
        assertEquals("one is made up", 1, from(DebugCallScenario(forwarding = DebugCallScenario.FORWARDING_FROM_NUMBER))!!.size)
    }

    @Test
    fun aCallPlacedOnTheLineDials() {
        ring(DebugCallScenario())
        val call = connect(calls.last().phoneAccount) { line, request -> onCreateOutgoingConnection(line, request) }
        assertEquals(Connection.STATE_DIALING, call.state)
    }

    @Test
    fun theScenarioIsKeptWhole() {
        val scenario = DebugCallScenario("0476000001", TelecomManager.PRESENTATION_PAYPHONE, 2, DebugCallScenario.FORWARDING_FROM_NUMBER, "0476000009", 10, 20, 5, "0476000002")
        val prefs = auk.get<PreferenceManager>()
        assertEquals("nothing set yet", DebugCallScenario(), DebugCallScenario.load(prefs))
        scenario.save(prefs)
        assertEquals(scenario, DebugCallScenario.load(prefs))
        assertEquals("what the call itself needs of it", scenario.copy(number = "", delaySeconds = 0), DebugCallScenario.fromBundle(scenario.toBundle()))
        assertEquals(DebugCallScenario(), DebugCallScenario.fromBundle(null))
    }

    @Test
    fun oneOfEachNotificationIsShown() {
        DebugCallSimulator.showNotifications(app, auk.get())
        val shown = app.getSystemService(NotificationManager::class.java).activeNotifications.map { it.notification.channelId }
        assertEquals("$shown", 3, shown.distinct().size)
    }
}
