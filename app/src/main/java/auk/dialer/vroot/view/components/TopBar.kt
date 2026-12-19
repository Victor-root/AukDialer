package auk.dialer.vroot.view.components

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.filled.Menu
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import auk.dialer.vroot.view.theme.LocalPlainBars
import auk.dialer.vroot.view.theme.readableOn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.theme.LocalHeaderColor
import auk.dialer.vroot.view.theme.LocalOnHeaderColor
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import com.ramcosta.composedestinations.generated.destinations.SettingsScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import com.ramcosta.composedestinations.navigation.EmptyDestinationsNavigator
import org.koin.compose.koinInject

private val TopBarActionButtonSize = 44.dp
private const val SearchRevealMillis = 300

/** What the header keeps under the title row of a tab whose filter row is hidden. */
private val HiddenFiltersGap = 8.dp

/**
 * The tabs' header: the section's [title] and its actions. The magnifier unrolls a search field over
 * the whole row from the right edge, and rolls it back the same way; the screen shows the results
 * while [search] is open. Where the tab has [filters], the filter button shows and hides them under
 * the title row.
 */
@Composable
fun TopBar(
    navigator: DestinationsNavigator,
    title: String,
    search: HeaderSearchState,
    filters: (@Composable () -> Unit)? = null,
    onMenuClick: (() -> Unit)? = null,
    style: Int = PreferenceManager.TOP_BAR_ATTACHED
) {
    val prefs = koinInject<PreferenceManager>()
    val filtersVisible by prefs.showHeaderFilters.collectAsState()
    val hasFilters = filters != null
    val preview = navigator === EmptyDestinationsNavigator
    // Under the row: the filter row, or the gap it leaves when hidden, or 12dp on a tab without one.
    val inGlassHeader = LocalInGlassHeader.current
    val compact = style != PreferenceManager.TOP_BAR_ATTACHED
    val actionSize = if (compact) 48.dp else TopBarActionButtonSize
    val rowPadding = if (compact) {
        PaddingValues(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
    } else if (inGlassHeader) {
        PaddingValues(start = if (onMenuClick == null) 20.dp else 10.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)
    } else {
        PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (hasFilters) 4.dp else 12.dp)
    }
    val rowAlpha by rememberHeaderRowAlpha(search, compact)

    val searchPadding = if (inGlassHeader && !compact) PaddingValues(10.dp) else rowPadding

    val header: @Composable () -> Unit = {
        AukAccentHeader {
            Box {
                HeaderRow(
                    title = title,
                    compact = compact,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (compact && search.expanded) Modifier.outOfReach() else Modifier)
                        .graphicsLayer { alpha = rowAlpha }
                        .padding(rowPadding),
                    menu = {
                        // With the side menu, the button that opens it.
                        onMenuClick?.let {
                            TopBarAction(
                                icon = Icons.Default.Menu,
                                size = actionSize,
                                contentDescription = stringResource(R.string.content_desc_open_menu),
                                onClick = it
                            )
                        }
                    }
                ) {
                    TopBarAction(
                        icon = Icons.Default.Search,
                        size = actionSize,
                        contentDescription = stringResource(R.string.top_bar_search_placeholder),
                        onClick = { if (!preview) search.open() }
                    )

                    if (hasFilters) {
                        Surface(
                            onClick = {
                                if (!preview) prefs.setShowHeaderFilters(!filtersVisible)
                            },
                            modifier = Modifier.size(actionSize),
                            shape = CircleShape,
                            color = if (filtersVisible) MaterialTheme.colorScheme.primary else Color.Transparent,
                            contentColor = if (filtersVisible) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                LocalOnHeaderColor.current
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (filtersVisible) Icons.Default.FilterAltOff else Icons.Default.FilterAlt,
                                    contentDescription = stringResource(
                                        if (filtersVisible) R.string.content_desc_hide_filters else R.string.content_desc_show_filters
                                    )
                                )
                            }
                        }
                    }

                    // With the side menu, Settings is in the menu.
                    if (onMenuClick == null) {
                        TopBarAction(
                            icon = Icons.Default.Tune,
                            size = actionSize,
                            contentDescription = stringResource(R.string.settings_title),
                            onClick = { navigator.navigate(SettingsScreenDestination) }
                        )
                    }
                }

                if (search.expanded) TouchBlocker()
                HeaderSearchReveal(
                    search = search,
                    placeholder = stringResource(R.string.search_contacts_placeholder),
                    padding = searchPadding,
                    actionSize = actionSize,
                    modifier = Modifier.align(Alignment.TopEnd)
                )
            }
        }
        if (filters != null) HeaderFilters(filtersVisible && !search.expanded, compact, filters)
    }

    if (!compact || inGlassHeader) {
        Column { header() }
    } else {
        val minimal = style == PreferenceManager.TOP_BAR_MINIMAL
        val colors = MaterialTheme.colorScheme
        val background = if (minimal) colors.background else glassBarTint()
        Box(Modifier.background(colors.background)) {
            StatusBarBand()
            val panel = if (minimal) Modifier else Modifier
                .padding(horizontal = MainPageSideMargin, vertical = 8.dp)
                .clip(RoundedCornerShape(32.dp))
            Column(
                Modifier.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
                    .then(panel).background(background)
            ) {
                CompositionLocalProvider(
                    LocalHeaderColor provides background,
                    LocalOnHeaderColor provides if (minimal) colors.onBackground else readableOn(background),
                    LocalPlainBars provides (minimal || LocalPlainBars.current),
                    content = header
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeaderRow(
    title: String,
    compact: Boolean,
    modifier: Modifier,
    menu: @Composable () -> Unit,
    actions: @Composable () -> Unit
) {
    if (!compact) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            menu()
            AukTopBarTitle(title, Modifier.weight(1f), MaterialTheme.typography.titleLarge)
            actions()
        }
        return
    }

    // Measure the title with its trial badge. Move the actions together when they no longer fit.
    FlowRow(modifier, horizontalArrangement = Arrangement.SpaceBetween) {
        Row(
            Modifier.align(Alignment.CenterVertically).padding(end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            menu()
            AukTopBarTitle(
                title,
                Modifier.weight(1f, fill = false),
                MaterialTheme.typography.titleMedium,
                maxLines = Int.MAX_VALUE
            )
        }
        FlowRow(Modifier.align(Alignment.CenterVertically), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            actions()
        }
    }
}

/**
 * The header of a screen reached from another, with the tabs' search: the magnifier unrolls the same
 * field over the bar from its right edge, its buttons where the bar has its own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchTopAppBar(title: String, search: HeaderSearchState, placeholder: String, onBack: () -> Unit) {
    val rowAlpha by rememberHeaderRowAlpha(search)
    Box {
        TopAppBar(
            modifier = Modifier.graphicsLayer { alpha = rowAlpha },
            colors = aukAccentTopAppBarColors(),
            title = { AukTopBarTitle(title) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
            },
            actions = {
                IconButton(onClick = search::open) {
                    Icon(Icons.Default.Search, contentDescription = placeholder)
                }
            }
        )
        if (search.expanded) TouchBlocker()
        HeaderSearchReveal(
            search = search,
            placeholder = placeholder,
            padding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(TopAppBarDefaults.windowInsets)
        )
    }
}

/** The search field has no surface of its own on glass to cover the header's row with: the row fades instead. */
@Composable
private fun rememberHeaderRowAlpha(search: HeaderSearchState, compact: Boolean = false): State<Float> = animateFloatAsState(
    targetValue = if ((compact || LocalInGlassHeader.current) && search.expanded) 0f else 1f,
    animationSpec = tween(SearchRevealMillis / 2),
    label = "HeaderRowAlpha"
)

/** The search field, unrolled over the header row from its right edge while [search] is open. */
@Composable
private fun HeaderSearchReveal(
    search: HeaderSearchState,
    placeholder: String,
    padding: PaddingValues,
    modifier: Modifier,
    actionSize: Dp = TopBarActionButtonSize
) {
    AnimatedVisibility(
        visible = search.expanded,
        modifier = modifier,
        enter = expandHorizontally(animationSpec = tween(SearchRevealMillis), expandFrom = Alignment.End),
        exit = shrinkHorizontally(animationSpec = tween(SearchRevealMillis), shrinkTowards = Alignment.End)
    ) {
        HeaderSearchField(search = search, placeholder = placeholder, padding = padding, actionSize = actionSize)
    }
}

/**
 * The filter row under the header row. It unrolls from the gap it leaves when hidden and rolls back
 * into it, so the header grows and shrinks in one movement.
 */
@Composable
private fun HeaderFilters(visible: Boolean, compact: Boolean, filters: @Composable () -> Unit) {
    val hiddenGap = if (compact || LocalInGlassHeader.current) 0.dp else HiddenFiltersGap
    val gap = with(LocalDensity.current) { hiddenGap.roundToPx() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(LocalHeaderColor.current)
            .heightIn(min = hiddenGap)
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + expandVertically(initialHeight = { gap }),
            exit = fadeOut() + shrinkVertically(targetHeight = { gap })
        ) {
            filters()
        }
    }
}

/**
 * A plain IconButton carries Material's own 48dp minimum touch target, which quietly forced this row
 * back up to 56dp tall whatever height it asked for. Sized directly instead.
 */
@Composable
private fun TopBarAction(icon: ImageVector, contentDescription: String, size: Dp, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(size),
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = LocalOnHeaderColor.current
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(imageVector = icon, contentDescription = contentDescription)
        }
    }
}

