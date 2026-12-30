package auk.dialer.vroot.view.screen.settings

import auk.dialer.vroot.view.components.rememberSettingsListState
import auk.dialer.vroot.view.components.AukScaffold
import auk.dialer.vroot.view.components.aukSliderColors
import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.outlined.*
import auk.dialer.vroot.view.components.SheetFromBottomIcon
import auk.dialer.vroot.view.components.SheetFromTopIcon
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukColorListItem
import auk.dialer.vroot.view.components.AukColorSelectListItem
import auk.dialer.vroot.view.components.AukColorSwatch
import auk.dialer.vroot.view.components.AukDialog
import auk.dialer.vroot.view.components.AukDialogAction
import auk.dialer.vroot.view.components.AukDivider
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukListItemDefaults
import auk.dialer.vroot.view.components.AukSelectListItem
import auk.dialer.vroot.view.components.AukSliderListItem
import auk.dialer.vroot.view.components.AukSwitchListItem
import auk.dialer.vroot.view.components.ScrollToTopButton
import auk.dialer.vroot.view.components.scrollBackToTop
import auk.dialer.vroot.view.theme.DEFAULT_PRIMARY_COLOR
import auk.dialer.vroot.view.theme.aukDynamicColorScheme
import auk.dialer.vroot.view.theme.accentColorFromSeed
import auk.dialer.vroot.view.theme.KEY_CUSTOM_PRIMARY_COLOR
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.generated.destinations.BottomNavScreenDestination
import com.ramcosta.composedestinations.generated.destinations.NavigationStylesScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.math.roundToInt
import auk.dialer.vroot.view.theme.AUK_AVATAR_SHAPE_CIRCLE
import auk.dialer.vroot.view.theme.AUK_AVATAR_SHAPE_COOKIE
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding

private val RoundnessRange = 1f..32f
private const val RoundnessSteps = 7

