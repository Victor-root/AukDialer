package auk.dialer.vroot.view.theme

import android.os.Build
import android.app.WallpaperManager
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsEndWidth
import androidx.compose.foundation.layout.windowInsetsStartWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import auk.dialer.vroot.controller.util.PerfLog
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.LocalAukAvatarIcons
import auk.dialer.vroot.view.components.LocalAukAvatarStyle
import auk.dialer.vroot.view.components.LocalAukSurfaceStyle
import auk.dialer.vroot.view.components.rememberAukAvatarIcons
import auk.dialer.vroot.view.components.rememberAukAvatarStyle
import auk.dialer.vroot.view.components.rememberAukSurfaceStyle
import androidx.compose.ui.res.stringResource
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.LocalPrivacyMask
import auk.dialer.vroot.view.components.glassBarColors
import auk.dialer.vroot.controller.util.PrivacyMask
import auk.dialer.vroot.controller.util.LauncherIconManager
import org.koin.compose.koinInject
import kotlin.math.abs
import org.json.JSONObject

const val KEY_CUSTOM_PRIMARY_COLOR: String = "custom_primary_color"
/** The violet the app icon wears by default. */
val DEFAULT_PRIMARY_COLOR: Int = LauncherIconManager.DEFAULT_COLOR

// A hue gap this wide between the platform's dynamic scheme and the wallpaper's own
// dominant colour is past what harmonisation/tone mapping would ever produce from the
// same source, so it means the two disagree on what the wallpaper even is.
private const val OemHueMismatchDegrees = 60f
private const val OemColorSaturationFloor = 0.15f
private const val VividColorBrightnessFloor = 0.2f

/**
 * Some OEM skins (seen on ColorOS/OPPO) populate the system dynamic-colour resources
 * dynamicLightColorScheme/dynamicDarkColorScheme read from with a colour that has
 * stopped tracking the wallpaper entirely. WallpaperColors is the lower-level API
 * stock Android's own SystemUI derives those resources from in the first place, so
 * comparing against it catches the mismatch: close enough, and every correctly
 * behaving device already lands here, so the platform's own scheme is kept as is;
 * way off, and the scheme is rebuilt from the wallpaper's actual colour instead, with
 * the same seed-based generator as the manual picker.
 */
fun aukDynamicColorScheme(context: Context, darkTheme: Boolean): ColorScheme {
    // Android has no scheme of its own to give before 12.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return aukColorSchemeFromSeed(vividWallpaperColor(context) ?: DEFAULT_PRIMARY_COLOR, darkTheme)
    }
    val platformScheme = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val platformHsv = FloatArray(3)
    android.graphics.Color.colorToHSV(platformScheme.primary.toArgb(), platformHsv)
    // A colour picked in Wallpaper & style is meant to differ from the wallpaper's, and the platform's
    // scheme is then the right one.
    if (platformFollowsSystemRecord(context, platformHsv)) return platformScheme

    val wallpaperSeed = wallpaperColor(context) ?: return colorOsWallpaperColor(context)
        ?.let { aukColorSchemeFromSeed(it, darkTheme) }
        ?: platformScheme

    val wallpaperHsv = FloatArray(3)
    android.graphics.Color.colorToHSV(wallpaperSeed, wallpaperHsv)

    val hueGap = abs(platformHsv[0] - wallpaperHsv[0]).let { minOf(it, 360f - it) }
    val bothSaturated = platformHsv[1] > OemColorSaturationFloor && wallpaperHsv[1] > OemColorSaturationFloor

    return if (bothSaturated && hueGap > OemHueMismatchDegrees) {
        aukColorSchemeFromSeed(wallpaperSeed, darkTheme)
    } else {
        platformScheme
    }
}

/**
 * Where ColorOS keeps the wallpaper's colour, as "<ARGB int>&…&…". Its glass wallpaper effect is a
 * live wallpaper reporting no WallpaperColors at all, while the platform palette it leaves behind
 * stays on a stale blue: this record is then the only trace of the real colour, and is taken as it
 * is. Weighed against that stale palette, a wallpaper near blue, a violet say, would lose to it.
 */