/** The search row, on the header's own colour so it covers the row it unrolls over. */
@Composable
private fun HeaderSearchField(search: HeaderSearchState, placeholder: String, padding: PaddingValues, actionSize: Dp) {
    val onHeader = LocalOnHeaderColor.current
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // A fresh search opens the keyboard; coming back to one that already holds a query does not.
    LaunchedEffect(Unit) { if (search.query.isEmpty()) focusRequester.requestFocus() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(LocalHeaderColor.current)
            .padding(padding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TopBarAction(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            size = actionSize,
            contentDescription = stringResource(R.string.action_back),
            onClick = {
                focusManager.clearFocus()
                search.close()
            }
        )
        BasicTextField(
            value = search.query,
            onValueChange = { search.query = it },
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = onHeader),
            cursorBrush = SolidColor(onHeader),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            // Results follow the typing already: the keyboard's search key only puts the keyboard away.
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (search.query.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = onHeader.copy(alpha = 0.7f),
                            maxLines = 1
                        )
                    }
                    inner()
                }
            }
        )
        if (search.query.isNotEmpty()) {
            TopBarAction(
                icon = Icons.Default.Close,
                size = actionSize,
                contentDescription = stringResource(R.string.action_clear),
                onClick = { search.query = "" }
            )
        } else {
            Spacer(Modifier.size(actionSize))
        }
    }
}
