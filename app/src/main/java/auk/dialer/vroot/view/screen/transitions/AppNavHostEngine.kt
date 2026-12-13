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
import com.ramcosta.composedestinations.rememberNavHostEngine
import com.ramcosta.composedestinations.spec.Direction
import com.ramcosta.composedestinations.spec.NavHostEngine

/**
 * The engine the navigation runs on: the library's own, except that going back plays the style's
 * pop transitions, back gesture included. The library's engine leaves the navigation's own
 * predictive defaults in place, which shrink the screen away instead of sliding it out.
 */
@Composable
fun rememberAppNavHostEngine(): NavHostEngine {
    val base = rememberNavHostEngine()
    return remember(base) { AppNavHostEngine(base) }
}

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
            { popEnterTransition(this) }
        val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> ExitTransition =
            { popExitTransition(this) }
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
