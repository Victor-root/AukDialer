package auk.dialer.vroot.view.screen.onboarding

import android.provider.CallLog
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.draw.clipToBounds
import auk.dialer.vroot.view.components.MainPageSideMargin
import auk.dialer.vroot.view.components.AukExpressiveCardSegment
import auk.dialer.vroot.view.components.AukSectionHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.SignalCellular4Bar
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import auk.dialer.vroot.controller.util.formatTime
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.ui.platform.LocalLayoutDirection
import auk.dialer.vroot.view.components.DialpadButton
import auk.dialer.vroot.view.components.HeaderInset
import auk.dialer.vroot.view.components.LocalGlassBackdrop
import org.koin.compose.koinInject
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.items
import auk.dialer.vroot.modal.data.CallLogFilter
import auk.dialer.vroot.modal.data.displayLabel
import auk.dialer.vroot.view.components.AukAccentFilterBar
import auk.dialer.vroot.view.components.AukFilterChip
import auk.dialer.vroot.view.components.AukSortChip
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.CallLogEntry
import auk.dialer.vroot.view.components.BottomBarContent
import auk.dialer.vroot.view.components.CallLogTile
import auk.dialer.vroot.view.components.GlassHeader
import auk.dialer.vroot.view.components.TopBar
import auk.dialer.vroot.view.components.outOfReach
import auk.dialer.vroot.view.components.rememberGlassEnabled
import auk.dialer.vroot.view.components.rememberHeaderSearchState
import auk.dialer.vroot.view.theme.LocalBarBandColor
import auk.dialer.vroot.view.theme.LocalEdgeToEdge
import auk.dialer.vroot.view.theme.LocalHeaderColor
import auk.dialer.vroot.view.theme.LocalOnHeaderColor
import auk.dialer.vroot.view.theme.readableOn
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ramcosta.composedestinations.generated.destinations.RecentScreenDestination
import com.ramcosta.composedestinations.navigation.EmptyDestinationsNavigator
import kotlin.math.roundToInt

/** The width of the phone screen a preview lays its content out for, before shrinking it: a current phone's. */
private val PreviewScreenWidth = 412.dp

/**
 * The status and navigation bars of that screen. Taller than the frame's corners once shrunk, so
 * nothing of the app's own bars reaches into them.
 */
private val PreviewStatusBarHeight = 44.dp
private val PreviewNavigationBarHeight = 44.dp

/** How far the status bar's time and icons stay from the frame's sides, clear of its corners. */
private val PreviewStatusBarSideMargin = 28.dp

/** The frame's corners, about a phone screen's for its size. */
private val PreviewCornerRadius = 18.dp

private val BottomBarPreviewHeight = 176.dp

/** The space left to main after AukTheme has kept both sides clear. */
@Composable
internal fun previewScreenWidth(): Dp {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val safe = WindowInsets.safeDrawing
    val width = LocalWindowInfo.current.containerSize.width -
        safe.getLeft(density, direction) - safe.getRight(density, direction)
    return with(density) { width.coerceAtLeast(1).toDp() }
}

/**
 * Real screens of the app, laid out as on a phone then shrunk into a [width] by [height] frame, and
 * not to be tapped: they show what a choice looks like, the controls around them make it. The
 * system bars take [systemBarsColor], the headers' as in the app; null for a screen drawn behind them.
 * [overlay] lies over all of it, told where the bars are.
 */
