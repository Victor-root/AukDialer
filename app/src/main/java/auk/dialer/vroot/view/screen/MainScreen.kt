package auk.dialer.vroot.view.screen

import auk.dialer.vroot.view.components.LocalDialpadButtonTop
import auk.dialer.vroot.view.components.DialpadTop
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.layout
import auk.dialer.vroot.controller.journal.tabName
import auk.dialer.vroot.controller.journal.Journal
import androidx.compose.material3.MaterialTheme
import androidx.activity.compose.BackHandler
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import auk.dialer.vroot.view.components.MainPageSideMargin
import auk.dialer.vroot.view.components.BarWithSelection
import auk.dialer.vroot.view.components.rememberGlassEnabled
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import auk.dialer.vroot.controller.CallRecordingsViewModel
import auk.dialer.vroot.controller.util.PerfLog
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukNavigationDrawer
import auk.dialer.vroot.view.components.AukScaffold
import auk.dialer.vroot.view.components.BottomBar
import auk.dialer.vroot.view.components.rememberDrawerSwipeOpener
import auk.dialer.vroot.view.components.LocalMainPageBottomInset
import auk.dialer.vroot.view.components.OngoingCallBanner
import auk.dialer.vroot.view.components.TopBar
import auk.dialer.vroot.view.components.navigationTabLabel
import auk.dialer.vroot.view.components.rememberHeaderSearchState
import auk.dialer.vroot.view.screen.settings.CallRecordingsContent
import auk.dialer.vroot.view.screen.transitions.NoTransitions
import auk.dialer.vroot.view.theme.AukPlainNavigationBar
import auk.dialer.vroot.view.theme.AukPlainStatusBar
import auk.dialer.vroot.view.theme.AukStaticMotion
import auk.dialer.vroot.view.theme.LocalEdgeToEdge
import auk.dialer.vroot.view.theme.LocalHeaderColor
import auk.dialer.vroot.view.theme.LocalBarBandColor
import androidx.compose.material3.MotionScheme
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.generated.destinations.DialPadScreenDestination
import com.ramcosta.composedestinations.generated.destinations.MainScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel

/**
 * The start destination, with nothing of its own: the main screen is [MainScreenContent], kept under
 * the navigation by [AppNavigation] so that coming back to it has nothing to build.
 */
@Destination<RootGraph>(start = true, style = NoTransitions::class)
@Composable
fun MainScreen(initialTab: Int? = null) = Unit

/** The tab a navigation to the main screen asked for, and the entry that asked, so it is shown once. */
data class MainTabRequest(val id: String, val tab: Int)

