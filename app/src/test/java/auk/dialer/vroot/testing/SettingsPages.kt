package auk.dialer.vroot.testing

import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.screen.settings.SettingsPage
import org.koin.mp.KoinPlatform

/** Opens the app on [page] of its settings, the way a user goes there. */
fun ScreenRule.openSettings(page: SettingsPage = SettingsPage.Main) {
    open()
    if (KoinPlatform.getKoin().get<PreferenceManager>().getBoolean(PreferenceManager.KEY_SIDE_MENU, false)) tap(R.string.content_desc_open_menu)
    tap(R.string.settings_title)
    generateSequence(page) { it.parent }.toList().reversed().drop(1).forEach { tap(it.title) }
}
