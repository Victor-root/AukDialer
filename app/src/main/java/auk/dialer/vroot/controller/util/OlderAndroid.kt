package auk.dialer.vroot.controller.util

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import android.telecom.Call
import android.telephony.TelephonyManager

// What Android 10 and 11 say or do in another way than the versions after them.

/** The state of this call, one of [Call]'s STATE constants. */
val Call.currentState: Int
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) details.state else {
        @Suppress("DEPRECATION")
        state
    }

/** Turns down this ringing call. */
fun Call.decline() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) reject(Call.REJECT_REASON_DECLINED) else reject(false, null)
}

val Context.vibrator: Vibrator
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        getSystemService(Vibrator::class.java)
    }

/** Whether alarms may ring on time: only Android 12 and 12L let the user refuse it. */
fun AlarmManager.mayBeExact(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S || Build.VERSION.SDK_INT > Build.VERSION_CODES.S_V2 || canScheduleExactAlarms()

/** How many SIMs the phone can use at once. */
val TelephonyManager.simPlaces: Int
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activeModemCount else {
        @Suppress("DEPRECATION")
        phoneCount
    }
