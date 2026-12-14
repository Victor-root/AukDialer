package auk.dialer.vroot.view.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import auk.dialer.vroot.controller.util.PerfLog
import auk.dialer.vroot.view.components.TouchBlocker
import auk.dialer.vroot.view.screen.transitions.getAppTransition
import com.ramcosta.composedestinations.DestinationsNavHost
import com.ramcosta.composedestinations.generated.NavGraphs
import com.ramcosta.composedestinations.generated.destinations.ContactDetailsScreenDestination
import com.ramcosta.composedestinations.generated.destinations.MainScreenDestination
import com.ramcosta.composedestinations.utils.rememberDestinationsNavigator

/**
 * The navigation, with the main screen under it instead of in it. The main screen is the heaviest to
 * build, and the navigation threw it away whenever another screen came over it, to build it again on
 * the way back, as that screen slid out. Here it stays built: the navigation's own destination for it
 * is empty, and the other screens come over the real one.
 *
 * While another screen is on top the main screen takes no touch and is not read out, and it is drawn
 * only while the navigation itself shows it: when that screen is coming over it or leaving it, a
 * back gesture included. Its lifecycle is its navigation entry's, so what depends on it being the
 * screen in front (the tabs' refresh, the playback, the back handlers, the missed-call
 * notifications cleared when Recents is seen) follows the entry as before.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNavigation(navController: NavHostController, transitionStyle: Int) {
    val navigator = navController.rememberDestinationsNavigator()
    val current by navController.currentBackStackEntryAsState()
    val backStack by navController.currentBackStack.collectAsState()
    val mainEntry = backStack.lastOrNull { it.destination.route == MainScreenDestination.route }
    val onMain = current != null && current?.id == mainEntry?.id
    val route = current?.destination?.route
    LaunchedEffect(route) {
        PerfLog.screen = route?.substringBefore('?')?.substringBefore('/') ?: "?"
        PerfLog.d("screen now ${PerfLog.screen}")
    }

    Box(Modifier.fillMaxSize()) {
        if (mainEntry != null) {
            // What the navigation itself shows: the screen in front, and with it the one coming over it
            // or leaving it. Any other is seen through nothing, and drawing it would show through
            // a screen fading in or out, as the settings do over each other.
            val visibleEntries by navController.visibleEntries.collectAsState()
            // A back gesture under way shows it too: the navigation then raises its entry to STARTED,
            // and lists it among the visible ones only once the gesture is let go. Left out, the
            // screen being swiped away uncovered a blank page.
            val mainState by mainEntry.lifecycle.currentStateFlow.collectAsState()
            val hidden = visibleEntries.none { it.id == mainEntry.id } && !mainState.isAtLeast(Lifecycle.State.STARTED)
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
                    MainScreenContent(navController, navigator, tabRequest, onMain)
                    if (!onMain) TouchBlocker()
                }
            }
        }
        DestinationsNavHost(
            navGraph = NavGraphs.root,
            navController = navController,
            modifier = Modifier.fillMaxSize(),
            defaultTransitions = getAppTransition(transitionStyle)
        )
        // Give a lingering search keyboard priority over popping contact details.
        val keyboardController = LocalSoftwareKeyboardController.current
        BackHandler(
            enabled = route == ContactDetailsScreenDestination.route &&
                keyboardController != null && WindowInsets.isImeVisible
        ) {
            keyboardController?.hide()
        }
    }
}
