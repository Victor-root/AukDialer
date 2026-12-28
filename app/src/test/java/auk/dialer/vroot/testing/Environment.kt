package auk.dialer.vroot.testing

import android.app.Application
import android.app.role.RoleManager
import android.content.ComponentName
import android.os.SystemClock
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowApplication
import org.robolectric.shadows.ShadowSubscriptionManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** The app's context in the running test. */
val app: Application get() = ApplicationProvider.getApplicationContext()

val shadowApp: ShadowApplication get() = shadowOf(app)

fun grant(vararg permissions: String) = shadowApp.grantPermissions(*permissions)

/**
 * Robolectric starts Android's clock in 1970, while the app reads the machine's: brings the first to
 * the second, for what compares the two ("today", "yesterday").
 */
fun setAndroidClockToNow() {
    SystemClock.setCurrentTimeMillis(System.currentTimeMillis())
}

val telecom: TelecomManager get() = app.getSystemService(TelecomManager::class.java)

/** Puts a SIM in the phone: the line calls go out on, known by [id]. */
fun addSim(id: String, label: String = id): PhoneAccountHandle {
    val line = PhoneAccountHandle(ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService"), id)
    val account = PhoneAccount.builder(line, label)
        .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION)
        .build()
    ReflectionHelpers.callInstanceMethod<Unit>(account, "setIsEnabled", ClassParameter.from(Boolean::class.javaPrimitiveType, true))
    telecom.registerPhoneAccount(account)
    return line
}

/** Has Android know [line] as the one of the SIM [subscriptionId], itself made by [lineOf]. */
fun tieToSim(line: PhoneAccountHandle, subscriptionId: Int) {
    val telephony = app.getSystemService(TelephonyManager::class.java)
    shadowOf(telephony).setTelephonyManagerForHandle(line, telephony.createForSubscriptionId(subscriptionId))
}

fun setDefaultDialer(held: Boolean = true) {
    val roles = shadowOf(app.getSystemService(RoleManager::class.java))
    if (held) roles.addHeldRole(RoleManager.ROLE_DIALER) else roles.removeHeldRole(RoleManager.ROLE_DIALER)
}

/** Puts a SIM's subscription in the phone, as Android lists them. */
fun subscription(id: Int, slot: Int, name: String?, color: Int, iccId: String = "icc$id"): SubscriptionInfo =
    ShadowSubscriptionManager.SubscriptionInfoBuilder.newBuilder()
        .setId(id).setSimSlotIndex(slot).setDisplayName(name).setIconTint(color).setIccId(iccId).buildSubscriptionInfo()

fun setSubscriptions(vararg sims: SubscriptionInfo) =
    shadowOf(app.getSystemService(SubscriptionManager::class.java)).setActiveSubscriptionInfos(*sims)

/** The numbers the app has had called, as handed to Telecom, each with the SIM it asked for. */
val placedCalls: List<Pair<String, String?>>
    get() = shadowOf(telecom).allOutgoingCalls.map { it.address.toString() to it.extras.getParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, PhoneAccountHandle::class.java)?.id }