@OptIn(ExperimentalMaterial3Api::class)
@Destination<RootGraph>
@Composable
fun InterfaceScreen(
    navigator: DestinationsNavigator
) {
    val prefs = koinInject<PreferenceManager>()
    val listState = rememberSettingsListState(SettingsPage.Interface)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val showButton by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 1 }
    }

    var dynamicColors by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, PreferenceManager.DEFAULT_DYNAMIC_COLORS)) }
    var amoledMode by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_AMOLED_MODE, false)) }
    var vividColors by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_VIVID_COLORS, true)) }
    var edgeToEdge by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_EDGE_TO_EDGE, false)) }
    var hideHeader by remember { mutableStateOf(prefs.hidesHeaderOnScroll()) }
    var barAccent by remember { mutableIntStateOf(prefs.barAccent()) }
    var defaultBottomBar by remember { mutableStateOf(prefs.getInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_RECENTS)) }
    var mergeFavorites by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_MERGE_FAVORITES_RECENTS, true)) }
    var glassEffect by remember { mutableStateOf(prefs.hasGlassEffect()) }
    var sideMenu by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU, false)) }
    var sideMenuSwipe by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_SIDE_MENU_SWIPE, false)) }
    var transitionStyle by remember { mutableStateOf(prefs.getInt(PreferenceManager.KEY_TRANSITION_STYLE, 0)) }
    var sheetPosition by remember { mutableStateOf(prefs.getInt(PreferenceManager.KEY_SORT_SHEET_POSITION, PreferenceManager.SHEET_POSITION_TOP)) }
    var customPrimaryColor by remember { mutableStateOf(prefs.getInt(KEY_CUSTOM_PRIMARY_COLOR, DEFAULT_PRIMARY_COLOR)) }
    var cardRoundness by remember { mutableStateOf(prefs.getInt(PreferenceManager.KEY_CARD_ROUNDNESS, 28)) }
    var settingsIconColors by remember { mutableIntStateOf(prefs.getInt(PreferenceManager.KEY_SETTINGS_ICON_COLORS, PreferenceManager.SETTINGS_ICON_COLORS_THEME)) }
    var settingsIconShape by remember { mutableIntStateOf(prefs.getInt(PreferenceManager.KEY_SETTINGS_ICON_SHAPE, PreferenceManager.SETTINGS_ICON_SHAPE_ROUNDED)) }
    var callButtonColor by remember { mutableIntStateOf(prefs.getInt(PreferenceManager.KEY_CALL_BUTTON_COLOR, 0)) }
    var showRoundnessDialog by rememberSaveable { mutableStateOf(false) }

    // One palette for both pickers: the launcher aliases already pin these
    // twenty Material colours, and the theme has no reason to offer others.
    // Each swatch shows the accent its seed gives, the colour the app and the icon really take.
    val palette = remember { LauncherIconManager.ICONS.map { (seed, _) -> seed to accentColorFromSeed(seed) } }
    val paletteColors = remember(palette) { palette.map { it.second } }
    val paletteNames = stringArrayResource(R.array.palette_color_names).toList()
    fun swatchOf(seed: Int): Color? = palette.firstOrNull { it.first == seed }?.second
    fun seedOf(swatch: Color): Int = palette.first { it.second == swatch }.first

    val launcherIconManager = koinInject<LauncherIconManager>()
    // Read from the package manager, not from the preference: only the enabled
    // alias says which icon is really on screen.
    var appIconColor by remember { mutableStateOf(launcherIconManager.currentColor()) }
    var pendingIconColor by rememberSaveable { mutableStateOf<Int?>(null) }
    var showIconColorDialog by rememberSaveable { mutableStateOf(false) }
    var applyColorToIcon by remember { mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_APPLY_COLOR_TO_ICON, false)) }
    // dynamicLightColorScheme/dynamicDarkColorScheme read Android's system dynamic-colour
    // resources, and that doesn't take effect live in the running process the way the app's
    // own colour math does, so switching to system colours needs the same close-and-reopen
    // flow as an icon change.
    var pendingDynamicColorChange by rememberSaveable { mutableStateOf(false) }

    val restartRequiredMessage = stringResource(R.string.settings_interface_restart_required)
    val restartActionLabel = stringResource(R.string.settings_interface_restart_action)

    fun showRestartPrompt() {
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = restartRequiredMessage,
                actionLabel = restartActionLabel,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                (context as? Activity)?.recreate()
            }
        }
    }

    // Picking the icon colour already in place would close the app for nothing.
    fun offerIconColorChange(target: Int) {
        if (launcherIconManager.isChangeNeeded(target)) {
            pendingIconColor = target
        }
    }

    val iconChangeFailedMessage = stringResource(R.string.app_icon_change_failed)

    // finishAffinity, not finish: the task was started from the alias being disabled, so its base
    // intent stops resolving and the next launch has to start clean.
    fun applyIconAndClose(color: Int) {
        launcherIconManager.apply(color) { applied ->
            if (applied) {
                appIconColor = color
                (context as? Activity)?.finishAffinity()
            } else {
                scope.launch { snackbarHostState.showSnackbar(iconChangeFailedMessage) }
            }
        }
    }

    // Snapped to the nearest of the twenty presets, same as a manual pick: the
    // icon has no continuous-colour variant to fall back to. Goes through the same
    // OEM mismatch correction as the theme itself, or the icon and the theme could
    // disagree on broken devices.
    fun nearestSystemIconColor(): Int =
        LauncherIconManager.nearestColor(aukDynamicColorScheme(context, darkTheme = false).primary.toArgb())

    fun setApplyColorToIcon(value: Boolean) {
        applyColorToIcon = value
        prefs.setBoolean(PreferenceManager.KEY_APPLY_COLOR_TO_ICON, value)
        // Turning this on is itself the moment the icon has to catch up with the colour already
        // in use, system or picked by hand: the picker only reports colours picked afterwards.
        if (value) {
            when {
                dynamicColors -> offerIconColorChange(nearestSystemIconColor())
                else -> offerIconColorChange(LauncherIconManager.nearestColor(customPrimaryColor))
            }
        }
    }

    val transitionOptions = listOf(
        stringResource(R.string.option_standard) to 0,
        stringResource(R.string.settings_interface_transition_zoom) to 1,
        stringResource(R.string.settings_interface_transition_fade) to 2,
        stringResource(R.string.settings_interface_transition_none) to 3
    )
    val settingsIconColorOptions = listOf(
        stringResource(R.string.number_tag_color_default) to PreferenceManager.SETTINGS_ICON_COLORS_THEME,
        stringResource(R.string.settings_interface_settings_icon_colors_section) to PreferenceManager.SETTINGS_ICON_COLORS_SECTION
    )
    val settingsIconShapeOptions = listOf(
        stringResource(R.string.settings_interface_settings_icon_shape_rounded) to PreferenceManager.SETTINGS_ICON_SHAPE_ROUNDED
    ) + avatarShapeOptions().filter { it.second == AUK_AVATAR_SHAPE_CIRCLE || it.second == AUK_AVATAR_SHAPE_COOKIE }
    val sheetPositionOptions = listOf(
        stringResource(R.string.settings_interface_sheet_top) to PreferenceManager.SHEET_POSITION_TOP,
        stringResource(R.string.settings_interface_sheet_bottom) to PreferenceManager.SHEET_POSITION_BOTTOM
    )
    val bottomBarOptions = listOf(
        stringResource(R.string.nav_recents) to PreferenceManager.TAB_RECENTS,
        stringResource(R.string.nav_favorites) to PreferenceManager.TAB_FAVORITES,
        stringResource(R.string.nav_contacts) to PreferenceManager.TAB_CONTACTS,
        stringResource(R.string.nav_voicemail) to PreferenceManager.TAB_VOICEMAIL,
        stringResource(R.string.nav_recordings) to PreferenceManager.TAB_RECORDINGS
    )

    AukScaffold(
        settingsIconStyle = rememberSettingsIconStyle(SettingsPage.Interface),
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                title = { AukTopBarTitle(stringResource(R.string.settings_interface_title)) },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ScrollToTopButton(
                visible = showButton,
                onClick = {
                    scope.launch { listState.scrollBackToTop() }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding.aukExceptBottom()).fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = aukScrollContentPadding(16.dp, padding),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                item {
                    AukExpressiveCard(title = stringResource(R.string.settings_group_color)) {
                        AukColorSelectListItem(
                            headline = stringResource(R.string.settings_interface_primary_color),
                            supporting = stringResource(R.string.settings_interface_primary_color_supporting),
                            leadingIcon = Icons.Outlined.ColorLens,
                            colors = paletteColors,
                            colorNames = paletteNames,
                            selectedColor = if (dynamicColors) {
                                null
                            } else {
                                swatchOf(customPrimaryColor)
                            },
                            onColorSelected = { color ->
                                dynamicColors = false
                                prefs.setBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, false)
                                customPrimaryColor = seedOf(color)
                                prefs.setInt(KEY_CUSTOM_PRIMARY_COLOR, customPrimaryColor)
                                if (applyColorToIcon) {
                                    offerIconColorChange(LauncherIconManager.nearestColor(customPrimaryColor))
                                }
                            },
                            contentBeforeGrid = { onSelect ->
                                PaletteExtraOption(
                                    label = stringResource(R.string.settings_interface_material_you),
                                    selected = dynamicColors,
                                    onClick = {
                                        pendingDynamicColorChange = true
                                        onSelect()
                                    }
                                )
                            },
                            contentAfterGrid = {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.medium)
                                        .clickable { setApplyColorToIcon(!applyColorToIcon) }
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = applyColorToIcon,
                                        onCheckedChange = { checked -> setApplyColorToIcon(checked) }
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_interface_apply_color_to_icon),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        )

                        if (!applyColorToIcon) {
                            AukDivider(Modifier.padding(horizontal = 16.dp))
                            AukColorListItem(
                                headline = stringResource(R.string.settings_interface_app_icon_color),
                                supporting = stringResource(R.string.settings_interface_app_icon_color_supporting),
                                leadingIcon = ImageVector.vectorResource(id = R.drawable.ic_color_filter),
                                selectedColor = iconSwatchOf(appIconColor),
                                onClick = { showIconColorDialog = true }
                            )
                        }

                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukSwitchListItem(
                            headline = stringResource(R.string.settings_interface_vivid_colors),
                            supporting = stringResource(R.string.settings_interface_vivid_colors_supporting),
                            leadingIcon = Icons.Outlined.InvertColors,
                            checked = vividColors,
                            onCheckedChange = {
                                vividColors = it
                                prefs.setBoolean(PreferenceManager.KEY_VIVID_COLORS, it)
                            }
                        )

                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukSelectListItem(
                            headline = stringResource(R.string.settings_interface_settings_icon_colors),
                            supporting = stringResource(R.string.settings_interface_settings_icon_colors_supporting),
                            leadingIcon = Icons.Outlined.FormatPaint,
                            options = settingsIconColorOptions,
                            selectedValue = settingsIconColors,
                            onValueChange = {
                                settingsIconColors = it
                                prefs.setInt(PreferenceManager.KEY_SETTINGS_ICON_COLORS, it)
                            },
                            preview = { value -> SettingsIconColorsPreview(value) }
                        )

                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukColorSelectListItem(
                            headline = stringResource(R.string.settings_interface_call_button_color),
                            supporting = stringResource(R.string.settings_interface_call_button_color_supporting),
                            leadingIcon = Icons.Outlined.Call,
                            colors = paletteColors,
                            colorNames = paletteNames,
                            selectedColor = swatchOf(callButtonColor),
                            onColorSelected = { color ->
                                callButtonColor = seedOf(color)
                                prefs.setInt(PreferenceManager.KEY_CALL_BUTTON_COLOR, callButtonColor)
                            },
                            contentBeforeGrid = { onSelect ->
                                PaletteExtraOption(
                                    label = stringResource(R.string.number_tag_color_default),
                                    selected = callButtonColor == 0,
                                    onClick = {
                                        callButtonColor = 0
                                        prefs.setInt(PreferenceManager.KEY_CALL_BUTTON_COLOR, 0)
                                        onSelect()
                                    }
                                )
                            }
                        )

                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukSwitchListItem(
                            headline = stringResource(R.string.settings_interface_amoled),
                            supporting = stringResource(R.string.settings_interface_amoled_supporting),
                            leadingIcon = Icons.Outlined.DarkMode,
                            checked = amoledMode,
                            onCheckedChange = {
                                amoledMode = it
                                prefs.setBoolean(PreferenceManager.KEY_AMOLED_MODE, it)
                            }
                        )

                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukSwitchListItem(
                            headline = stringResource(R.string.settings_interface_edge_to_edge),
                            supporting = stringResource(R.string.settings_interface_edge_to_edge_supporting),
                            leadingIcon = Icons.Outlined.Fullscreen,
                            checked = edgeToEdge,
                            onCheckedChange = {
                                edgeToEdge = it
                                prefs.setBoolean(PreferenceManager.KEY_EDGE_TO_EDGE, it)
                                // Follows edge to edge until it is set on its own.
                                hideHeader = prefs.hidesHeaderOnScroll()
                            }
                        )

                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukSwitchListItem(
                            headline = stringResource(R.string.settings_interface_hide_header),
                            supporting = stringResource(R.string.settings_interface_hide_header_supporting),
                            leadingIcon = Icons.Outlined.VerticalAlignTop,
                            checked = hideHeader,
                            onCheckedChange = {
                                hideHeader = it
                                prefs.setBoolean(PreferenceManager.KEY_HIDE_HEADER_ON_SCROLL, it)
                            }
                        )

                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukSliderListItem(
                            headline = stringResource(R.string.settings_interface_bar_accent),
                            supporting = stringResource(R.string.settings_interface_bar_accent_supporting),
                            leadingIcon = Icons.Outlined.FormatColorFill,
                            value = barAccent,
                            max = PreferenceManager.BAR_ACCENT_MAX,
                            valueLabel = if (barAccent == 0) {
                                stringResource(R.string.settings_interface_bar_accent_none)
                            } else {
                                barAccent.toString()
                            },
                            onValueChange = {
                                barAccent = it
                                prefs.setInt(PreferenceManager.KEY_BAR_ACCENT, it)
                            }
                        )
                    }
                }

                item {
                    AvatarSettingsCard()
                }

                item {
                    AukExpressiveCard(title = stringResource(R.string.settings_group_shape_motion)) {
                        AukListItem(
                            headline = stringResource(R.string.settings_interface_card_roundness),
                            supporting = stringResource(R.string.settings_interface_card_roundness_supporting),
                            leadingIcon = Icons.Outlined.RoundedCorner,
                            onClick = { showRoundnessDialog = true },
                            trailingContent = {
                                CardRoundnessPreview(cardRoundness)
                                Spacer(modifier = Modifier.width(AukListItemDefaults.TrailingSpacing))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.content_desc_select_option),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(AukListItemDefaults.TrailingIconSize)
                                )
                            }
                        )
                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukSelectListItem(
                            headline = stringResource(R.string.settings_interface_settings_icon_shape),
                            supporting = stringResource(R.string.settings_interface_settings_icon_shape_supporting),
                            leadingIcon = Icons.Outlined.Category,
                            options = settingsIconShapeOptions,
                            selectedValue = settingsIconShape,
                            onValueChange = {
                                settingsIconShape = it
                                prefs.setInt(PreferenceManager.KEY_SETTINGS_ICON_SHAPE, it)
                            },
                            preview = { shape -> SettingsIconShapePreview(shape) }
                        )
                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukSelectListItem(
                            headline = stringResource(R.string.settings_interface_transition_animation),
                            supporting = stringResource(R.string.settings_interface_transition_animation_supporting),
                            leadingIcon = Icons.Outlined.Animation,
                            options = transitionOptions,
                            selectedValue = transitionStyle,
                            onValueChange = {
                                transitionStyle = it
                                prefs.setInt(PreferenceManager.KEY_TRANSITION_STYLE, it)
                                showRestartPrompt()
                            },
                            preview = { value -> OptionIconPreview(transitionStyleIcon(value)) }
                        )
                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukSelectListItem(
                            headline = stringResource(R.string.settings_interface_sheet_position),
                            supporting = stringResource(R.string.settings_interface_sheet_position_supporting),
                            leadingIcon = if (sheetPosition == PreferenceManager.SHEET_POSITION_TOP) SheetFromTopIcon else SheetFromBottomIcon,
                            options = sheetPositionOptions,
                            selectedValue = sheetPosition,
                            onValueChange = {
                                sheetPosition = it
                                prefs.setInt(PreferenceManager.KEY_SORT_SHEET_POSITION, it)
                            },
                            preview = { value ->
                                OptionIconPreview(
                                    if (value == PreferenceManager.SHEET_POSITION_TOP) SheetFromTopIcon else SheetFromBottomIcon
                                )
                            }
                        )
                    }
                }

                item {
                    AukExpressiveCard(title = stringResource(R.string.settings_group_navigation)) {
                        AukSwitchListItem(
                            headline = stringResource(R.string.settings_interface_side_menu),
                            supporting = stringResource(R.string.settings_interface_side_menu_supporting),
                            leadingIcon = Icons.Outlined.Menu,
                            checked = sideMenu,
                            onCheckedChange = {
                                sideMenu = it
                                prefs.setBoolean(PreferenceManager.KEY_SIDE_MENU, it)
                            }
                        )
                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukSwitchListItem(
                            headline = stringResource(R.string.settings_interface_side_menu_swipe),
                            supporting = stringResource(R.string.settings_interface_side_menu_swipe_supporting),
                            leadingIcon = Icons.Outlined.SwipeRight,
                            checked = sideMenuSwipe,
                            enabled = sideMenu,
                            onCheckedChange = {
                                sideMenuSwipe = it
                                prefs.setBoolean(PreferenceManager.KEY_SIDE_MENU_SWIPE, it)
                            }
                        )
                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukSelectListItem(
                            headline = stringResource(R.string.settings_interface_default_bottom_bar),
                            supporting = stringResource(R.string.settings_interface_default_bottom_bar_supporting),
                            leadingIcon = Icons.Outlined.SpaceDashboard,
                            options = bottomBarOptions,
                            selectedValue = defaultBottomBar,
                            onValueChange = {
                                defaultBottomBar = it
                                prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, it)
                            },
                            preview = { value -> OptionIconPreview(defaultTabIcon(value)) }
                        )
                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukListItem(
                            headline = stringResource(R.string.settings_bottom_nav_title),
                            supporting = stringResource(R.string.settings_bottom_nav_supporting),
                            leadingIcon = Icons.Outlined.SwapHoriz,
                            onClick = { navigator.navigate(BottomNavScreenDestination) }
                        )
                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        AukListItem(
                            headline = stringResource(R.string.settings_navigation_styles),
                            supporting = stringResource(R.string.settings_navigation_styles_summary),
                            leadingIcon = Icons.Outlined.DashboardCustomize,
                            onClick = { navigator.navigate(NavigationStylesScreenDestination) }
                        )
                        AukDivider(Modifier.padding(horizontal = 16.dp))
                        if (PreferenceManager.isGlassPossible) {
                            AukSwitchListItem(
                                headline = stringResource(R.string.settings_interface_glass_effect),
                                supporting = stringResource(R.string.settings_interface_glass_effect_supporting),
                                leadingIcon = Icons.Outlined.BlurOn,
                                checked = glassEffect,
                                onCheckedChange = {
                                    glassEffect = it
                                    prefs.setGlassEffect(it)
                                    barAccent = prefs.barAccent()
                                }
                            )
                            AukDivider(Modifier.padding(horizontal = 16.dp))
                        }
                        AukSwitchListItem(
                            headline = stringResource(R.string.settings_interface_merge_favorites),
                            supporting = stringResource(R.string.settings_interface_merge_favorites_supporting),
                            leadingIcon = Icons.Outlined.Star,
                            checked = mergeFavorites,
                            onCheckedChange = {
                                mergeFavorites = it
                                prefs.setBoolean(PreferenceManager.KEY_MERGE_FAVORITES_RECENTS, it)
                            }
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(100.dp)) }
            }

            if (showRoundnessDialog) {
                CardRoundnessDialog(
                    value = cardRoundness,
                    onValueChange = { cardRoundness = it },
                    onValueChangeFinished = {
                        prefs.setInt(PreferenceManager.KEY_CARD_ROUNDNESS, cardRoundness)
                    },
                    onDismissRequest = { showRoundnessDialog = false }
                )
            }

            if (showIconColorDialog) {
                IconColorDialog(
                    selected = appIconColor,
                    onConfirm = { color ->
                        showIconColorDialog = false
                        offerIconColorChange(color)
                    },
                    onDismissRequest = { showIconColorDialog = false }
                )
            }

            // Confirm before acting: applying the icon closes the app, and doing
            // that straight off a colour tap reads like a crash.
            pendingIconColor?.let { target ->
                AppRestartDialog(
                    title = stringResource(R.string.app_icon_change_title),
                    message = stringResource(R.string.app_icon_change_message),
                    iconColor = target,
                    onConfirm = {
                        pendingIconColor = null
                        applyIconAndClose(target)
                    },
                    onDismissRequest = { pendingIconColor = null }
                )
            }

            // System colours come from an Android API that doesn't pick up live in the
            // running process, so this needs the same close-and-reopen flow as an icon change.
            if (pendingDynamicColorChange) {
                // Folded into this same close instead of a second confirm dialog: the checkbox is
                // already the user's consent to change the icon too.
                val iconTarget = if (applyColorToIcon) {
                    nearestSystemIconColor().takeIf { launcherIconManager.isChangeNeeded(it) }
                } else {
                    null
                }
                AppRestartDialog(
                    title = stringResource(R.string.theme_color_change_title),
                    message = stringResource(R.string.theme_color_change_message),
                    iconColor = iconTarget ?: appIconColor,
                    onConfirm = {
                        pendingDynamicColorChange = false
                        dynamicColors = true
                        prefs.setBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, true)
                        if (iconTarget != null) {
                            applyIconAndClose(iconTarget)
                        } else {
                            (context as? Activity)?.finishAffinity()
                        }
                    },
                    onDismissRequest = { pendingDynamicColorChange = false }
                )
            }
        }
    }
}

