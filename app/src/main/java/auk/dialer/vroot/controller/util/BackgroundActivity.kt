package auk.dialer.vroot.controller.util

import auk.dialer.vroot.controller.journal.Journal
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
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
    try {
        context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, appUri(context)))
    } catch (e: ActivityNotFoundException) {
        Journal.failed(e) { "battery page" }
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri(context)))
    }
}

/**
 * Whether the phone decides on a page of its own, closed to other apps (ColorOS, OxygenOS, realme UI):
 * Android's dialog leaves it unchanged there, yet has the app read as unrestricted.
 */
fun hasOplusBatteryPage(context: Context): Boolean = try {
    context.packageManager.getPackageInfo("com.oplus.battery", 0)
    true
} catch (e: PackageManager.NameNotFoundException) {
    Journal.failed(e) { "battery page" }
    false
}

/** Opens the app's page of the system settings, where the row that leads to that page blinks. */
fun openOplusBatteryRow(context: Context) {
    val row = Bundle().apply { putString(":settings:fragment_args_key", "battery") }
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri(context))
            .putExtras(row)
            .putExtra(":settings:show_fragment_args", row)
    )
}

private fun appUri(context: Context): Uri = Uri.fromParts("package", context.packageName, null)
