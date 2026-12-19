package auk.dialer.vroot.view.components

import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingNavTest {
    @Test
    fun indicatorAndButtonAtExactPixelBoundaries() {
        for (count in 1..5) {
            for (button in listOf(0, 64)) {
                val icons = List(count) { 56 }
                val width = count * 56 + button
                fun fit(delta: Int) = floatingNavFit(width + delta, button, icons, 56).direct
                assertEquals((count - 2).coerceAtLeast(0), fit(-1))
                assertEquals(count, fit(0))
                assertEquals(count, fit(1))
            }
        }
    }

    @Test
    fun longestOrderedPrefixIncludesTheMeasuredChooser() {
        val needs = listOf(56, 64, 56, 76, 104)
        assertEquals(2, floatingNavFit(280, 64, needs, 56).direct)
        assertEquals(3, floatingNavFit(320, 64, needs, 56).direct)
        assertEquals(2, floatingNavFit(320, 64, needs, 65).direct)
        assertEquals(4, floatingNavFit(380, 0, needs, 56).direct)
        assertEquals(5, floatingNavFit(520, 0, needs, 120).direct)
    }

    @Test
    fun overflowUsesOriginalPagesAfterHidingAndReordering() {
        val tabs = listOf(4, 2, 0, 3).mapIndexed { page, id ->
            NavigationTab(id, "route$id", "tab$id", navigationTabIcon(id), page)
        }
        val fit = floatingNavFit(240, 64, listOf(56, 56, 60, 80), 56)
        assertEquals(listOf(4, 2), tabs.take(fit.direct).map { it.id })
        val overflow = tabs.mapNotNull(fit::overflowSelection)
        assertEquals(listOf(0, 3), overflow.map { it.id })
        assertEquals(listOf(2, 3), overflow.map { it.value })
        assertEquals(tabs, tabs.take(fit.direct) + overflow)
        assertEquals(null, fit.overflowSelection(null))
    }

    @Test
    fun aLongFirstLabelNeverPromotesLaterTabs() {
        val needs = listOf(130, 56, 56, 56)
        assertEquals(FloatingNavFit(0, 259, false), floatingNavFit(323, 64, needs, 56))
        assertEquals(FloatingNavFit(1, 130, false), floatingNavFit(324, 64, needs, 56))
        assertEquals(FloatingNavFit(0, 120, false), floatingNavFit(184, 64, needs, 120))
        assertEquals(FloatingNavFit(0, 183, true), floatingNavFit(183, 64, needs, 120))
        assertEquals(FloatingNavFit(0, 119, false), floatingNavFit(119, 0, needs, 120))
    }
}
