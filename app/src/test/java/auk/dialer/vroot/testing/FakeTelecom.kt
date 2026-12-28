package auk.dialer.vroot.testing

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.Connection
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import auk.dialer.vroot.controller.CallRecorder
import auk.dialer.vroot.controller.CallService
import kotlinx.coroutines.flow.MutableStateFlow
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from
import java.lang.reflect.Proxy
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

/**
 * Stands in for Telecom: binds the app's call service, hands it calls, and notes in [asked] what the
 * app has done to them ("answerCall 1").
 */
class FakeTelecom {
    private val controller = Robolectric.buildService(CallService::class.java).create()
    val service: CallService = controller.get()
    val asked = mutableListOf<String>()
    private val adapterType = Class.forName("com.android.internal.telecom.IInCallAdapter")
    private val phone: Any
    private val adapter: Any
    private var lastId = 0

    init {
        val noted = Proxy.newProxyInstance(adapterType.classLoader, arrayOf(adapterType)) { proxy, method, args ->
            when (method.name) {
                "asBinder" -> Binder()
                "toString" -> "Telecom"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args[0]
                else -> { asked += (listOf(method.name) + args.orEmpty()).joinToString(" "); null }
            }
        }
        val binder = service.onBind(Intent())!!
        ReflectionHelpers.callInstanceMethod<Unit>(binder, "setInCallAdapter", from(adapterType, noted))
        idle()
        phone = ReflectionHelpers.getField(service, "mPhone")
        adapter = ReflectionHelpers.getField(phone, "mInCallAdapter")
    }

    /** A call as Telecom hands it over, from or to [number]. */
    fun call(
        number: String?,
        state: Int = Call.STATE_RINGING,
        incoming: Boolean = state == Call.STATE_RINGING,
        line: PhoneAccountHandle? = null,
        presentation: Int = if (number == null) TelecomManager.PRESENTATION_UNKNOWN else TelecomManager.PRESENTATION_ALLOWED,
        properties: Int = 0,
        displayName: String? = null,
        extras: Bundle = Bundle(),
    ): Call {
        val call = ReflectionHelpers.callConstructor(
            Call::class.java, from(phone.javaClass, phone), from(String::class.java, "${++lastId}"), from(adapter.javaClass, adapter),
            from(Int::class.javaPrimitiveType, state), from(String::class.java, app.packageName), from(Int::class.javaPrimitiveType, 36)
        )
        val details = CallDetailsBuilder.newBuilder()
            .setState(state)
            .setHandle(number?.let { Uri.fromParts("tel", it, null) })
            .setCallDirection(if (incoming) Call.Details.DIRECTION_INCOMING else Call.Details.DIRECTION_OUTGOING)
            .setAccountHandle(line)
            .setCallProperties(properties)
            .setExtras(extras)
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", presentation)
        ReflectionHelpers.setField(details, "mCallerDisplayName", displayName)
        shadowOf(call).setDetails(details)
        return call
    }

    /** Hands [call] to the app, with those it already has. */
    fun add(call: Call): Call {
        shadowOf(service).addCall(call)
        service.onCallAdded(call)
        idle()
        return call
    }

    fun rings(number: String?, line: PhoneAccountHandle? = null): Call = add(call(number, line = line))

    /** A call [number] is talking on. */
    fun talksTo(number: String, incoming: Boolean = false): Call =
        add(call(number, if (incoming) Call.STATE_RINGING else Call.STATE_DIALING)).also { move(it, Call.STATE_ACTIVE) }

    private fun change(call: Call, change: CallDetailsBuilder.() -> Unit) {
        val before = call.details
        val after = CallDetailsBuilder.newBuilder(before).apply(change).build()
        for (kept in listOf("mHandlePresentation", "mCallerDisplayName")) {
            ReflectionHelpers.setField(after, kept, ReflectionHelpers.getField(before, kept))
        }
        shadowOf(call).setDetails(after)
    }

    fun move(call: Call, state: Int, cause: DisconnectCause? = null) {
        change(call) {
            setState(state)
            if (state == Call.STATE_ACTIVE && call.details.connectTimeMillis == 0L) setConnectTimeMillis(System.currentTimeMillis())
            if (cause != null) setDisconnectCause(cause)
        }
        shadowOf(call).setState(state)
        shadowOf(call).triggerStateChanged(state)
        idle()
    }

    /** Ends [call] as Telecom does: over first, then taken away. */
    fun end(call: Call, cause: Int = DisconnectCause.REMOTE, description: String? = null) {
        move(call, Call.STATE_DISCONNECTED, DisconnectCause(cause, null, description, null))
        remove(call)
    }

    fun remove(call: Call) {
        shadowOf(service).removeCall(call)
        service.onCallRemoved(call)
        idle()
    }

    fun forward(call: Call, vararg from: String) {
        change(call) { setExtras(Bundle().apply { putStringArrayList(Connection.EXTRA_LAST_FORWARDED_NUMBER, arrayListOf(*from)) }) }
        shadowOf(call).triggerDetailsChanged(call.details)
    }

    fun networkEvent(call: Call, event: String, extras: Bundle) {
        for (record in ReflectionHelpers.getField<List<Any>>(call, "mCallbackRecords")) {
            ReflectionHelpers.callInstanceMethod<Call.Callback>(record, "getCallback").onConnectionEvent(call, event, extras)
        }
    }

    @Suppress("DEPRECATION")
    fun hear(route: Int, muted: Boolean = false, supported: Int = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER) {
        val state = CallAudioState(muted, route, supported)
        ReflectionHelpers.setField(phone, "mCallAudioState", state)
        service.onCallAudioStateChanged(state)
        idle()
    }

    /** What the notification of a call says, null without one. */
    val notification: Notification?
        get() {
            awaitPosts()
            return app.getSystemService(NotificationManager::class.java).activeNotifications
                .firstOrNull { it.notification.channelId == "call_channel_silent" }?.notification
        }

    // Drain already queued updates without advancing the clock or assuming how fast Android posts.
    private fun awaitPosts() {
        ReflectionHelpers.getStaticField<ExecutorService>(CallService::class.java, "notificationExecutor")
            .submit {}.get(5, TimeUnit.SECONDS)
    }

    fun press(action: String) {
        service.onStartCommand(Intent(action), 0, 0)
        idle()
    }

    fun idle() {
        shadowOf(android.os.Looper.getMainLooper()).idle()
        awaitPosts()
    }

    /** Leaves nothing of the calls to the next test: the service's state lives as long as the app does. */
    fun close() {
        service.calls.toList().forEach(::remove)
        controller.destroy()
        idle()
        for ((name, value) in mapOf("_callScreenLeft" to false, "_audioState" to null, "_preferredCall" to null, "_currentCallSession" to null)) {
            ReflectionHelpers.getStaticField<MutableStateFlow<Any?>>(CallService::class.java, name).value = value
        }
        CallService.isActivityVisible.value = false
        CallRecorder.stop()
        idle()
    }
}
