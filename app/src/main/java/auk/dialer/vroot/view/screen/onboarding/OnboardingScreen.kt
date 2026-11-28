package auk.dialer.vroot.view.screen.onboarding

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.ContentTransform
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import auk.dialer.vroot.view.components.AukLogoTile
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukLeadingIconTile
import auk.dialer.vroot.view.components.AukListItemDefaults
import auk.dialer.vroot.view.theme.AukMaterialShapes
import auk.dialer.vroot.view.theme.AukMotion
import auk.dialer.vroot.view.theme.AukPlainStatusBar
import auk.dialer.vroot.view.theme.aukPolygonShape
import org.koin.compose.koinInject

/** The welcome screen's steps, in order, with what heads each: its title, what it is for, and its emblem (the app's logo when none). */
private enum class OnboardingStep(@StringRes val title: Int, @StringRes val description: Int, val icon: ImageVector?) {
    Welcome(R.string.onboarding_welcome_title, R.string.onboarding_welcome_description, null),
    Essentials(R.string.onboarding_essentials_title, R.string.onboarding_essentials_description, Icons.Outlined.Call),
    Colors(R.string.onboarding_colors_title, R.string.onboarding_colors_description, Icons.Outlined.Palette),
    Navigation(R.string.onboarding_navigation_title, R.string.onboarding_navigation_description, Icons.Outlined.Explore),
    CallScreen(R.string.onboarding_call_title, R.string.onboarding_call_description, Icons.Outlined.PhoneInTalk),
    Contacts(R.string.onboarding_contacts_title, R.string.onboarding_contacts_description, Icons.Outlined.Contacts),
    Options(R.string.onboarding_options_title, R.string.onboarding_options_description, Icons.Outlined.Tune),
    Ready(R.string.onboarding_ready_title, R.string.onboarding_ready_description, Icons.Outlined.Celebration)
}

/**
 * The first start: a short welcome, what the app needs to work, then a page per thing to make it
 * one's own, each showing it as it will look. Everything is already set to a default, so going
 * straight through is fine, and every choice stays in the settings.
 */
@Composable
fun OnboardingScreen(onFinished: () -> Unit) {
    val steps = OnboardingStep.entries
    val prefs = koinInject<PreferenceManager>()
    val activity = LocalActivity.current
    // The wallpaper's colours only reach a running app once it restarts, as in the settings.
    val dynamicAtStart = remember { prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, true) }
    val finish = {
        onFinished()
        if (prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, true) != dynamicAtStart) activity?.recreate()
    }
    // Saved, so turning the phone keeps the page; Back steps to the previous page instead of
    // leaving the app halfway through.
    var current by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = current > 0) { current-- }
    val isLast = current == steps.lastIndex

    AukPlainStatusBar()
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
            // The page's emblem and title share the top line with Skip, leaving the room below to the page.
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedContent(
                    targetState = current,
                    transitionSpec = { stepTransition(forward = targetState > initialState) },
                    modifier = Modifier.weight(1f),
                    label = "onboardingHeader"
                ) { index -> StepHeader(steps[index]) }
                // Kept in place on the last page, empty, so the title does not move.
                TextButton(onClick = finish, enabled = !isLast) {
                    Text(
                        text = if (isLast) "" else stringResource(R.string.onboarding_skip),
                        style = MaterialTheme.typography.labelLargeEmphasized
                    )
                }
            }

            AnimatedContent(
                targetState = current,
                transitionSpec = { stepTransition(forward = targetState > initialState) },
                modifier = Modifier.weight(1f),
                label = "onboardingStep"
            ) { index ->
                val step = steps[index]
                OnboardingPage(description = stringResource(step.description)) {
                    when (step) {
                        OnboardingStep.Welcome -> WelcomePage()
                        OnboardingStep.Essentials -> EssentialsPage()
                        OnboardingStep.Colors -> ColorsPage(dynamicAtStart)
                        OnboardingStep.Navigation -> NavigationPage()
                        OnboardingStep.CallScreen -> CallScreenPage()
                        OnboardingStep.Contacts -> ContactsPage()
                        OnboardingStep.Options -> OptionsPage()
                        OnboardingStep.Ready -> ReadyPage()
                    }
                }
            }

            StepFooter(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                back = {
                    if (current > 0) {
                        TextButton(onClick = { current-- }) {
                            Text(stringResource(R.string.action_back), style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                    }
                },
                indicator = { StepIndicator(current = current, count = steps.size) },
                next = {
                    Button(
                        onClick = { if (isLast) finish() else current++ },
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Text(
                            text = stringResource(
                                when {
                                    current == 0 -> R.string.onboarding_get_started
                                    isLast -> R.string.onboarding_finish
                                    else -> R.string.onboarding_next
                                }
                            ),
                            style = MaterialTheme.typography.labelLargeEmphasized
                        )
                    }
                }
            )
        }
    }
}