@Composable
private fun CardRoundnessDialog(
    value: Int,
    onValueChange: (Int) -> Unit,
    onValueChangeFinished: () -> Unit,
    onDismissRequest: () -> Unit
) {
    AukDialog(
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.settings_interface_card_roundness),
        icon = Icons.Outlined.RoundedCorner,
        supportingText = stringResource(R.string.settings_interface_card_roundness_supporting),
        confirmAction = AukDialogAction(
            label = stringResource(R.string.action_done),
            onClick = onDismissRequest
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp),
            shape = RoundedCornerShape(value.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.settings_interface_card_roundness_value, value),
                    style = MaterialTheme.typography.titleMediumEmphasized
                )
            }
        }
        Slider(
            value = value.toFloat().coerceIn(RoundnessRange),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = RoundnessRange,
            steps = RoundnessSteps,
            onValueChangeFinished = onValueChangeFinished,
            modifier = Modifier.fillMaxWidth(),
            colors = aukSliderColors()
        )
    }
}

/** A choice that is no palette colour, ahead of the swatches: the theme's own colour, Material You. */
@Composable
private fun ColumnScope.PaletteExtraOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AukColorSwatch(
            color = MaterialTheme.colorScheme.secondaryContainer,
            selected = selected,
            icon = Icons.Outlined.Palette,
            onClick = onClick,
            name = label
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    AukDivider()
}

@Composable
private fun OptionIconPreview(icon: ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(28.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun transitionStyleIcon(style: Int): ImageVector = when (style) {
    1 -> Icons.AutoMirrored.Outlined.CompareArrows
    2 -> Icons.Outlined.AutoAwesome
    3 -> Icons.Outlined.Block
    else -> Icons.Outlined.Animation
}

private fun defaultTabIcon(tab: Int): ImageVector = when (tab) {
    PreferenceManager.TAB_FAVORITES -> Icons.Outlined.Star
    PreferenceManager.TAB_CONTACTS -> Icons.Outlined.Person
    PreferenceManager.TAB_VOICEMAIL -> Icons.Outlined.Voicemail
    PreferenceManager.TAB_RECORDINGS -> Icons.Outlined.Mic
    else -> Icons.Outlined.History
}
