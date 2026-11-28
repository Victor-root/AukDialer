package auk.dialer.vroot.view.screen.onboarding

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.text.style.TextAlign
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

/** The welcome screen's steps, in order. */
private enum class OnboardingStep { Welcome, Essentials, Colors, Navigation, CallScreen, Contacts, Options, Ready }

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
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                // Kept in place on the last page, empty, so the page does not move.
                TextButton(onClick = finish, enabled = !isLast) {
                    Text(
                        text = if (isLast) "" else stringResource(R.string.onboarding_skip),
                        style = MaterialTheme.typography.labelLargeEmphasized
                    )
                }
            }

            AnimatedContent(
                targetState = current,
                transitionSpec = {
                    val forward = targetState > initialState
                    (slideInHorizontally { width -> if (forward) width / 4 else -width / 4 } + fadeIn()) togetherWith
                        (slideOutHorizontally { width -> if (forward) -width / 4 else width / 4 } + fadeOut())
                },
                modifier = Modifier.weight(1f),
                label = "onboardingStep"
            ) { index ->
                when (steps[index]) {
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

            // Back, where the setup stands, and on: the dashes stay centred whether Back shows or not.
            Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                if (current > 0) {
                    TextButton(onClick = { current-- }, modifier = Modifier.align(Alignment.CenterStart)) {
                        Text(stringResource(R.string.action_back), style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                }
                StepIndicator(current = current, count = steps.size)
                Button(
                    onClick = { if (isLast) finish() else current++ },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.height(52.dp).align(Alignment.CenterEnd)
                ) {
                    Text(
                        text = stringResource(
                            when {
                                current == 0 -> R.string.onboarding_get_started
                                isLast -> R.string.onboarding_finish
                                else -> R.string.onboarding_next
                            }
                        ),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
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

/**
 * A page: its emblem, title and a line saying what it is for, then what it offers. Scrolls when
 * the screen is too short for it.
 */
@Composable
internal fun OnboardingPage(
    title: String,
    description: String,
    icon: ImageVector? = null,
    emblem: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            emblem != null -> emblem()
            icon != null -> Surface(
                modifier = Modifier.size(EmblemSize),
                shape = aukPolygonShape(AukMaterialShapes.Cookie9Sided),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(36.dp))
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 480.dp)
        )
        Spacer(modifier = Modifier.height(20.dp))
        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content
        )
    }
}

internal val EmblemSize = 80.dp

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
