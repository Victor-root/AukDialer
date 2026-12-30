package auk.dialer.vroot.view.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingNavTest {
    @Test
    fun theTabsShareTheRoomTheyHave() {
        assertEquals(listOf(56, 56, 56), tabWidths(168, listOf(56, 56, 56)))
        assertEquals(listOf(134, 60, 68, 78), tabWidths(340, listOf(131, 57, 65, 75)).also { assertEquals(340, it.sum()) })
        assertEquals("one alone takes it all", listOf(95), tabWidths(95, listOf(56)))
        assertEquals(emptyList<Int>(), tabWidths(95, emptyList()))
    }

    @Test
    fun aLongNameWidensNoTabButItsOwn() {
        val needs = listOf(57, 64, 56, 76, 107)
        assertEquals(needs, tabWidths(280, needs))
        assertEquals("none wider than the bar", listOf(120, 56), tabWidths(120, listOf(200, 56)))
    }

    private val widths = listOf(80, 80, 80, 80)

    @Test
    fun theBarMovesNoFurtherThanItHasTo() {
        assertEquals("in sight already", 0, tabOffset(widths, 200, 0, 0, 20))
        assertEquals("with some of the next one", 60, tabOffset(widths, 200, 0, 2, 20))
        assertEquals("the last one has none after it", 120, tabOffset(widths, 200, 60, 3, 20))
        assertEquals("on the way back, with some of the one before", 60, tabOffset(widths, 200, 120, 1, 20))
        assertEquals(0, tabOffset(widths, 200, 60, 0, 20))
        assertEquals("nowhere to go", 0, tabOffset(widths, 320, 0, 3, 20))
    }

    @Test
    fun everyTabShowsWholeWhateverTheRoom() {
        for (viewport in listOf(56, 96, 171, 260, 320)) {
            val widths = tabWidths(viewport, listOf(180, 56, 56, 104, 70))
            for (from in 0..(widths.sum() - viewport).coerceAtLeast(0) step 7) for (page in widths.indices) {
                val start = widths.take(page).sum()
                val offset = tabOffset(widths, viewport, from, page, 40)
                assertTrue("$viewport, $page from $from", offset <= start && start + widths[page] <= offset + viewport)
            }
        }
    }
}