private const val ColorOsWallpaperSeedKey = "wall_paper_seed_color"

/**
 * Where Android's Wallpaper & style records the colours it applied, as stock Android and LineageOS
 * do: where they come from ("preset" for one of its fixed colours, else the wallpaper) and the colour
 * picked. The user may pick any of the colours it draws from the wallpaper, not only the dominant one.
 */
private const val ThemeCustomizationKey = "theme_customization_overlay_packages"
private const val ColorSourceField = "android.theme.customization.color_source"
private const val ColorSourcePreset = "preset"
private const val SystemPaletteField = "android.theme.customization.system_palette"
private const val AccentColorField = "android.theme.customization.accent_color"

/**
 * Whether the platform's scheme is the one Wallpaper & style applied: a fixed colour it picked, or a
 * colour drawn from the wallpaper that the platform scheme is close to. Without such a record, as on
 * skins that keep their own, nothing says the platform's scheme can be trusted.
 */
private fun platformFollowsSystemRecord(context: Context, platformHsv: FloatArray): Boolean = runCatching {
    val record = Settings.Secure.getString(context.contentResolver, ThemeCustomizationKey)
        ?.let(::JSONObject) ?: return@runCatching false
    if (record.optString(ColorSourceField) == ColorSourcePreset) return@runCatching true
    val picked = listOf(SystemPaletteField, AccentColorField)
        .firstNotNullOfOrNull { record.optString(it).removePrefix("#").toLongOrNull(16)?.toInt() }
        ?: return@runCatching false
    val pickedHsv = FloatArray(3)
    android.graphics.Color.colorToHSV(picked or 0xFF000000.toInt(), pickedHsv)
    val hueGap = abs(platformHsv[0] - pickedHsv[0]).let { minOf(it, 360f - it) }
    // A colourless pick has no hue to compare.
    platformHsv[1] <= OemColorSaturationFloor || pickedHsv[1] <= OemColorSaturationFloor || hueGap <= OemHueMismatchDegrees
}.getOrDefault(false)

private fun wallpaperColor(context: Context): Int? = runCatching {
    WallpaperManager.getInstance(context)
        .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        ?.primaryColor
        ?.toArgb()
}.getOrNull()

/** The main colour of the wallpaper that is neither a grey nor almost black, as Android 12 picks it too. */
private fun vividWallpaperColor(context: Context): Int? = runCatching {
    val colors = WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
    listOfNotNull(colors?.primaryColor, colors?.secondaryColor, colors?.tertiaryColor)
        .map { it.toArgb() }
        .firstOrNull { color ->
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(color, hsv)
            hsv[1] > OemColorSaturationFloor && hsv[2] > VividColorBrightnessFloor
        }
}.getOrNull()

private fun colorOsWallpaperColor(context: Context): Int? = runCatching {
    Settings.System.getString(context.contentResolver, ColorOsWallpaperSeedKey)
        ?.substringBefore('&')
        ?.toIntOrNull()
}.getOrNull().also { PerfLog.d("ColorOS wallpaper colour: ${it?.let(Integer::toHexString)}") }

/**
 * Counts the wallpaper colour changes while [enabled], so a scheme keyed on it is worked out again.
 * ColorOS's record changes without the platform palette doing so, which would otherwise recreate
 * the activity, hence the observer on it next to the usual listener.
 */
@Composable
private fun rememberWallpaperColorsVersion(context: Context, enabled: Boolean): Int {
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(context, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val handler = Handler(Looper.getMainLooper())
        val wallpaperManager = WallpaperManager.getInstance(context)
        val colorsListener = WallpaperManager.OnColorsChangedListener { _, which ->
            if (which and WallpaperManager.FLAG_SYSTEM != 0) version++
        }
        val seedObserver = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                version++
            }
        }
        runCatching { wallpaperManager.addOnColorsChangedListener(colorsListener, handler) }
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(ColorOsWallpaperSeedKey),
            false,
            seedObserver
        )
        onDispose {
            runCatching { wallpaperManager.removeOnColorsChangedListener(colorsListener) }
            context.contentResolver.unregisterContentObserver(seedObserver)
        }
    }
    return version
}

