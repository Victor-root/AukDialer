package auk.dialer.vroot.view.screen.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
    val dynamicAtStart = remember { prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, PreferenceManager.DEFAULT_DYNAMIC_COLORS) }
    val finish = {
        onFinished()
        if (prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, PreferenceManager.DEFAULT_DYNAMIC_COLORS) != dynamicAtStart) activity?.recreate()
    }
    // Saved, so turning the phone keeps the page; Back steps to the previous page instead of
    // leaving the app halfway through.
    var current by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = current > 0) { current-- }
    val isLast = current == steps.lastIndex

    AukPlainStatusBar()
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
            AnimatedContent(
                targetState = current,
                transitionSpec = { stepTransition(forward = targetState > initialState) },
                modifier = Modifier.weight(1f),
                label = "onboardingStep"
            ) { index ->
                val step = steps[index]
                // Skip belongs to the page: it scrolls away with it rather than staying over its text.
                OnboardingPage(step = step, onSkip = if (index == steps.lastIndex) null else finish) {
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
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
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

/** The step's emblem: the app's logo on the welcome, a shaped icon after. */
@Composable
private fun StepEmblem(step: OnboardingStep, size: Dp) {
    if (step.icon == null) {
        AukLogoTile(size = size)
    } else {
        Surface(
            modifier = Modifier.size(size),
            shape = aukPolygonShape(AukMaterialShapes.Cookie9Sided),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(imageVector = step.icon, contentDescription = null, modifier = Modifier.size(size * 0.45f))
            }
        }
    }
}

/** Skip, at the end of the page's top line. */
@Composable
private fun SkipButton(onSkip: () -> Unit, modifier: Modifier = Modifier) {
    // Its text lines up with the page's edge rather than the button's own padding.
    TextButton(onClick = onSkip, modifier = modifier.offset(x = 12.dp)) {
        Text(stringResource(R.string.onboarding_skip), style = MaterialTheme.typography.labelLargeEmphasized)
    }
}

/** The emblem centred, under Skip, with the title and description beneath it. */
@Composable
private fun TallHeader(step: OnboardingStep, onSkip: (() -> Unit)?) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.fillMaxWidth().height(SkipHeight), contentAlignment = Alignment.CenterEnd) {
            onSkip?.let { SkipButton(it) }
        }
        StepEmblem(step, size = 80.dp)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(step.title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(step.description),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 480.dp)
        )
    }
}

/** The emblem and title on Skip's line, the description under them: leaves the room to the page. */
@Composable
private fun CompactHeader(step: OnboardingStep, onSkip: (() -> Unit)?) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = SkipHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            StepEmblem(step, size = 48.dp)
            Text(
                text = stringResource(step.title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            onSkip?.let { SkipButton(it) }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(step.description),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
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
            // Read while laying out, so its frames resize the dash without composing the row again.
            val width = animateDpAsState(
                targetValue = if (index == current) 24.dp else 8.dp,
                animationSpec = AukMotion.shapeMorph(),
                label = "stepWidth"
            )
            Box(
                modifier = Modifier
                    .layout { measurable, _ ->
                        val size = Constraints.fixed(width.value.roundToPx(), 8.dp.roundToPx())
                        val placeable = measurable.measure(size)
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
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
 * A page under its header: the large, centred one when everything fits on the screen with it,
 * the compact one otherwise. Scrolls when even that is too tall.
 */
@Composable
private fun OnboardingPage(step: OnboardingStep, onSkip: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    BoxWithConstraints(modifier = Modifier.fillMaxSize().fadingEdges(scroll)) {
        val viewport = constraints.maxHeight
        Layout(
            contents = listOf(
                { TallHeader(step, onSkip) },
                { CompactHeader(step, onSkip) },
                {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        content = content
                    )
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(start = 24.dp, end = 24.dp, top = PageTopPadding, bottom = 16.dp)
        ) { (tallMeasurables, compactMeasurables, bodyMeasurables), constraints ->
            val width = minOf(constraints.maxWidth, PageMaxWidth.roundToPx())
            val fixedWidth = Constraints.fixedWidth(width)
            val body = bodyMeasurables.first().measure(fixedWidth)
            val gap = 20.dp.roundToPx()
            val padding = (PageTopPadding + 16.dp).roundToPx()
            val tall = tallMeasurables.first().measure(fixedWidth)
            val header = if (padding + tall.height + gap + body.height <= viewport) tall
            else compactMeasurables.first().measure(fixedWidth)
            val x = (constraints.maxWidth - width) / 2
            layout(constraints.maxWidth, header.height + gap + body.height) {
                header.place(x, 0)
                body.place(x, header.height + gap)
            }
        }
    }
}

/**
 * Fades the page out where it is cut, at the top once scrolled and at the bottom above the
 * buttons while there is more below, rather than slicing through what it shows. Read while
 * drawing, so scrolling only redraws it.
 */
private fun Modifier.fadingEdges(scroll: ScrollState): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = PageFadeHeight.toPx()
        if (scroll.canScrollBackward) {
            drawRect(
                brush = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, endY = fade),
                size = Size(size.width, fade),
                blendMode = BlendMode.DstIn
            )
        }
        if (scroll.canScrollForward) {
            drawRect(
                brush = Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - fade, endY = size.height),
                topLeft = Offset(0f, size.height - fade),
                size = Size(size.width, fade),
                blendMode = BlendMode.DstIn
            )
        }
    }

private val PageFadeHeight = 32.dp

private val PageTopPadding = 12.dp
private val PageMaxWidth = 560.dp

/** A text button's height, which Skip's line takes. */
private val SkipHeight = 48.dp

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
