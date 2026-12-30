package auk.dialer.vroot.view.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingNavTest {
    @Test
    fun theTabsShareTheRoomAlikeUntilTheyWouldBeTooNarrow() {
        assertEquals(64, tabSlot(256, 4, 56))
        assertEquals("then the bar scrolls", 56, tabSlot(256, 5, 56))
        assertEquals(256, tabSlot(256, 1, 56))
        assertEquals(256, tabSlot(256, 0, 56))
    }

    @Test
    fun theBarMovesNoFurtherThanItHasTo() {
        fun offset(from: Int, page: Int) = tabOffset(slot = 80, tabs = 4, viewport = 200, current = from, page = page, peek = 20)
        assertEquals("in sight already", 0, offset(0, 0))
        assertEquals("with some of the next one", 60, offset(0, 2))
        assertEquals("the last one has none after it", 120, offset(60, 3))
        assertEquals("on the way back, with some of the one before", 60, offset(120, 1))
        assertEquals(0, offset(60, 0))
        assertEquals("nowhere to go", 0, tabOffset(80, 4, 320, 0, 3, 20))
    }

    @Test
    fun everyTabShowsWholeWhateverTheRoom() {
        for (viewport in listOf(56, 96, 171, 260, 320)) {
            val slot = tabSlot(viewport, 5, 56)
            for (from in 0..(slot * 5 - viewport).coerceAtLeast(0) step 7) for (page in 0 until 5) {
                val offset = tabOffset(slot, 5, viewport, from, page, 40)
                assertTrue("$viewport, $page from $from", offset <= slot * page && slot * (page + 1) <= offset + viewport)
            }
        }
    }
}
