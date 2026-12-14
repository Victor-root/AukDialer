package auk.dialer.vroot.view.components

import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingNavTest {
    @Test
    fun compactDockReservesAnOverflowTarget() {
        assertEquals(3, floatingNavVisibleTabCount(tabCount = 5, dockWidthDp = 224f, iconOnly = false))
    }

    @Test
    fun allTabsFitAtTheMinimumTouchWidth() {
        assertEquals(5, floatingNavVisibleTabCount(tabCount = 5, dockWidthDp = 240f, iconOnly = true))
    }

    @Test
    fun labelsHaveMoreRoomThanIcons() {
        assertEquals(3, floatingNavVisibleTabCount(tabCount = 5, dockWidthDp = 240f, iconOnly = false))
    }

    @Test
    fun narrowDockCanExposeEveryTabThroughOverflow() {
        assertEquals(0, floatingNavVisibleTabCount(tabCount = 5, dockWidthDp = 80f, iconOnly = false))
    }
}
