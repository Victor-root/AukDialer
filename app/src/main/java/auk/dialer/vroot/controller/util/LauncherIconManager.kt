package auk.dialer.vroot.controller.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.util.Log
import androidx.annotation.DrawableRes
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.fakecall.FakeCallLauncherShortcut
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

data class LauncherIcon(val color: Int, val suffix: String, @DrawableRes val preview: Int)

/**
 * Swaps the launcher icon by enabling one of the colour activity-alias entries
 * declared in the manifest and disabling the rest.
 */
class LauncherIconManager(
    private val context: Context,
    private val preferenceManager: PreferenceManager,
) {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /**
     * The colour the launcher is actually showing, asked of the package manager
     * rather than read from the preference.
     *
     * The preference records what was picked; only the enabled alias says what
     * is on screen. The two drift when a restored backup rewrites the
     * preference on an install whose aliases it cannot touch, and trusting the
     * preference then reports "nothing to do" while the old icon is still up.
     */
    fun currentColor(): Int = currentIcon()?.color ?: DEFAULT_COLOR

    /**
     * The call screen alias matching the launcher icon in use. Recents draws a task's icon from
     * the component it was started with, so the call's card then shows the same colour.
     */
    fun callScreenComponent(): ComponentName =
        ComponentName(context.packageName, "$COMPONENT_PACKAGE.controller.CallAlias_${currentIcon()?.suffix ?: DEFAULT_SUFFIX}")

    private fun currentIcon(): LauncherIcon? = enabledIcons(context.packageManager).firstOrNull()

    // The aliases in effect, from one query of the launcher entries: asking each alias in turn took a
    // binder call per colour, over a millisecond on the main thread as the interface settings opened.
    private fun enabledIcons(pm: PackageManager): List<LauncherIcon> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
        val enabled = pm.queryIntentActivities(launcher, 0).mapTo(HashSet()) { it.activityInfo.name }
        return SELECTABLE_ICONS.filter { aliasComponent(it.suffix).className in enabled }
    }

    fun isChangeNeeded(color: Int): Boolean = color != currentColor()

    fun apply(color: Int, onApplied: (Boolean) -> Unit) {
        scope.launch {
            val applied = runCatching { switchIcon(color) }
                .onFailure { Log.w("LauncherIconManager", "Could not change launcher icon", it) }
                .isSuccess
            // Let the launcher refresh before the caller closes the task rooted at the old alias.
            if (applied) delay(SETTLE_MS)
            withContext(Dispatchers.Main) { onApplied(applied) }
        }
    }

    /** Restores the alias after a backup restore, which only restores the preference. */
    fun applySavedColor() {
        val saved = preferenceManager.getInt(PreferenceManager.KEY_APP_ICON_COLOR, 0)
        if (saved != 0) switchIcon(saved)
    }

    @Synchronized
    private fun switchIcon(color: Int) {
        val target = SELECTABLE_ICONS.firstOrNull { it.color == color }
            ?: ICONS.first { it.color == nearestColor(color) }
        val pm = context.packageManager
        val active = enabledIcons(pm)
        if (active != listOf(target)) {
            val fakeCallShortcut = FakeCallLauncherShortcut.isOn(context)
            val others = active.filter { it != target }
            val flags = PackageManager.DONT_KILL_APP or PackageManager.SYNCHRONOUS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val settings = others.map {
                    PackageManager.ComponentEnabledSetting(
                        aliasComponent(it.suffix), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, flags
                    )
                } + PackageManager.ComponentEnabledSetting(
                    aliasComponent(target.suffix), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, flags
                )
                pm.setComponentEnabledSettings(settings)
            } else {
                // Android 12 has no batch API. Disable the old alias first to avoid duplicates.
                try {
                    others.forEach {
                        pm.setComponentEnabledSetting(
                            aliasComponent(it.suffix), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, flags
                        )
                    }
                    pm.setComponentEnabledSetting(
                        aliasComponent(target.suffix), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, flags
                    )
                } catch (error: RuntimeException) {
                    if (target !in active) {
                        val previous = active.firstOrNull() ?: ICONS.first()
                        pm.setComponentEnabledSetting(
                            aliasComponent(previous.suffix), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, flags
                        )
                    }
                    throw error
                }
            }
            // It goes with the entry it was tied to.
            if (fakeCallShortcut) FakeCallLauncherShortcut.set(context, true)
        }
        preferenceManager.setInt(PreferenceManager.KEY_APP_ICON_COLOR, target.color)
    }

    private fun aliasComponent(suffix: String) =
        ComponentName(context.packageName, "$COMPONENT_PACKAGE.LauncherAlias_$suffix")

    companion object {
        /**
         * Alias class names are relative to the app's namespace, which does not
         * follow the application id. Building the component name from
         * context.packageName would point at a class that does not exist and
         * the enable call would silently do nothing.
         */
        private const val COMPONENT_PACKAGE = "auk.dialer.vroot"

        /** The one alias the manifest ships enabled. */
        private const val DEFAULT_SUFFIX = "Violet"

        /** Time for the launcher to finish drawing behind the still-visible app. */
        private const val SETTLE_MS = 300L

        val ICONS: List<LauncherIcon> = listOf(
            LauncherIcon(0xFF7B2DDC.toInt(), "Violet", R.mipmap.ic_launcher_alias_violet),
            LauncherIcon(0xFFD32F2F.toInt(), "Red", R.mipmap.ic_launcher_alias_red),
            LauncherIcon(0xFFE91E63.toInt(), "Pink", R.mipmap.ic_launcher_alias_pink),
            LauncherIcon(0xFF9C27B0.toInt(), "Purple", R.mipmap.ic_launcher_alias_purple),
            LauncherIcon(0xFF673AB7.toInt(), "DeepPurple", R.mipmap.ic_launcher_alias_deep_purple),
            LauncherIcon(0xFF3F51B5.toInt(), "Indigo", R.mipmap.ic_launcher_alias_indigo),
            LauncherIcon(0xFF2196F3.toInt(), "Blue", R.mipmap.ic_launcher_alias_blue),
            LauncherIcon(0xFF03A9F4.toInt(), "LightBlue", R.mipmap.ic_launcher_alias_light_blue),
            LauncherIcon(0xFF00BCD4.toInt(), "Cyan", R.mipmap.ic_launcher_alias_cyan),
            LauncherIcon(0xFF009688.toInt(), "Teal", R.mipmap.ic_launcher_alias_teal),
            LauncherIcon(0xFF4CAF50.toInt(), "Green", R.mipmap.ic_launcher_alias_green),
            LauncherIcon(0xFF8BC34A.toInt(), "LightGreen", R.mipmap.ic_launcher_alias_light_green),
            LauncherIcon(0xFFCDDC39.toInt(), "Lime", R.mipmap.ic_launcher_alias_lime),
            LauncherIcon(0xFFE6C400.toInt(), "Yellow", R.mipmap.ic_launcher_alias_yellow),
            LauncherIcon(0xFFFFC107.toInt(), "Amber", R.mipmap.ic_launcher_alias_amber),
            LauncherIcon(0xFFFF9800.toInt(), "Orange", R.mipmap.ic_launcher_alias_orange),
            LauncherIcon(0xFFFF5722.toInt(), "DeepOrange", R.mipmap.ic_launcher_alias_deep_orange),
            LauncherIcon(0xFF795548.toInt(), "Brown", R.mipmap.ic_launcher_alias_brown),
            LauncherIcon(0xFF9E9E9E.toInt(), "Gray", R.mipmap.ic_launcher_alias_gray),
            LauncherIcon(0xFF607D8B.toInt(), "BlueGray", R.mipmap.ic_launcher_alias_blue_gray),
        )

        val SELECTABLE_ICONS = ICONS + listOf(
            LauncherIcon(0xFF000000.toInt(), "Black", R.mipmap.ic_launcher_alias_black),
            LauncherIcon(0xFFFFFFFF.toInt(), "White", R.mipmap.ic_launcher_alias_white),
            LauncherIcon(0xFFDADCE0.toInt(), "Monochrome", R.mipmap.ic_launcher_alias_monochrome),
        )

        val DEFAULT_COLOR: Int = ICONS.first { it.suffix == DEFAULT_SUFFIX }.color

        /** The available colour perceptually closest to [color]. */
        fun nearestColor(color: Int): Int {
            val target = FloatArray(3)
            Color.colorToHSV(color, target)
            return ICONS.minByOrNull { (candidate, _) ->
                val c = FloatArray(3)
                Color.colorToHSV(candidate, c)
                val hue = abs(c[0] - target[0])
                minOf(hue, 360f - hue) +
                    abs(c[1] - target[1]) * 100f +
                    abs(c[2] - target[2]) * 100f
            }?.color ?: DEFAULT_COLOR
        }
    }
}
