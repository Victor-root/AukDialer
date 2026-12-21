package auk.dialer.vroot.view.screen.transitions

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.ramcosta.composedestinations.animations.NavHostAnimatedDestinationStyle
import com.ramcosta.composedestinations.generated.NavGraphs
import com.ramcosta.composedestinations.rememberNavHostEngine
import com.ramcosta.composedestinations.spec.DestinationStyle
import com.ramcosta.composedestinations.spec.Direction
import com.ramcosta.composedestinations.spec.NavHostEngine
import com.ramcosta.composedestinations.utils.findDestination

/**
 * The engine the navigation runs on: the library's own, except that the back gesture plays the same
 * pop transitions as the back button, a screen's own style coming before the app's. The library's
 * engine leaves the navigation's own predictive defaults in place, which shrink the screen away
 * instead of sliding it out.
 */
@Composable
fun rememberAppNavHostEngine(): NavHostEngine {
    val base = rememberNavHostEngine()
    return remember(base) { AppNavHostEngine(base) }
}

private val NavBackStackEntry.ownStyle: DestinationStyle.Animated?
    get() = destination.route?.let { NavGraphs.root.findDestination(it) }?.style as? DestinationStyle.Animated

private class AppNavHostEngine(private val base: NavHostEngine) : NavHostEngine by base {

    @Composable
    override fun NavHost(
        modifier: Modifier,
        route: String,
        start: Direction,
        defaultTransitions: NavHostAnimatedDestinationStyle,
        navController: NavHostController,
        builder: NavGraphBuilder.() -> Unit
    ) = with(defaultTransitions) {
        val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> EnterTransition =
            { targetState.ownStyle?.popEnterTransition?.invoke(this) ?: popEnterTransition(this) }
        val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> ExitTransition =
            { initialState.ownStyle?.popExitTransition?.invoke(this) ?: popExitTransition(this) }
        NavHost(
            navController = navController,
            startDestination = start.route,
            modifier = modifier,
            contentAlignment = Alignment.Center,
            route = route,
            enterTransition = enterTransition,
            exitTransition = exitTransition,
            popEnterTransition = popEnterTransition,
            popExitTransition = popExitTransition,
            predictivePopEnterTransition = popEnter,
            predictivePopExitTransition = popExit,
            sizeTransform = sizeTransform,
            builder = builder
        )
    }
}
