package auk.dialer.vroot.controller.util

import auk.dialer.vroot.testing.AppRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NavigationStyleTest {
    @get:Rule val auk = AppRule()

    @Test
    fun anUnreleasedSwitchCannotChangeTheDefault() {
        val prefs = auk.get<PreferenceManager>()
        prefs.setBoolean("floating_top_bar", true)
        assertEquals(PreferenceManager.TOP_BAR_ATTACHED, prefs.topBarStyle())
        for (style in listOf(0, 1, 2, -1, 3, Int.MAX_VALUE)) {
            prefs.setInt(PreferenceManager.KEY_TOP_BAR_STYLE, style)
            assertEquals(if (style in 0..2) style else 0, prefs.topBarStyle())
        }
    }
}
