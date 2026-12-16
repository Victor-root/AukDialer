package auk.dialer.vroot.view.components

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
 * The room the main screen's pages keep at their bottom for the navigation bar. Zero, except with
 * the side menu and edge to edge: the pages then run on behind the bar, and their last item and
 * buttons stay this far clear of it.
 */
val LocalMainPageBottomInset = compositionLocalOf { 0.dp }

/** [bottom] plus the room for the navigation bar, for the end of a main screen page's list. */
@Composable
fun mainPageBottom(bottom: Dp): Dp = bottom + LocalMainPageBottomInset.current

/** The room a screen's content keeps at its top for a glass header, which it runs on behind. None otherwise. */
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