@Composable
fun AukTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    prefs: PreferenceManager = koinInject(),
    systemBars: Boolean = true,
    content: @Composable () -> Unit
) {
    val settingsVersion by prefs.settingsChanged.collectAsState()
    val context = LocalContext.current

    val dynamicColor = remember(settingsVersion) {
        prefs.getBoolean(PreferenceManager.KEY_DYNAMIC_COLORS, PreferenceManager.DEFAULT_DYNAMIC_COLORS)
    }
    val amoledMode = remember(settingsVersion) {
        prefs.getBoolean(PreferenceManager.KEY_AMOLED_MODE, false)
    }
    val vividColors = remember(settingsVersion) {
        prefs.getBoolean(PreferenceManager.KEY_VIVID_COLORS, true)
    }
    val customPrimaryInt = remember(settingsVersion) {
        prefs.getInt(KEY_CUSTOM_PRIMARY_COLOR, DEFAULT_PRIMARY_COLOR)
    }
    val callButtonSeed = remember(settingsVersion) {
        prefs.getInt(PreferenceManager.KEY_CALL_BUTTON_COLOR, 0)
    }
    val cardRoundness = remember(settingsVersion) {
        prefs.getInt(PreferenceManager.KEY_CARD_ROUNDNESS, AukShapeDefaults.DefaultRoundness)
    }
    val edgeToEdge by prefs.edgeToEdge.collectAsState()
    val screenshotMode = remember(settingsVersion) {
        prefs.getBoolean(PreferenceManager.KEY_SCREENSHOT_MODE, false)
    }
    val contactPattern = stringResource(R.string.screenshot_mode_contact)
    val privacyMask = remember(screenshotMode, contactPattern) { PrivacyMask(screenshotMode, contactPattern) }

    val wallpaperColorsVersion = rememberWallpaperColorsVersion(context, enabled = dynamicColor)

    val baseScheme = remember(darkTheme, dynamicColor, amoledMode, customPrimaryInt, wallpaperColorsVersion) {
        val base = when {
            dynamicColor -> aukDynamicColorScheme(context, darkTheme)
            else -> aukColorSchemeFromSeed(customPrimaryInt, darkTheme)
        }
        base.withNeutralSurfaces(darkTheme, amoledMode)
    }
    val colorScheme = remember(baseScheme, vividColors) {
        if (vividColors) baseScheme.withVividContainers(darkTheme) else baseScheme
    }
    val softAccentColors = remember(baseScheme) { baseScheme.softAccentColors(darkTheme) }
    val accentTextColor = remember(colorScheme, darkTheme) { colorScheme.accentTextColor(darkTheme) }

    val shapes = remember(cardRoundness) { aukShapes(cardRoundness) }

    val callColors = remember(colorScheme, darkTheme, vividColors) { aukCallColors(colorScheme, darkTheme, vividColors) }

    val callButtonColors = remember(callButtonSeed, colorScheme, callColors, darkTheme, vividColors) {
        if (callButtonSeed == 0) {
            CallButtonColors(colorScheme.primary, callColors.answer, callColors.onAnswer)
        } else {
            callButtonColorsFromSeed(callButtonSeed, darkTheme, vividColors)
        }
    }

    val barColor = colorScheme.accentBarColor(darkTheme)
    val onBarColor = contentColorOnAccent(barColor)
    val barAccent = remember(settingsVersion) { prefs.barAccent() / PreferenceManager.BAR_ACCENT_MAX.toFloat() }
    val glass = remember(settingsVersion) { prefs.hasGlassEffect() }
    val headerColor = lerp(colorScheme.background, barColor, barAccent)
    val onHeaderColor = when (barAccent) {
        0f -> colorScheme.onBackground
        1f -> onBarColor
        else -> readableOn(headerColor)
    }
    val glassBar = remember(colorScheme, barColor, barAccent) { glassBarColors(colorScheme, barColor, barAccent) }
    val attachedHeader = remember(settingsVersion) { prefs.topBarStyle() == PreferenceManager.TOP_BAR_ATTACHED }
    val barBandColor = if (glass) glassBar.look else headerColor
    val plainBars = areBarsPlain(barAccent, whiteInk = onHeaderColor != Color.Black)

    val statusBarBackground = remember { mutableStateOf<Color?>(null) }
    val plainStatusBar = remember { mutableStateOf(false) }
    val plainNavigationBar = remember { mutableStateOf(false) }

    CompositionLocalProvider(
        LocalCallColors provides callColors,
        LocalCallButtonColors provides callButtonColors,
        LocalSoftAccentColors provides softAccentColors,
        LocalAccentTextColor provides accentTextColor,
        LocalCardRoundness provides cardRoundness,
        LocalAccentBarColor provides barColor,
        LocalOnAccentBarColor provides onBarColor,
        LocalEdgeToEdge provides edgeToEdge,
        LocalBarAccent provides barAccent,
        LocalPlainBars provides plainBars,
        LocalHeaderColor provides headerColor,
        LocalBarBandColor provides barBandColor,
        LocalOnHeaderColor provides onHeaderColor,
        LocalVividColors provides vividColors,
        LocalStatusBarBackground provides statusBarBackground,
        LocalPlainStatusBar provides plainStatusBar,
        LocalPlainNavigationBar provides plainNavigationBar,
        LocalPrivacyMask provides privacyMask
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = shapes,
            typography = AukTypography
        ) {
            CompositionLocalProvider(
                LocalAukAvatarStyle provides rememberAukAvatarStyle(prefs),
                LocalAukAvatarIcons provides rememberAukAvatarIcons(),
                LocalAukSurfaceStyle provides rememberAukSurfaceStyle(prefs)
            ) {
                if (systemBars) {
                    AukSystemBars(
                        // A floating glass header leaves the screen's own background behind the status
                        // bar. An attached one covers it, as a band looking like it does without edge to edge.
                        headerIsDark = when {
                            !glass -> onHeaderColor.luminance() > 0.5f
                            edgeToEdge && !attachedHeader -> colorScheme.background.luminance() <= 0.5f
                            else -> glassBar.ink == Color.White
                        },
                        backgroundIsDark = colorScheme.background.luminance() <= 0.5f,
                        darkTheme = darkTheme,
                        edgeToEdge = edgeToEdge,
                        plainStatusBar = plainStatusBar,
                        plainNavigationBar = plainNavigationBar,
                        statusBarBackground = statusBarBackground
                    )
                }
                if (!systemBars) {
                    content()
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colorScheme.background)
                    ) {
                        // Turned, the navigation bar and the camera cutout sit at a side of the
                        // screen: every screen keeps clear of them there, as it does of the bars
                        // above and below.
                        Box(
                            modifier = Modifier.windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                            )
                        ) {
                            content()
                        }
                        // Edge to edge off: an opaque header-coloured band over the navigation bar area, so it
                        // reads as a solid bar matching the header. On, or with something of the screen's
                        // own colour over the bar (the side menu): nothing, and the app shows through.
                        if (!edgeToEdge && !plainNavigationBar.value) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .windowInsetsBottomHeight(WindowInsets.navigationBars)
                                    .background(barBandColor)
                            )
                            // Turned, the navigation bar stands at a side: the same band there,
                            // which its light buttons are drawn for.
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxHeight()
                                    .windowInsetsStartWidth(WindowInsets.navigationBars)
                                    .background(barBandColor)
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .windowInsetsEndWidth(WindowInsets.navigationBars)
                                    .background(barBandColor)
                            )
                        }
                    }
                }
            }
        }
    }
}