/** Pages slide the way the user goes. */
private fun stepTransition(forward: Boolean): ContentTransform =
    (slideInHorizontally { width -> if (forward) width / 4 else -width / 4 } + fadeIn()) togetherWith
        (slideOutHorizontally { width -> if (forward) -width / 4 else width / 4 } + fadeOut())

/** The step's emblem with its title beside it. */
@Composable
private fun StepHeader(step: OnboardingStep) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (step.icon == null) {
            AukLogoTile(size = EmblemSize)
        } else {
            Surface(
                modifier = Modifier.size(EmblemSize),
                shape = aukPolygonShape(AukMaterialShapes.Cookie9Sided),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(imageVector = step.icon, contentDescription = null, modifier = Modifier.size(28.dp))
                }
            }
        }
        Text(
            text = stringResource(step.title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Back, where the setup stands, and on. The dashes sit in the middle of the screen, or as near
 * as the buttons beside them leave room for, so a long button label never runs over them.
 */
@Composable
private fun StepFooter(
    back: @Composable () -> Unit,
    indicator: @Composable () -> Unit,
    next: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val gap = with(LocalDensity.current) { 12.dp.roundToPx() }
    Layout(contents = listOf(back, indicator, next), modifier = modifier) { (backM, indicatorM, nextM), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val nextP = nextM.firstOrNull()?.measure(loose)
        val backP = backM.firstOrNull()?.measure(loose)
        val indicatorP = indicatorM.first().measure(loose)
        val width = constraints.maxWidth
        val height = maxOf(nextP?.height ?: 0, backP?.height ?: 0, indicatorP.height)
        val from = (backP?.width ?: 0) + gap
        val to = width - (nextP?.width ?: 0) - gap - indicatorP.width
        val centred = (width - indicatorP.width) / 2
        val x = if (from <= to) centred.coerceIn(from, to) else (from + to) / 2
        layout(width, height) {
            backP?.placeRelative(0, (height - backP.height) / 2)
            indicatorP.placeRelative(x, (height - indicatorP.height) / 2)
            nextP?.placeRelative(width - nextP.width, (height - nextP.height) / 2)
        }
    }
}

/** One dash per step, the current one long, those done in the accent. */
@Composable
private fun StepIndicator(current: Int, count: Int, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { index ->
            val width by animateDpAsState(
                targetValue = if (index == current) 24.dp else 8.dp,
                animationSpec = AukMotion.shapeMorph(),
                label = "stepWidth"
            )
            Box(
                modifier = Modifier
                    .size(width = width, height = 8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        if (index <= current) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    )
            )
        }
    }
}

/** A page: a line saying what it is for, then what it offers. Scrolls when the screen is too short for it. */
@Composable
private fun OnboardingPage(description: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = description,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content
        )
    }
}

private val EmblemSize = 48.dp

/** A line to read, not to tap: an icon, what it is about and a word on it. */
@Composable
internal fun InfoRow(icon: ImageVector, title: String, supporting: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AukLeadingIconTile(icon = icon)
        Column {
            Text(text = title, style = AukListItemDefaults.headlineStyle())
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
