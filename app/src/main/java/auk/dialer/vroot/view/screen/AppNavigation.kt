package auk.dialer.vroot.view.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import auk.dialer.vroot.view.screen.transitions.getAppTransition
import com.ramcosta.composedestinations.DestinationsNavHost
import com.ramcosta.composedestinations.generated.NavGraphs
import com.ramcosta.composedestinations.generated.destinations.MainScreenDestination
import com.ramcosta.composedestinations.utils.rememberDestinationsNavigator

/**
 * The navigation, with the main screen under it instead of in it. The main screen is the heaviest to
 * build, and the navigation threw it away whenever another screen came over it, to build it again on
 * the way back, as that screen slid out. Here it stays built: the navigation's own destination for it
 * is empty, and the other screens come over the real one.
 *
 * While another screen is on top the main screen takes no touch and is not read out, and it is drawn
 * only while that screen is coming over it or leaving it. Its lifecycle is its navigation entry's, so
 * what depends on it being the screen in front (the tabs' refresh, the playback, the back handlers,
 * the missed-call notifications cleared when Recents is seen) follows the entry as before.
 */
@Composable
fun AppNavigation(navController: NavHostController, transitionStyle: Int) {
    val navigator = navController.rememberDestinationsNavigator()
    val current by navController.currentBackStackEntryAsState()
    val backStack by navController.currentBackStack.collectAsState()
    val mainEntry = backStack.lastOrNull { it.destination.route == MainScreenDestination.route }
    val onMain = current != null && current?.id == mainEntry?.id

    Box(Modifier.fillMaxSize()) {
        if (mainEntry != null) {
            // The navigation keeps an entry started only while a screen shows it or one coming over it
            // or leaving it: otherwise nothing it draws is seen, and drawing it would show through
            // another screen fading in or out, as the settings do over each other.
            val mainState by remember(mainEntry) { mainEntry.lifecycle.currentStateFlow }.collectAsState()
            val hidden = !mainState.isAtLeast(Lifecycle.State.STARTED)
            val tabRequest = remember(mainEntry.id) {
                MainScreenDestination.argsFrom(mainEntry.arguments).initialTab?.let { MainTabRequest(mainEntry.id, it) }
            }
            CompositionLocalProvider(LocalLifecycleOwner provides mainEntry) {
                Box(
                    Modifier
                        .fillMaxSize()
                        // Not drawn at all at zero opacity, which is what a screen nobody sees costs.
                        .graphicsLayer { alpha = if (hidden) 0f else 1f }
                        .then(if (onMain) Modifier else Modifier.clearAndSetSemantics {})
                ) {
                    MainScreenContent(navController, navigator, tabRequest)
                    if (!onMain) Box(Modifier.matchParentSize().consumeAllPointerInput())
                }
            }
        }
        DestinationsNavHost(
            navGraph = NavGraphs.root,
            navController = navController,
            modifier = Modifier.fillMaxSize(),
            defaultTransitions = getAppTransition(transitionStyle)
        )
    }
}

/** Takes every touch for itself, so none reaches what is under it. */
private fun Modifier.consumeAllPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}
