package auk.dialer.vroot.view.components

import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** How far the cards of the main screen's pages stay from its sides, and its glass bars with them. */
val MainPageSideMargin = 12.dp

/**
 * The space below the last row for an overlaid bar, or for system navigation with the side menu.
 */
val LocalMainPageBottomInset = compositionLocalOf { 0.dp }

/** [bottom] plus the room for the navigation bar, for the end of a main screen page's list. */
@Composable
fun mainPageBottom(bottom: Dp): Dp = bottom + LocalMainPageBottomInset.current

/** From the bottom of the main screen to the top of the split bar's dialpad button, where it has one. */
val LocalDialpadButtonTop = compositionLocalOf<Dp?> { null }

// Where a Scaffold sets its floating buttons, from the screen's edges.
private val FabMargin = 16.dp

/**
 * For the floating buttons of a main page: clear of what lies at its bottom, and in line with the
 * split bar's dialpad button where there is one, as if they were stacked over it.
 */
@Composable
fun Modifier.mainPageButtons(): Modifier {
    val dialpadTop = LocalDialpadButtonTop.current ?: return padding(bottom = LocalMainPageBottomInset.current)
    return offset(x = FabMargin - MainPageSideMargin, y = FabMargin - ScrollToTopFabGap).padding(bottom = dialpadTop)
}

/** The room a screen's content keeps at its top for an overlaid header, which it runs on behind. None otherwise. */
val LocalHeaderInset = compositionLocalOf { PaddingValues() }

/**
 * The top of a Scaffold's [bodyPadding] alone, read as the content is laid out: a header growing for
 * its filters then lays the content out again without composing it.
 */
@Stable
class HeaderInset(private val bodyPadding: PaddingValues) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
    override fun calculateTopPadding() = bodyPadding.calculateTopPadding()
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
    override fun calculateBottomPadding() = 0.dp
}

/** The padding of a main screen page's list: [top] and [bottom], clear of the header and the bottom bar. */
@Composable
fun mainPagePadding(top: Dp, bottom: Dp, horizontal: Dp = 0.dp): PaddingValues {
    val header = LocalHeaderInset.current
    val end = mainPageBottom(bottom)
    return remember(header, top, end, horizontal) { MainPagePadding(header, top, end, horizontal) }
}

@Stable
private class MainPagePadding(
    private val header: PaddingValues,
    private val top: Dp,
    private val bottom: Dp,
    private val horizontal: Dp
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = horizontal
    override fun calculateTopPadding() = header.calculateTopPadding() + top
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = horizontal
    override fun calculateBottomPadding() = bottom
}
