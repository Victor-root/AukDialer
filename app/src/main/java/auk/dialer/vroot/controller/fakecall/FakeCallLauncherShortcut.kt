package auk.dialer.vroot.controller.fakecall

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import auk.dialer.vroot.R

/** The fake call among the shortcuts a long press on the app's launcher icon shows. */
object FakeCallLauncherShortcut {
    private const val ID = "fake_call"

    fun isOn(context: Context): Boolean = manager(context).dynamicShortcuts.any { it.id == ID }

    fun set(context: Context, on: Boolean) {
        if (!on) {
            manager(context).removeDynamicShortcuts(listOf(ID))
            return
        }
        // Tied to the launcher entry in use, which changes with the icon's colour.
        val launcherEntry = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component ?: return
        val shortcut = ShortcutInfo.Builder(context, ID)
            .setActivity(launcherEntry)
            .setShortLabel(context.getString(R.string.fake_call_title))
            .setIcon(Icon.createWithResource(context, R.mipmap.ic_shortcut_fake_call))
            .setIntent(Intent(Intent.ACTION_MAIN).setClass(context, FakeCallTriggerActivity::class.java))
            .build()
        manager(context).addDynamicShortcuts(listOf(shortcut))
    }

    private fun manager(context: Context) = context.getSystemService(ShortcutManager::class.java)
}