@Composable
internal fun PhonePreview(
    modifier: Modifier = Modifier,
    width: Dp = 190.dp,
    height: Dp = 400.dp,
    contentWidth: Dp = PreviewScreenWidth,
    systemBarsColor: Color? = LocalHeaderColor.current,
    navigationBarColor: Color? = systemBarsColor,
    overlay: (@Composable (bars: WindowInsets) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val frame = RoundedCornerShape(PreviewCornerRadius)
    Box(
        modifier = modifier
            .size(width, height)
            .clip(frame)
            .border(2.dp, MaterialTheme.colorScheme.outlineVariant, frame)
            .background(MaterialTheme.colorScheme.surface)
            .outOfReach()
    ) {
        Box(modifier = Modifier.fillMaxSize().shrunkFrom(contentWidth)) {
            // The system bars consumed here are the real screen's, not the miniature one's, whose own
            // are drawn. The bars' colour lies under the whole screen: shrunk, the edges between the bars and
            // the content fall between pixels, where the frame's own background would show as a line.
            Column(
                Modifier
                    .fillMaxSize()
                    .consumeWindowInsets(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                    .then(if (systemBarsColor != null) Modifier.background(systemBarsColor) else Modifier)
            ) {
                if (systemBarsColor != null) Spacer(Modifier.height(PreviewStatusBarHeight))
                Box(Modifier.weight(1f)) { Piece(detail = true, content) }
                if (navigationBarColor != null) Spacer(Modifier.fillMaxWidth().height(PreviewNavigationBarHeight).background(navigationBarColor))
            }
            // Over the whole screen, bars included, as a menu or a dialog lies over the real one.
            if (overlay != null) {
                Box(Modifier.fillMaxSize().consumeWindowInsets(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
                    Piece(detail = true) {
                        overlay(
                            if (systemBarsColor != null) WindowInsets(top = PreviewStatusBarHeight, bottom = PreviewNavigationBarHeight)
                            else WindowInsets(0)
                        )
                    }
                }
            }
            // Drawn by the system over everything: on the bar's colour when there is one, on the
            // screen's own otherwise, a menu's sheet or a screen drawn behind the bars.
            Piece(detail = true) {
                val foreground = when {
                    systemBarsColor == null || overlay != null -> MaterialTheme.colorScheme.onSurface
                    systemBarsColor == LocalHeaderColor.current -> LocalOnHeaderColor.current
                    else -> readableOn(systemBarsColor)
                }
                PreviewSystemBarsContent(
                    color = foreground,
                    handle = if (navigationBarColor != null && navigationBarColor != systemBarsColor) {
                        readableOn(navigationBarColor)
                    } else foreground
                )
            }
        }
        PreviewTouchShield()
    }
}

/** Lays the content out for a screen [screenWidth] wide, then shrinks it to the width it is given. */
private fun Modifier.shrunkFrom(screenWidth: Dp): Modifier = layout { measurable, constraints ->
    val scale = constraints.maxWidth / screenWidth.toPx()
    val content = measurable.measure(
        Constraints.fixed(
            (constraints.maxWidth / scale).roundToInt(),
            (constraints.maxHeight / scale).roundToInt()
        )
    )
    layout(constraints.maxWidth, constraints.maxHeight) {
        content.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

/**
 * Lies over a preview so that a touch reaches none of its controls, and takes nothing from the
 * touch itself: a drag that starts on the preview still scrolls the page around it.
 */
@Composable
private fun PreviewTouchShield() {
    Box(
        modifier = Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent()
            }
        }
    )
}

/**
 * What the system draws in the miniature screen's bars: the time, Wi-Fi, mobile signal and battery
 * in the status bar, clear of the frame's corners, and the gesture handle in the navigation bar.
 */
@Composable
private fun PreviewSystemBarsContent(color: Color, handle: Color) {
    val context = LocalContext.current
    val time = remember { formatTime(context, System.currentTimeMillis()) }
    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalContentColor provides color) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PreviewStatusBarHeight)
                    .padding(horizontal = PreviewStatusBarSideMargin),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = time, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = color)
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                    Icon(Icons.Filled.SignalCellular4Bar, contentDescription = null, modifier = Modifier.size(15.dp))
                    Icon(Icons.Filled.BatteryFull, contentDescription = null, modifier = Modifier.size(17.dp))
                }
            }
        }
        Box(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(PreviewNavigationBarHeight),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(width = 108.dp, height = 5.dp)
                    .clip(CircleShape)
                    .background(handle.copy(alpha = 0.7f))
            )
        }
    }
}

/** A frame centred on the page. */
@Composable
internal fun CenteredPreview(
    overlay: (@Composable (bars: WindowInsets) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        PhonePreview(overlay = overlay, content = content)
    }
}

/**
 * A miniature screen: its [header], then its [content] on the screen's background. That background
 * starts under the header rather than behind it: shrunk, the header's top edge falls between pixels,
 * and a background behind it showed through as a pale line.
 */
@Composable
internal fun PreviewScreen(header: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Piece(detail = true, header)
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).background(MaterialTheme.colorScheme.surface),
            content = content
        )
    }
}

/**
 * A list of a miniature screen, longer than the screen as a real one would be: laid out whole from
 * its top, the rest cut off at the bottom, the way a list sits before it is scrolled.
 */
@Composable
internal fun PreviewList(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier = modifier.fillMaxWidth().clipToBounds()) {
        Column(
            modifier = Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true),
            content = content
        )
    }
}

/** A photo to put on a made-up contact, the same the call screen settings show. */
@Composable
internal fun samplePhotoUri(): String =
    "android.resource://${LocalContext.current.packageName}/${R.drawable.call_background_sample_photo}"

