package auk.dialer.vroot.controller

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import auk.dialer.vroot.BuildConfig

/**
 * Backs the debug-only "Simulate an incoming call" button (see [DebugCallSimulator]): a
 * self-managed Telecom line that never reaches a SIM or the real network. CallService still
 * receives it through onCallAdded exactly like a genuine call, so CallActivity/CallScreen need no
 * changes to show it. Declared in the manifest for every build, but Telecom never routes anything
 * to it unless [DebugCallSimulator] has registered its account, which it only does in debug builds.
 */
class DebugCallConnectionService : ConnectionService() {

    private fun d(message: String) {
        if (BuildConfig.DEBUG_TOOLS) Log.d(TAG, message)
        DebugCallTrace.add("line: $message")
    }

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ): Connection {
        d("onCreateIncomingConnection: address given=${request.address != null}")
        return createTestConnection(request).apply { setRinging() }
    }

    override fun onCreateIncomingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ) {
        super.onCreateIncomingConnectionFailed(connectionManagerPhoneAccount, request)
        d("onCreateIncomingConnectionFailed: account=$connectionManagerPhoneAccount")
    }

    override fun onCreateOutgoingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ): Connection {
        d("onCreateOutgoingConnection: address given=${request.address != null}")
        return createTestConnection(request).apply { setDialing() }
    }

    override fun onCreateOutgoingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ) {
        super.onCreateOutgoingConnectionFailed(connectionManagerPhoneAccount, request)
        d("onCreateOutgoingConnectionFailed: account=$connectionManagerPhoneAccount")
    }

    private fun createTestConnection(request: ConnectionRequest): Connection {
        val scenario = DebugCallScenario.fromBundle(request.extras)
        val handler = Handler(Looper.getMainLooper())
        return object : Connection() {
            override fun onStateChanged(state: Int) = d(stateToString(state))

            override fun onAnswer(videoState: Int) {
                d("connection.onAnswer")
                setActive()
                // A second call, to try call waiting: it rings on the same line, once.
                if (scenario.secondCallAfterSeconds > 0) {
                    handler.postDelayed({
                        DebugCallSimulator.simulateIncomingCall(
                            applicationContext,
                            DebugCallScenario(
                                number = scenario.secondCallNumber.ifBlank { DebugCallSimulator.SECOND_CALLER_NUMBER },
                                sim = scenario.sim
                            )
                        )
                    }, scenario.secondCallAfterSeconds * 1000L)
                }
            }

            override fun onReject(rejectReason: Int) {
                d("connection.onReject")
                end(DisconnectCause.REJECTED)
            }

            override fun onDisconnect() {
                d("connection.onDisconnect")
                end(DisconnectCause.LOCAL)
            }

            override fun onAbort() {
                d("connection.onAbort")
                end(DisconnectCause.CANCELED)
            }

            override fun onHold() {
                setOnHold()
            }

            override fun onUnhold() {
                setActive()
            }

            fun end(cause: Int) {
                handler.removeCallbacksAndMessages(null)
                setDisconnected(DisconnectCause(cause))
                destroy()
            }
        }.apply {
            setAddress(request.address, scenario.presentation)
            connectionCapabilities = Connection.CAPABILITY_HOLD or Connection.CAPABILITY_SUPPORT_HOLD or Connection.CAPABILITY_MUTE
            audioModeIsVoip = true
            if (scenario.forwarding == DebugCallScenario.FORWARDING_FROM_NUMBER) {
                putExtras(Bundle().apply {
                    putStringArrayList(
                        Connection.EXTRA_LAST_FORWARDED_NUMBER,
                        arrayListOf(scenario.forwardedFrom.ifBlank { FORWARDED_FROM_NUMBER })
                    )
                })
            }
            // As a network does it: the notice comes once the call rings.
            if (scenario.forwarding == DebugCallScenario.FORWARDING_NOTICE) {
                handler.postDelayed({
                    sendConnectionEvent(CallService.EVENT_SUPPLEMENTARY_SERVICE_NOTIFICATION, Bundle().apply {
                        putInt(CallService.EXTRA_NOTIFICATION_TYPE, CallService.NOTIFICATION_TYPE_INCOMING_CALL)
                        putInt(CallService.EXTRA_NOTIFICATION_CODE, CallService.NOTIFICATION_CODE_FORWARDED_CALL)
                    })
                }, FORWARDING_NOTICE_DELAY_MS)
            }
            if (scenario.hangUpAfterSeconds > 0) {
                handler.postDelayed({
                    d("caller hangs up")
                    // Not answered, the call is missed; answered, the other side ends it.
                    val cause = if (state == Connection.STATE_RINGING) DisconnectCause.MISSED else DisconnectCause.REMOTE
                    setDisconnected(DisconnectCause(cause))
                    destroy()
                }, scenario.hangUpAfterSeconds * 1000L)
            }
        }
    }

    private companion object {
        private const val TAG = "AukCallDebug"
        private const val FORWARDED_FROM_NUMBER = "0412345678"
        private const val FORWARDING_NOTICE_DELAY_MS = 1000L
    }
}
