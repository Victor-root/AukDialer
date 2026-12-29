package auk.dialer.vroot.view.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingNavTest {
    @Test
    fun iconsOnlyScrollBelowTheExactFit() {
        for (count in 2..5) {
            val needs = List(count) { 56 }
            val width = count * 56
            assertEquals(needs, tabWidths(width, needs, 56))
            assertEquals(width + 1, tabWidths(width + 1, needs, 56).sum())
            val overflow = tabWidths(width - 1, needs, 56)
            assertTrue(overflow.sum() > width - 1)
            assertTrue((width - 1) % overflow.first() > 0)
        }
    }

    @Test
    fun longAndShortLabelsCanShareTheAvailableSpace() {
        val needs = listOf(130, 56, 64, 80)
        assertEquals(needs, tabWidths(330, needs, 56))
        val widths = tabWidths(340, needs, 56)
        assertEquals(340, widths.sum())
        assertTrue(widths.zip(needs).all { (width, need) -> width >= need })
        assertEquals(listOf(95), tabWidths(95, listOf(130), 56))
    }

    @Test
    fun aLongWordKeepsItsMeasuredWidthWhenItFitsInTheViewport() {
        val needs = listOf(86, 94, 105, 144, 147)
        val widths = tabWidths(184, needs, 56)
        assertTrue(widths.zip(needs).all { (width, need) -> width >= need })
        assertTrue(widths.all { it <= 184 })
        assertEquals(widths.sum() - 184, tabOffset(widths, 184, 0, 4))
    }

    @Test
    fun evenOversizedLabelsLeaveTheNextTabInSight() {
        val widths = tabWidths(170, listOf(240, 320, 200), 56)
        assertTrue(widths.all { it in 56 until 170 })
    }

    @Test
    fun overflowShowsPartOfTheIconInsteadOfJustItsMargin() {
        for (viewport in listOf(112, 168, 170, 224, 280, 320)) {
            for (needs in listOf(List(5) { 56 }, listOf(320, 56, 64, 80, 56))) {
                if (needs.sum() <= viewport) continue
                val widths = tabWidths(viewport, needs, 56)
                if (needs.first() == viewport) {
                    assertEquals(viewport, widths.first())
                    assertEquals(widths[1], tabOffset(widths, viewport, 0, 1))
                    continue
                }
                val slot = widths.first()
                val visible = viewport % slot
                // A 24 dp icon centred in its slot must cross the edge.
                assertTrue(visible in (slot / 2 - 10)..(slot / 2 + 10))
            }
        }
    }

    @Test
    fun revealMovesOnlyAsFarAsTheHiddenEdge() {
        val widths = listOf(80, 80, 80, 80)
        assertEquals(0, tabOffset(widths, 200, 0, 1))
        assertEquals(40, tabOffset(widths, 200, 0, 2))
        assertEquals(120, tabOffset(widths, 200, 40, 3))
        assertEquals(80, tabOffset(widths, 200, 120, 1))
        assertEquals(0, tabOffset(widths, 200, 80, 0))
        assertEquals(0, tabOffset(widths, 320, 120, 3))
    }

    @Test
    fun everyTabCanBeShownInFullOnANarrowScreen() {
        for (viewport in listOf(56, 96, 171, 260, 320)) {
            val widths = tabWidths(viewport, listOf(180, 56, 56, 104, 70), 56)
            assertEquals(5, widths.size)
            for (page in widths.indices) {
                val start = widths.take(page).sum()
                val offset = tabOffset(widths, viewport, 0, page)
                assertTrue(offset <= start && start + widths[page] <= offset + viewport)
            }
        }
    }
}
