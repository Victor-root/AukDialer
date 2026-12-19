package auk.dialer.vroot.controller.util

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationStyleTest {
    @Test
    fun onlyAnAbsentStyleCanInheritFloating() {
        assertEquals(0, PreferenceManager.resolveTopBarStyle(null, false))
        assertEquals(1, PreferenceManager.resolveTopBarStyle(null, true))
        for (style in 0..2) {
            assertEquals(style, PreferenceManager.resolveTopBarStyle(style, true))
        }
        for (invalid in listOf(-1, 3, Int.MAX_VALUE)) {
            assertEquals(0, PreferenceManager.resolveTopBarStyle(invalid, true))
        }
    }
}