@Composable
fun MainScreenContent(
    navController: NavController,
    navigator: DestinationsNavigator,
    tabRequest: MainTabRequest?,
    onMain: Boolean
) {
    val prefs = koinInject<PreferenceManager>()
    val settingsState by prefs.settingsChanged.collectAsState()

    val visibleTabs = remember(settingsState) { prefs.getVisibleBottomNavTabs() }
    val defaultTab = remember(settingsState) {
        prefs.getInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_RECENTS)
    }
    val sideMenu = remember(settingsState) { prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU, false) }
    val topBarStyle = remember(settingsState) { prefs.topBarStyle() }
    val split = !sideMenu && remember(settingsState) { prefs.floatingBottomNav() }
    val sideMenuSwipe = remember(settingsState) { prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU_SWIPE, false) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val swipeOpensMenu = sideMenu && sideMenuSwipe
    val drawerSwipeOpener = rememberDrawerSwipeOpener(drawerState)

    val requestedTab = tabRequest?.tab ?: defaultTab
    val startPage = visibleTabs.indexOf(requestedTab).coerceAtLeast(0)

    val pagerState = rememberPagerState(initialPage = startPage) { visibleTabs.size }
    val scope = rememberCoroutineScope()
    // Fades the pages through when a tab is picked from the bottom bar.
    val pagerAlpha = remember { Animatable(1f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // The tab switch under way. Taps come faster than a switch ends, and the pager only reaches the
    // new page halfway through, so each tap is weighed against where the last one is heading.
    var tabSwitch by remember { mutableStateOf<Job?>(null) }
    var tabSwitchTarget by remember { mutableIntStateOf(0) }

    var isSelectingVoicemail by remember { mutableStateOf(false) }
    var voicemailActionBar by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    // Read as the app starts, so the tab opens on its list: the recordings take longer to read than
    // the voicemails, each caller being looked up in the contacts.
    if (PreferenceManager.TAB_RECORDINGS in visibleTabs) {
        val recordingsViewModel: CallRecordingsViewModel = koinActivityViewModel()
        LaunchedEffect(recordingsViewModel) { recordingsViewModel.refresh() }
    }
    var isSelectingRecordings by remember { mutableStateOf(false) }
    var recordingsActionBar by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    var isSelectingRecents by remember { mutableStateOf(false) }
    var recentsActionBar by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    var isSelectingContacts by remember { mutableStateOf(false) }
    var contactsActionBar by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    // The row of chips under each tab's header, given by the tab once it is built.
    val filterBars = remember { mutableStateMapOf<Int, @Composable () -> Unit>() }

    val currentTab = visibleTabs.getOrNull(pagerState.currentPage)
    val isSelecting = when (currentTab) {
        PreferenceManager.TAB_RECENTS -> isSelectingRecents
        PreferenceManager.TAB_VOICEMAIL -> isSelectingVoicemail
        PreferenceManager.TAB_RECORDINGS -> isSelectingRecordings
        PreferenceManager.TAB_CONTACTS -> isSelectingContacts
        else -> false
    }

    // The pager only remembers a position. Keep the tab itself, so reordering the bottom bar in
    // Settings brings the user back to the tab they were on rather than whatever now sits there.
    var shownTab by rememberSaveable { mutableStateOf(visibleTabs.getOrNull(startPage)) }
    // Only real page changes update it: the page restored on coming back may now hold another tab.
    LaunchedEffect(visibleTabs) {
        snapshotFlow { pagerState.currentPage }.drop(1).collect { page ->
            visibleTabs.getOrNull(page)?.let { tab ->
                shownTab = tab
                PerfLog.screen = "tab ${tabName(tab)}"
                Journal.note { "screen: ${PerfLog.screen}" }
            }
        }
    }

    // A requested tab is shown once; the tab the user picked since stays.
    var appliedRequest by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(tabRequest?.id, visibleTabs) {
        val target = visibleTabs.indexOf(requestedTab)
        val shownIndex = visibleTabs.indexOf(shownTab)
        if (tabRequest != null && appliedRequest != tabRequest.id && target >= 0) {
            appliedRequest = tabRequest.id
            if (pagerState.currentPage != target) pagerState.scrollToPage(target)
        } else if (shownIndex >= 0 && pagerState.currentPage != shownIndex) {
            pagerState.scrollToPage(shownIndex)
        } else if (pagerState.currentPage > visibleTabs.lastIndex) {
            pagerState.scrollToPage(visibleTabs.lastIndex.coerceAtLeast(0))
        }
    }

    // The header the Scaffold collapses with edge to edge, kept here to bring it back on a tab change.
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    // Switching tab brings the header back: a short list has nothing left to scroll up, and would
    // otherwise leave it stuck off screen.
    LaunchedEffect(pagerState.currentPage) {
        scrollBehavior.state.heightOffset = 0f
    }

    val headerSearch = rememberHeaderSearchState()
    val openDialpad: (() -> Unit)? = if (split && !headerSearch.expanded) ({
        // Main stays composed under the dialpad. Ignore a second tap during the transition.
        if (!isSelecting && navController.currentDestination?.route == MainScreenDestination.route) {
            navigator.navigate(DialPadScreenDestination())
        }
    }) else null
    val headerTitle = navigationTabLabel(currentTab ?: defaultTab)

    val selectPage: (Int) -> Unit = { page ->
        val heading = if (tabSwitch?.isActive == true) tabSwitchTarget else pagerState.currentPage
        // Under the results of a search the pages change out of sight, and its closing shows the new one.
        val searching = headerSearch.expanded
        if (searching || page != heading) {
            tabSwitch?.cancel()
            tabSwitchTarget = page
            tabSwitch = scope.launch {
                if (searching) pagerAlpha.snapTo(1f) else pagerAlpha.animateTo(0f, AukStaticMotion.tabFadeOut())
                pagerState.scrollToPage(page)
                if (searching) headerSearch.close() else pagerAlpha.animateTo(1f, AukStaticMotion.tabFadeIn())
            }
        }
    }
    val openMenu: (() -> Unit)? = if (sideMenu) ({ scope.launch { drawerState.open() } }) else null
    // Without the bottom bar, the pages meet the navigation bar: behind it with edge to edge, which
    // they then keep their end and buttons clear of; above its opaque band otherwise.
    val pagesBehindNavigationBar = sideMenu && LocalEdgeToEdge.current
    val pageBottomInset = if (pagesBehindNavigationBar) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    } else {
        0.dp
    }

    // The pages scroll under an overlaid bar and reserve its measured height at the end.
    val glass = rememberGlassEnabled()
    val compactHeader = topBarStyle != PreferenceManager.TOP_BAR_ATTACHED
    val overlayBar = (glass || split) && !sideMenu
    val overlayHeader = glass || compactHeader
    val selectingInHeader = isSelecting && !overlayBar
    if (onMain && (compactHeader || (sideMenu && drawerState.targetValue == DrawerValue.Open))) AukPlainStatusBar()
    val glassBackdrop = rememberLayerBackdrop()
    // The screen as the side menu sees it, drawn apart: the menu is not part of it.
    val drawerBackdrop = rememberLayerBackdrop()
    val selectionBar: @Composable () -> Unit = {
        when (currentTab) {
            PreferenceManager.TAB_RECENTS -> recentsActionBar?.invoke()
            PreferenceManager.TAB_VOICEMAIL -> voicemailActionBar?.invoke()
            PreferenceManager.TAB_RECORDINGS -> recordingsActionBar?.invoke()
            PreferenceManager.TAB_CONTACTS -> contactsActionBar?.invoke()
        }
    }
    val density = LocalDensity.current
    var barHeight by remember { mutableStateOf(0.dp) }
    var bannerHeight by remember { mutableIntStateOf(0) }
    var dialpadTop by remember { mutableStateOf<Dp?>(null) }
    var headerHeight by remember { mutableIntStateOf(0) }

    val screen: @Composable () -> Unit = { AukScaffold(
        scrollBehavior = scrollBehavior,
        contentWindowInsets = WindowInsets(0),
        glassBackdrop = glassBackdrop,
        glassHeaderMargin = MainPageSideMargin,
        collapsing = !(compactHeader && selectingInHeader),
        compactHeader = compactHeader,
        flushGlassHeader = topBarStyle == PreferenceManager.TOP_BAR_MINIMAL,
        topBar = {
            val header: @Composable () -> Unit = {
                TopBar(
                    navigator,
                    headerTitle,
                    headerSearch,
                    filters = { TabFilterBars(visibleTabs, currentTab ?: defaultTab, filterBars) },
                    onMenuClick = openMenu,
                    style = topBarStyle
                )
            }
            if (compactHeader) {
                BarWithSelection(if (selectingInHeader) selectionBar else null, content = header)
            } else {
                AnimatedContent(
                    targetState = selectingInHeader,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "MainTopBarTransition"
                ) { selecting ->
                    if (selecting) {
                        // Exactly as tall as the header, filters included: the list stays under the finger.
                        Box(
                            Modifier.height(with(density) { headerHeight.toDp() }).background(LocalHeaderColor.current),
                            propagateMinConstraints = true
                        ) {
                            selectionBar()
                        }
                    } else {
                        Box(Modifier.onSizeChanged { headerHeight = it.height }) { header() }
                    }
                }
            }
        },
        bottomBar = {
            if (!overlayBar) Column {
                OngoingCallBanner(
                    // Nothing under it holds it clear of the navigation bar the pages run on behind.
                    modifier = if (pagesBehindNavigationBar) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier,
                    glassBackdrop = glassBackdrop.takeIf { glass }
                )
                if (sideMenu) {
                    if (!pagesBehindNavigationBar) {
                        // No bottom bar to hold the content clear of the navigation bar: this does.
                        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                    }
                } else {
                    BottomBar(
                        navController = navController,
                        navigator = navigator,
                        pagerState = pagerState,
                        visibleTabs = visibleTabs,
                        onPageSelected = selectPage,
                        floating = split,
                        onDialpadClick = openDialpad,
                        // The tab picked shows as soon as it is tapped, not halfway through the switch
                        // when the pager gets there.
                        selectedPage = if (tabSwitch?.isActive == true) tabSwitchTarget else null
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalMainPageBottomInset provides if (overlayBar) maxOf(barHeight, pageBottomInset) else pageBottomInset,
            // A call under way is told between the two.
            LocalDialpadButtonTop provides dialpadTop.takeIf { split }?.let { if (bannerHeight > 0) barHeight else it }
        ) {
            HeaderSearchContent(
                headerSearch,
                navigator,
                if (overlayHeader) {
                    Modifier
                        .padding(bottom = innerPadding.calculateBottomPadding())
                        .fillMaxSize()
                        .then(if (glass) Modifier.layerBackdrop(glassBackdrop) else Modifier)
                        .background(MaterialTheme.colorScheme.background)
                } else {
                    Modifier.padding(innerPadding).fillMaxSize()
                }
            ) {
                Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = pagerAlpha.value }) {
                    // Every page is built once and kept: building one is a whole tab's worth of work in
                    // one frame. The page on screen is built at once, the others one per frame after
                    // it, nearest first, and only while nothing moves: a page built as it came within
                    // reach was built in the middle of a tab change or a swipe.
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize()
                            .then(if (swipeOpensMenu) Modifier.nestedScroll(drawerSwipeOpener) else Modifier),
                        beyondViewportPageCount = visibleTabs.size
                    ) { page ->
                        val isCurrent by remember(page) { derivedStateOf { pagerState.currentPage == page } }
                        var built by remember(page) { mutableStateOf(isCurrent) }
                        LaunchedEffect(isCurrent) { if (isCurrent) built = true }
                        LaunchedEffect(page) {
                            if (built) return@LaunchedEffect
                            val current = pagerState.currentPage
                            val rank = abs(page - current) * 2 - if (page > current) 1 else 0
                            repeat(rank) {
                                awaitCalm(lifecycle) { pagerAlpha.value == 1f && !pagerState.isScrollInProgress }
                                withFrameNanos { }
                            }
                            built = true
                        }
                        if (!built && !isCurrent) return@HorizontalPager
                        LaunchedEffect(Unit) { PerfLog.d("page $page built") }
                        when (visibleTabs.getOrNull(page)) {
                            PreferenceManager.TAB_RECENTS -> RecentScreenContent(
                                showDialpad = !split,
                                navController = navController,
                                navigator = navigator,
                                onSelectionStateChange = { selecting, actionBar ->
                                    isSelectingRecents = selecting
                                    recentsActionBar = actionBar
                                },
                                onFilterBarChange = { filterBar -> filterBars[PreferenceManager.TAB_RECENTS] = filterBar },
                                isShown = pagerState.currentPage == page && !headerSearch.expanded
                            )
                            PreferenceManager.TAB_FAVORITES -> FavoritesScreenContent(
                                navController = navController,
                                navigator = navigator,
                                showTopBar = false,
                                onFilterBarChange = { filterBar -> filterBars[PreferenceManager.TAB_FAVORITES] = filterBar }
                            )
                            PreferenceManager.TAB_CONTACTS -> ContactScreenContent(
                                navController = navController,
                                navigator = navigator,
                                onSelectionStateChange = { selecting, actionBar ->
                                    isSelectingContacts = selecting
                                    contactsActionBar = actionBar
                                },
                                onFilterBarChange = { filterBar -> filterBars[PreferenceManager.TAB_CONTACTS] = filterBar }
                            )
                            PreferenceManager.TAB_VOICEMAIL -> VoicemailScreenContent(
                                navigator = navigator,
                                showTopBar = false,
                                isShown = pagerState.currentPage == page && !headerSearch.expanded,
                                onSelectionStateChange = { selecting, actionBar ->
                                    isSelectingVoicemail = selecting
                                    voicemailActionBar = actionBar
                                },
                                onFilterBarChange = { filterBar -> filterBars[PreferenceManager.TAB_VOICEMAIL] = filterBar }
                            )
                            PreferenceManager.TAB_RECORDINGS -> CallRecordingsContent(
                                isShown = pagerState.currentPage == page && !headerSearch.expanded,
                                onSelectionStateChange = { selecting, actionBar ->
                                    isSelectingRecordings = selecting
                                    recordingsActionBar = actionBar
                                },
                                onFilterBarChange = { filterBar -> filterBars[PreferenceManager.TAB_RECORDINGS] = filterBar }
                            )
                        }
                    }
                }
            }
        }
        if (overlayBar) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .layout { measurable, constraints ->
                        val bar = measurable.measure(constraints)
                        val top = bar[DialpadTop]
                        barHeight = bar.height.toDp()
                        dialpadTop = if (top == AlignmentLine.Unspecified) null else (bar.height - top).toDp()
                        layout(bar.width, bar.height) { bar.place(0, 0) }
                    }
            ) {
                val backdrop = glassBackdrop.takeIf { glass }
                OngoingCallBanner(Modifier.onSizeChanged { bannerHeight = it.height }, glassBackdrop = backdrop)
                BottomBar(
                    navController = navController,
                    navigator = navigator,
                    pagerState = pagerState,
                    visibleTabs = visibleTabs,
                    onPageSelected = selectPage,
                    floating = split,
                    onDialpadClick = openDialpad,
                    selectedPage = if (tabSwitch?.isActive == true) tabSwitchTarget else null,
                    glassBackdrop = backdrop,
                    selection = if (isSelecting) selectionBar else null
                )
            }
        }
        }
    } }

    if (sideMenu) {
        // The open menu lies behind both system bars, as VFiles' does: their icons read on it.
        if (drawerState.targetValue == DrawerValue.Open) {
            AukPlainNavigationBar()
        }
        BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
        val edgeToEdge = LocalEdgeToEdge.current
        val motionScheme = MaterialTheme.motionScheme
        // The menu slides in and out without overshooting: a bounce past its open place showed the
        // screen behind along its other side. What it holds keeps the app's own motion.
        MaterialTheme(motionScheme = remember(motionScheme) { SettlingMotionScheme(motionScheme) }) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = swipeOpensMenu || drawerState.isOpen,
                drawerContent = {
                    MaterialTheme(motionScheme = motionScheme) {
                        AukNavigationDrawer(
                            tabs = visibleTabs,
                            currentTab = currentTab,
                            onTabSelected = { tab ->
                                scope.launch { drawerState.close() }
                                selectPage(visibleTabs.indexOf(tab))
                            },
                            onOpen = { direction ->
                                scope.launch { drawerState.close() }
                                navigator.navigate(direction)
                            },
                            glassBackdrop = drawerBackdrop.takeIf { glass }
                        )
                    }
                }
            ) {
                MaterialTheme(motionScheme = motionScheme) {
                    // Recorded only while the menu shows or may come: always with the swipe, which no state announces.
                    val drawerShown = drawerState.currentValue == DrawerValue.Open || drawerState.targetValue == DrawerValue.Open ||
                        drawerState.isAnimationRunning || swipeOpensMenu
                    Box(
                        if (glass && drawerShown) Modifier.layerBackdrop(drawerBackdrop).background(MaterialTheme.colorScheme.background)
                        else Modifier
                    ) {
                        screen()
                        // Without edge to edge, the band over the navigation bar, under the
                        // menu: the theme's own band, drawn over everything, gives way while the menu is open.
                        if (!edgeToEdge) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .windowInsetsBottomHeight(WindowInsets.navigationBars)
                                    .background(LocalBarBandColor.current)
                            )
                        }
                    }
                }
            }
        }
    } else {
        screen()
    }
}

/** [base], with its spatial motion settling at its target without passing it. */
private class SettlingMotionScheme(private val base: MotionScheme) : MotionScheme by base {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = DrawerStiffness)
}

// The stiffness of the expressive scheme's default spatial spring, which the menu used.
private const val DrawerStiffness = 380f

/**
 * Each tab's row of chips, all kept composed and only the current tab's measured and shown. One slot
 * swapped between the tabs built the new tab's row from scratch, in the frame of a tab change.
 */
@Composable
private fun TabFilterBars(tabs: List<Int>, current: Int, bars: Map<Int, @Composable () -> Unit>) {
    Layout(content = {
        tabs.forEach { tab -> key(tab) { Box { bars[tab]?.invoke() } } }
    }) { measurables, constraints ->
        val shown = measurables.getOrNull(tabs.indexOf(current))?.measure(constraints)
        layout(shown?.width ?: 0, shown?.height ?: 0) { shown?.place(0, 0) }
    }
}

/** Waits for this screen to be on top and settled, with [still] true. */
private suspend fun awaitCalm(lifecycle: Lifecycle, still: () -> Boolean) {
    do {
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        snapshotFlow(still).first { it }
    } while (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
}