/** The same frame and system bar colours in the welcome pages and Styles. */
@Composable
internal fun RecentsPhonePreview(
    prefs: PreferenceManager,
    sideMenu: Boolean,
    visibleTabs: List<Int>? = null,
    contentWidth: Dp = PreviewScreenWidth,
    overlay: (@Composable (WindowInsets) -> Unit)? = null
) {
    val settings by prefs.settingsChanged.collectAsState()
    val style = remember(settings) { prefs.topBarStyle() }
    val tabs = visibleTabs ?: remember(settings) { prefs.getVisibleBottomNavTabs() }
    val floating = remember(settings) { prefs.floatingBottomNav() }
    val glass = rememberGlassEnabled()
    val edge = LocalEdgeToEdge.current
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        PhonePreview(
            width = maxOf(190.dp, contentWidth * (190f / 412f)),
            contentWidth = contentWidth,
            systemBarsColor = if (style != PreferenceManager.TOP_BAR_ATTACHED || (glass && edge)) colors.background else LocalBarBandColor.current,
            navigationBarColor = when {
                !edge -> LocalBarBandColor.current
                glass || sideMenu || floating -> colors.background
                else -> colors.surfaceContainer
            },
            overlay = overlay
        ) {
            RecentsPreview(!sideMenu, style, floating, tabs)
        }
    }
}

/** The recents tab as the app shows it, header and navigation included, with made-up calls. */
@Composable
internal fun RecentsPreview(
    showBottomBar: Boolean = true,
    topBarStyle: Int = koinInject<PreferenceManager>().topBarStyle(),
    floating: Boolean = koinInject<PreferenceManager>().floatingBottomNav(),
    visibleTabs: List<Int> = koinInject<PreferenceManager>().getVisibleBottomNavTabs()
) {
    val header: @Composable () -> Unit = {
        TopBar(
            navigator = EmptyDestinationsNavigator,
            title = stringResource(R.string.nav_recents),
            search = rememberHeaderSearchState(),
            filters = { PreviewFilters() },
            onMenuClick = if (showBottomBar) null else ({}),
            style = topBarStyle
        )
    }
    val overlayHeader = rememberGlassEnabled() || topBarStyle != PreferenceManager.TOP_BAR_ATTACHED
    val body: @Composable ColumnScope.() -> Unit = {
        RecentsPreviewBody(
            showBottomBar = showBottomBar,
            visibleTabs = visibleTabs,
            glassHeader = if (overlayHeader) header else null,
            compact = topBarStyle != PreferenceManager.TOP_BAR_ATTACHED,
            flush = topBarStyle == PreferenceManager.TOP_BAR_MINIMAL,
            floating = floating && showBottomBar,
            showFab = (!showBottomBar || !floating) && PreferenceManager.TAB_RECENTS in visibleTabs,
        )
    }
    if (overlayHeader) {
        Column(Modifier.fillMaxSize(), content = body)
    } else {
        PreviewScreen(header = header, content = body)
    }
}

@Composable
private fun PreviewFilters() {
    AukAccentFilterBar {
        item { AukSortChip(stringResource(R.string.call_sort_newest)) {} }
        items(CallLogFilter.entries) { filter ->
            AukFilterChip(
                label = filter.displayLabel(),
                selected = filter == CallLogFilter.All,
                onClick = {},
                isAllFilter = filter == CallLogFilter.All,
                onAccentBar = true
            )
        }
    }
}

/** The tab editor shows just the bottom of the same sample, at the app's width. */
@Composable
internal fun BottomBarPreview(visibleTabs: List<Int>) {
    val screenWidth = previewScreenWidth()
    val prefs = koinInject<PreferenceManager>()
    val floating = remember(prefs) { prefs.floatingBottomNav() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(BottomBarPreviewHeight)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .outOfReach()
    ) {
        Column(Modifier.fillMaxSize().shrunkFrom(screenWidth).consumeWindowInsets(WindowInsets.systemBars)) {
            RecentsPreviewBody(visibleTabs = visibleTabs, floating = floating)
        }
        PreviewTouchShield()
    }
}

