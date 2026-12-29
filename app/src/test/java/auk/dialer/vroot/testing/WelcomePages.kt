package auk.dialer.vroot.testing

import android.provider.Settings
import androidx.annotation.StringRes
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager

/** A phone where the app has just been installed. */
fun AppRule.setUpFirstStart() {
    setUpPhone()
    getKoin().get<PreferenceManager>().run {
        setBoolean(PreferenceManager.KEY_ONBOARDING_SHOWN, false)
        setBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, false)
    }
    // The sample call screen never stops moving, but on a phone without animations.
    Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
}

/** Opens the welcome screen and goes on to its page titled [page]. */
fun ScreenRule.openWelcome(@StringRes page: Int) {
    open()
    while (!sees(page)) goOnInWelcome()
}

fun ScreenRule.goOnInWelcome() {
    tap(if (sees(R.string.onboarding_get_started)) R.string.onboarding_get_started else R.string.onboarding_next)
    restInWelcome()
}

/** Until the pages beside the one shown are made ready. */
fun ScreenRule.restInWelcome() = settle(seconds = 5)
