package auk.dialer.vroot.view.screen

import android.annotation.SuppressLint
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.view.components.screenBackdrop
import auk.dialer.vroot.view.components.rememberScreenBackdrop
import auk.dialer.vroot.view.components.rememberGlassEnabled
import auk.dialer.vroot.view.components.LocalScreenBackdrop
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import android.widget.Toast
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.util.PerfLog
import auk.dialer.vroot.view.components.LocalSettingsTarget
import auk.dialer.vroot.view.components.SettingsTarget
import auk.dialer.vroot.view.components.TouchBlocker
import auk.dialer.vroot.view.screen.transitions.getAppTransition
import auk.dialer.vroot.view.screen.transitions.rememberAppNavHostEngine
import com.ramcosta.composedestinations.DestinationsNavHost
import com.ramcosta.composedestinations.generated.NavGraphs
import com.ramcosta.composedestinations.generated.destinations.MainScreenDestination
import com.ramcosta.composedestinations.spec.Direction
import com.ramcosta.composedestinations.utils.rememberDestinationsNavigator
import org.koin.compose.viewmodel.koinActivityViewModel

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
@SuppressLint("RestrictedApi") // Nothing public tells whether the main screen is still under the others.
@Composable
fun AppNavigation(navController: NavHostController, transitionStyle: Int, start: Direction = NavGraphs.root.defaultStartDirection) {
    val navigator = navController.rememberDestinationsNavigator()
    val current by navController.currentBackStackEntryAsState()
    val backStack by navController.currentBackStack.collectAsState()
    val mainEntry = backStack.lastOrNull { it.destination.route == MainScreenDestination.route }
    val onMain = current != null && current?.id == mainEntry?.id
    val route = current?.destination?.route
    LaunchedEffect(route) {
        // The route of any contact's page, not this one's.
        PerfLog.screen = route?.substringBefore('?')?.substringBefore('/') ?: return@LaunchedEffect
        Journal.note { "screen: ${PerfLog.screen}" }
    }

    // Kept built, the main screen would also keep the keyboard of its search open over the screen that comes.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(onMain) { if (!onMain) focusManager.clearFocus() }

    // Told from here: the screen the contact was moved from may have been left since.
    val context = LocalContext.current
    val contactsViewModel: ContactsViewModel = koinActivityViewModel()
    LaunchedEffect(contactsViewModel) {
        contactsViewModel.moveFailed.collect {
            Toast.makeText(context, R.string.contact_move_failed, Toast.LENGTH_LONG).show()
        }
    }

    val screenBackdrop = rememberScreenBackdrop(enabled = rememberGlassEnabled())
    Box(
        Modifier
            .fillMaxSize()
            .screenBackdrop(screenBackdrop, MaterialTheme.colorScheme.background)
    ) {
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
            CompositionLocalProvider(
                LocalLifecycleOwner provides mainEntry,
                LocalScreenBackdrop provides screenBackdrop
            ) {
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
        CompositionLocalProvider(
            LocalSettingsTarget provides remember { SettingsTarget() },
            LocalScreenBackdrop provides screenBackdrop
        ) {
            DestinationsNavHost(
                navGraph = NavGraphs.root,
                start = start,
                navController = navController,
                modifier = Modifier.fillMaxSize(),
                defaultTransitions = getAppTransition(transitionStyle),
                engine = rememberAppNavHostEngine()
            )
        }
    }
}