@Composable
private fun ColumnScope.RecentsPreviewBody(
    showBottomBar: Boolean = true,
    visibleTabs: List<Int>? = null,
    glassHeader: (@Composable () -> Unit)? = null,
    compact: Boolean = false,
    flush: Boolean = false,
    floating: Boolean = false,
    showFab: Boolean = false,
) {
    val bottomBar: @Composable (Backdrop?) -> Unit = { backdrop ->
        BottomBarContent(
            visibleTabs = visibleTabs,
            selectedPage = null,
            isCurrentRoute = { it == RecentScreenDestination.route },
            glassBackdrop = backdrop,
            floating = floating,
            onDialpadClick = {},
            select = null
        )
    }
    val glass = rememberGlassEnabled()
    if (glass || floating || compact) {
        val backdrop = if (glass) rememberLayerBackdrop() else null
        // Scaffold measures both bars before the calls and places the button above the real dock.
        Scaffold(
            modifier = Modifier.weight(1f),
            contentWindowInsets = WindowInsets(0),
            topBar = {
                if (glassHeader != null) Piece(detail = true) {
                    GlassHeader(backdrop, MainPageSideMargin, flush = flush, plainStatus = compact, content = glassHeader)
                }
            },
            bottomBar = { if (showBottomBar) Piece(detail = true) { bottomBar(backdrop) } },
            floatingActionButton = {
                if (showFab) CompositionLocalProvider(LocalGlassBackdrop provides backdrop) { DialpadButton {} }
            }
        ) { padding ->
            SampleCallList(
                Modifier.fillMaxSize().then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(if (glass || floating) HeaderInset(padding) else padding)
            )
        }
    } else {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            SampleCallList(Modifier.fillMaxSize())
            if (showFab) Box(Modifier.align(Alignment.BottomEnd).padding(16.dp)) { DialpadButton {} }
        }
        if (showBottomBar) Piece(detail = true) { bottomBar(null) }
    }
}

@Composable
private fun SampleCallList(modifier: Modifier = Modifier) {
    val photo = samplePhotoUri()
    val calls = remember(photo) { sampleCalls(photo) }
    PreviewList(modifier = modifier) {
        val days = listOf(stringResource(R.string.date_today) to calls.today, stringResource(R.string.date_yesterday) to calls.yesterday)
        days.forEachIndexed { dayIndex, (day, dayCalls) ->
            AukSectionHeader(title = day, modifier = Modifier.padding(top = if (dayIndex > 0) 4.dp else 8.dp))
            dayCalls.forEachIndexed { index, call ->
                AukExpressiveCardSegment(
                    isFirst = index == 0,
                    isLast = index == dayCalls.lastIndex,
                    isCompact = true,
                    modifier = Modifier
                        .padding(horizontal = MainPageSideMargin)
                        .padding(bottom = if (index == dayCalls.lastIndex) 8.dp else 0.dp)
                ) {
                    Piece(detail = true) { CallLogTile(log = call, onTileClick = {}, onButtonClick = {}) }
                }
            }
        }
    }
}

private class SampleCalls(val today: List<CallLogEntry>, val yesterday: List<CallLogEntry>)

/** Made-up calls of today and yesterday, of every kind a call log holds. */
private fun sampleCalls(photoUri: String): SampleCalls {
    val now = System.currentTimeMillis()
    val day = 24 * 60L
    var id = 0L
    fun call(name: String?, number: String, type: Int, minutesAgo: Long, times: Int = 1, photo: String? = null) =
        CallLogEntry(
            id = id++,
            number = number,
            name = name,
            type = type,
            date = now - minutesAgo * 60_000,
            duration = 0,
            photoUri = photo,
            contactId = null,
            types = List(times) { type }
        )
    return SampleCalls(
        today = listOf(
            call("Olivia Bennett", "+12025550141", CallLog.Calls.INCOMING_TYPE, 12),
            call("Liam Carter", "+12025550142", CallLog.Calls.OUTGOING_TYPE, 48, photo = photoUri),
            call("Emma Brooks", "+12025550143", CallLog.Calls.MISSED_TYPE, 95, times = 2),
            call(null, "+12025550187", CallLog.Calls.INCOMING_TYPE, 160),
            call("Noah Patel", "+12025550144", CallLog.Calls.OUTGOING_TYPE, 230)
        ),
        yesterday = listOf(
            call("Sophia Reed", "+12025550145", CallLog.Calls.INCOMING_TYPE, day + 60),
            call("Mason Hughes", "+12025550146", CallLog.Calls.MISSED_TYPE, day + 150),
            call("Ava Thompson", "+12025550147", CallLog.Calls.OUTGOING_TYPE, day + 240, times = 3),
            call("Lucas Gray", "+12025550148", CallLog.Calls.INCOMING_TYPE, day + 380)
        )
    )
}
