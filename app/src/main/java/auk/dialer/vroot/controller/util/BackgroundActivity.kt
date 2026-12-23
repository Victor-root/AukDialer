package auk.dialer.vroot.controller.util

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Whether the system leaves the app alone in the background, battery usage set to unrestricted:
 * otherwise a call can find it asleep, on phones that save battery hard.
 */
fun isUnrestrictedInBackground(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

/** Asks for it in Android's own dialog, or on the app's page of the system settings where there is none. */
@SuppressLint("BatteryLife")
fun requestUnrestrictedInBackground(context: Context) {
    val app = Uri.fromParts("package", context.packageName, null)
    try {
        context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
    }
}
