package auk.dialer.vroot.controller

import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.controller.util.isUnrestrictedInBackground

/**
 * Every way known to open the page where a phone lets an app run in the background, for a tester to try
 * on phones that keep that setting to themselves (ColorOS, MagicOS): makers document none of them, and
 * close some to other apps. Only in debug and test builds.
 */
object DebugBatteryPages {
    private const val TAG = "AukCallDebug"

    class Page(val name: String, val intent: Intent)

    fun all(context: Context): List<Page> {
        val pkg = context.packageName
        val app = Uri.fromParts("package", pkg, null)
        val label = context.applicationInfo.loadLabel(context.packageManager).toString()

        fun action(name: String, action: String, data: Uri? = null, extras: Intent.() -> Unit = {}) =
            Page(name, Intent(action, data).apply(extras))

        fun component(name: String, owner: String, activity: String, extras: Intent.() -> Unit = {}) =
            Page(name, Intent().setComponent(ComponentName(owner, activity)).apply(extras))

        val oplusApp: Intent.() -> Unit = {
            putExtra("title", label)
            putExtra("pkgName", pkg)
            putExtra("drainType", "APP")
        }
        val packageName: Intent.() -> Unit = { putExtra("package_name", pkg) }

        return listOf(
            action("Android: app battery usage", "android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL", app),
            action("Android: app battery settings", "android.settings.APP_BATTERY_SETTINGS", app),
            action("Android: app info, battery row", Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app) {
                putExtra(":settings:fragment_args_key", "battery")
                putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", "battery") })
            },
            action("Android: app info", Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app),
            action("Android: battery optimization list", Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            action("Android: battery", Intent.ACTION_POWER_USAGE_SUMMARY),
            component("ColorOS: app power control", "com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerControlActivity", oplusApp),
            action("ColorOS: power_control", "oplus.intent.action.power_control", extras = oplusApp),
            action("ColorOS: APP_BATTERY_DETAIL", "oplus.intent.action.APP_BATTERY_DETAIL", extras = packageName),
            component("ColorOS: app power manager", "com.oplus.battery", "com.oplus.battery.ui.app_manage.AppPowerManagerActivity", packageName),
            component("ColorOS: power usage", "com.oplus.battery", "com.oplus.powermanager.fuelgaurd.ui.PowerUsageModelActivity", oplusApp),
            action("ColorOS: GAJump", "com.oplus.action.GAJumpActivity", extras = oplusApp),
            action("ColorOS: battery", "com.oplus.action.powermanager"),
            component("ColorOS: auto launch", "com.oplus.battery", "com.oplus.startupapp.view.StartupAppListActivity"),
            component("ColorOS: phone manager", "com.coloros.phonemanager", "com.coloros.phonemanager.feature.battery.PerAppBatteryPowerActivity", packageName),
            action("Old ColorOS: APP_POWER_MANAGER", "com.coloros.powermanager.action.APP_POWER_MANAGER", extras = packageName),
            component("Old ColorOS: battery app", "com.coloros.battery", "com.coloros.powermanager.fuelgaue.PowerControlActivity", oplusApp),
            component("Old ColorOS: app power control", "com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerControlActivity", oplusApp),
            component("Old ColorOS: power usage", "com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity"),
            component("Old ColorOS: consumption", "com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerConsumptionActivity", packageName),
            component("Old ColorOS: auto launch", "com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            component("Old ColorOS: auto launch, other", "com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            component("Honor: app launch", "com.hihonor.systemmanager", "com.hihonor.systemmanager.appcontrol.activity.StartupAppControlActivity"),
            component("Honor: app launch, older", "com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        )
    }

    /** Opens [page], and says whether the phone took it, let it down or knows nothing of it. */
    fun open(context: Context, page: Page): String = try {
        context.startActivity(page.intent)
        "opened"
    } catch (_: ActivityNotFoundException) {
        "unknown here"
    } catch (e: SecurityException) {
        if (BuildConfig.DEBUG_TOOLS) Log.d(TAG, "battery page refused", e)
        "refused"
    }

    /** What the app can read of the choice made on those pages. */
    fun state(context: Context): String =
        "unrestricted=${isUnrestrictedInBackground(context)} " +
            "restricted=${context.getSystemService(ActivityManager::class.java).isBackgroundRestricted} " +
            "bucket=${context.getSystemService(UsageStatsManager::class.java).appStandbyBucket}"

    fun device(): String =
        "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${Build.DISPLAY}\n" +
            "AukDialer ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
}
