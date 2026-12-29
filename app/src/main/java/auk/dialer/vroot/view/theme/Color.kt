package auk.dialer.vroot.view.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

const val AUK_BRAND_SEED: Int = 0xFF0061A4.toInt()

val AukLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF0461A3),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCFE4FF),
    onPrimaryContainer = Color(0xFF001C38),
    inversePrimary = Color(0xFF9BCAFF),
    secondary = Color(0xFF535F70),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6E3F7),
    onSecondaryContainer = Color(0xFF101C2A),
    tertiary = Color(0xFF6B5778),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF3D9FF),
    onTertiaryContainer = Color(0xFF251432),
    background = Color(0xFFF8F9FF),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF8F9FF),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFDFE2EB),
    onSurfaceVariant = Color(0xFF43474E),
    surfaceTint = Color(0xFF0461A3),
    inverseSurface = Color(0xFF2E3135),
    inverseOnSurface = Color(0xFFEFF0F6),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF73777F),
    outlineVariant = Color(0xFFC3C7D0),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFF8F9FF),
    surfaceContainer = Color(0xFFECEDF3),
    surfaceContainerHigh = Color(0xFFE6E8EE),
    surfaceContainerHighest = Color(0xFFE1E2E8),
    surfaceContainerLow = Color(0xFFF2F4FA),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD8DAE0),
    primaryFixed = Color(0xFFCFE4FF),
    primaryFixedDim = Color(0xFF9BCAFF),
    onPrimaryFixed = Color(0xFF001C38),
    onPrimaryFixedVariant = Color(0xFF004880),
    secondaryFixed = Color(0xFFD6E3F7),
    secondaryFixedDim = Color(0xFFBBC8DB),
    onSecondaryFixed = Color(0xFF101C2A),
    onSecondaryFixedVariant = Color(0xFF3C4858),
    tertiaryFixed = Color(0xFFF3D9FF),
    tertiaryFixedDim = Color(0xFFD7BEE5),
    onTertiaryFixed = Color(0xFF251432),
    onTertiaryFixedVariant = Color(0xFF523F5F)
)

val AukDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF9BCAFF),
    onPrimary = Color(0xFF00325B),
    primaryContainer = Color(0xFF004880),
    onPrimaryContainer = Color(0xFFCFE4FF),
    inversePrimary = Color(0xFF0461A3),
    secondary = Color(0xFFBBC8DB),
    onSecondary = Color(0xFF253140),
    secondaryContainer = Color(0xFF3C4858),
    onSecondaryContainer = Color(0xFFD6E3F7),
    tertiary = Color(0xFFD7BEE5),
    onTertiary = Color(0xFF3B2948),
    tertiaryContainer = Color(0xFF523F5F),
    onTertiaryContainer = Color(0xFFF3D9FF),
    background = Color(0xFF111418),
    onBackground = Color(0xFFE1E2E8),
    surface = Color(0xFF111418),
    onSurface = Color(0xFFE1E2E8),
    surfaceVariant = Color(0xFF43474E),
    onSurfaceVariant = Color(0xFFC3C7D0),
    surfaceTint = Color(0xFF9BCAFF),
    inverseSurface = Color(0xFFE1E2E8),
    inverseOnSurface = Color(0xFF2E3135),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    outline = Color(0xFF8D9199),
    outlineVariant = Color(0xFF43474E),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF36393E),
    surfaceContainer = Color(0xFF1D2024),
    surfaceContainerHigh = Color(0xFF272A2F),
    surfaceContainerHighest = Color(0xFF32353A),
    surfaceContainerLow = Color(0xFF191C20),
    surfaceContainerLowest = Color(0xFF0B0E12),
    surfaceDim = Color(0xFF111418),
    primaryFixed = Color(0xFFCFE4FF),
    primaryFixedDim = Color(0xFF9BCAFF),
    onPrimaryFixed = Color(0xFF001C38),
    onPrimaryFixedVariant = Color(0xFF004880),
    secondaryFixed = Color(0xFFD6E3F7),
    secondaryFixedDim = Color(0xFFBBC8DB),
    onSecondaryFixed = Color(0xFF101C2A),
    onSecondaryFixedVariant = Color(0xFF3C4858),
    tertiaryFixed = Color(0xFFF3D9FF),
    tertiaryFixedDim = Color(0xFFD7BEE5),
    onTertiaryFixed = Color(0xFF251432),
    onTertiaryFixedVariant = Color(0xFF523F5F)
)

/**
 * Strips the accent tint out of every surface and text role, leaving plain white, grey and black.
 *
 * Material derives those roles from the accent, which turns the whole app into a wash of one hue:
 * pink pages and pink body text on a red accent. The accent belongs on the bars, the buttons and
 * the aurora behind the content, not on the paragraph the reader is trying to read.
 */
fun ColorScheme.withNeutralSurfaces(dark: Boolean, amoled: Boolean): ColorScheme = when {
    dark && amoled -> copy(
        background = Color(0xFF000000),
        onBackground = Color(0xFFE6E6E6),
        surface = Color(0xFF000000),
        onSurface = Color(0xFFE6E6E6),
        surfaceVariant = Color(0xFF333333),
        onSurfaceVariant = Color(0xFFC2C2C2),
        surfaceDim = Color(0xFF000000),
        surfaceBright = Color(0xFF3A3A3A),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF141414),
        surfaceContainer = Color(0xFF1A1A1A),
        surfaceContainerHigh = Color(0xFF242424),
        surfaceContainerHighest = Color(0xFF2E2E2E),
        outline = Color(0xFF8A8A8A),
        outlineVariant = Color(0xFF3A3A3A),
        surfaceTint = Color.Transparent
    )

    dark -> copy(
        background = Color(0xFF121212),
        onBackground = Color(0xFFE6E6E6),
        surface = Color(0xFF121212),
        onSurface = Color(0xFFE6E6E6),
        surfaceVariant = Color(0xFF3A3A3A),
        onSurfaceVariant = Color(0xFFC2C2C2),
        surfaceDim = Color(0xFF121212),
        surfaceBright = Color(0xFF3A3A3A),
        surfaceContainerLowest = Color(0xFF0A0A0A),
        surfaceContainerLow = Color(0xFF1C1C1C),
        surfaceContainer = Color(0xFF222222),
        surfaceContainerHigh = Color(0xFF2C2C2C),
        surfaceContainerHighest = Color(0xFF363636),
        outline = Color(0xFF8A8A8A),
        outlineVariant = Color(0xFF3A3A3A),
        surfaceTint = Color.Transparent
    )

    else -> copy(
        background = Color(0xFFFFFFFF),
        onBackground = Color(0xFF1A1A1A),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF1A1A1A),
        surfaceVariant = Color(0xFFE4E4E4),
        onSurfaceVariant = Color(0xFF474747),
        surfaceDim = Color(0xFFDDDDDD),
        surfaceBright = Color(0xFFFFFFFF),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF6F6F6),
        surfaceContainer = Color(0xFFF1F1F1),
        surfaceContainerHigh = Color(0xFFEBEBEB),
        surfaceContainerHighest = Color(0xFFE5E5E5),
        outline = Color(0xFF787878),
        outlineVariant = Color(0xFFCACACA),
        surfaceTint = Color.Transparent
    )
}

private const val D65_XN = 0.95047f
private const val D65_YN = 1.00000f
private const val D65_ZN = 1.08883f
private const val LAB_EPSILON = 0.008856f
private const val LAB_KAPPA = 7.787f

private fun srgbToLinear(channel: Float): Float =
    if (channel <= 0.04045f) channel / 12.92f else ((channel + 0.055f) / 1.055f).pow(2.4f)

private fun linearToSrgb(channel: Float): Float =
    if (channel <= 0.0031308f) channel * 12.92f else 1.055f * channel.pow(1f / 2.4f) - 0.055f

private fun labF(t: Float): Float =
    if (t > LAB_EPSILON) t.pow(1f / 3f) else LAB_KAPPA * t + 16f / 116f

private fun labFInverse(t: Float): Float {
    val cubed = t * t * t
    return if (cubed > LAB_EPSILON) cubed else (t - 16f / 116f) / LAB_KAPPA
}

private fun colorToLch(color: Color): FloatArray {
    val r = srgbToLinear(color.red)
    val g = srgbToLinear(color.green)
    val b = srgbToLinear(color.blue)

    val x = (0.4124564f * r + 0.3575761f * g + 0.1804375f * b) / D65_XN
    val y = (0.2126729f * r + 0.7151522f * g + 0.0721750f * b) / D65_YN
    val z = (0.0193339f * r + 0.1191920f * g + 0.9503041f * b) / D65_ZN

    val fx = labF(x)
    val fy = labF(y)
    val fz = labF(z)

    val lightness = 116f * fy - 16f
    val aStar = 500f * (fx - fy)
    val bStar = 200f * (fy - fz)

    val chroma = sqrt(aStar * aStar + bStar * bStar)
    var hue = Math.toDegrees(atan2(bStar.toDouble(), aStar.toDouble())).toFloat()
    if (hue < 0f) hue += 360f

    return floatArrayOf(lightness.coerceIn(0f, 100f), chroma, hue)
}

private fun lchToLinearRgb(lightness: Float, chroma: Float, hueDegrees: Float): FloatArray {
    val hueRadians = Math.toRadians(hueDegrees.toDouble())
    val aStar = (chroma * cos(hueRadians)).toFloat()
    val bStar = (chroma * sin(hueRadians)).toFloat()

    val fy = (lightness + 16f) / 116f
    val fx = fy + aStar / 500f
    val fz = fy - bStar / 200f

    val x = labFInverse(fx) * D65_XN
    val y = labFInverse(fy) * D65_YN
    val z = labFInverse(fz) * D65_ZN

    return floatArrayOf(
        3.2404542f * x - 1.5371385f * y - 0.4985314f * z,
        -0.9692660f * x + 1.8760108f * y + 0.0415560f * z,
        0.0556434f * x - 0.2040259f * y + 1.0572252f * z
    )
}

private fun toneColor(lightness: Float, chroma: Float, hueDegrees: Float): Color {
    var currentChroma = chroma.coerceAtLeast(0f)
    while (true) {
        val linear = lchToLinearRgb(lightness, currentChroma, hueDegrees)
        val inGamut = linear.all { it >= -0.0015f && it <= 1.0015f }
        if (inGamut || currentChroma <= 0f) {
            return Color(
                red = linearToSrgb(linear[0].coerceIn(0f, 1f)),
                green = linearToSrgb(linear[1].coerceIn(0f, 1f)),
                blue = linearToSrgb(linear[2].coerceIn(0f, 1f))
            )
        }
        currentChroma = (currentChroma - 0.5f).coerceAtLeast(0f)
    }
}

private fun harmonizeHue(sourceHue: Float, targetHue: Float, maxShiftDegrees: Float): Float {
    val delta = ((targetHue - sourceHue + 540f) % 360f) - 180f
    val magnitude = kotlin.math.min(abs(delta) * 0.5f, maxShiftDegrees)
    val signed = if (delta < 0f) -magnitude else magnitude
    return (sourceHue + signed + 360f) % 360f
}

private const val NEUTRAL_CHROMA_CAP = 4f
private const val NEUTRAL_VARIANT_CHROMA_CAP = 8f

private const val SEED_CHROMA_MAX = 80f
private const val ACCENT_TONE = 40f

/**
 * The accent a seed turns into in the app (the bars and filled buttons, in both themes), which is
 * darker than the seed itself. Swatches and launcher icons show this, so they match the app.
 */
fun accentColorFromSeed(seedArgb: Int): Color {
    val seed = colorToLch(Color(seedArgb))
    return toneColor(ACCENT_TONE, seed[1].coerceIn(0f, SEED_CHROMA_MAX), seed[2])
}

/**
 * A settings section's filled tile colour from its seed: lighter than the accent's tone, which
 * turned the warm hues (orange, deep orange) brown, yet dark enough for a white icon.
 */
fun sectionTileColorFromSeed(seedArgb: Int): Color {
    val seed = colorToLch(Color(seedArgb))
    return toneColor(SECTION_TILE_TONE, seed[1].coerceIn(0f, SEED_CHROMA_MAX), seed[2])
}

private const val SECTION_TILE_TONE = 55f

/** A number tag's colours from its seed: [text] on the app's surface, [container] and [onContainer] for its pill. */
class TagTones(val text: Color, val container: Color, val onContainer: Color)

fun tagTonesFromSeed(seedArgb: Int, darkTheme: Boolean): TagTones {
    val seed = colorToLch(Color(seedArgb))
    val chroma = seed[1].coerceIn(0f, SEED_CHROMA_MAX)
    val hue = seed[2]
    return if (darkTheme) {
        TagTones(toneColor(80f, chroma, hue), toneColor(30f, chroma, hue), toneColor(90f, chroma, hue))
    } else {
        TagTones(toneColor(40f, chroma, hue), toneColor(90f, chroma, hue), toneColor(30f, chroma, hue))
    }
}

/** What a call button wears: the [icon] of a button in a list, the [container] and its [onContainer] of the dial pad's. */
@Immutable
data class CallButtonColors(val icon: Color, val container: Color, val onContainer: Color)

/**
 * The call button colours of a palette seed. Like the answer green, the dial pad's button is filled
 * with the full tone in the light theme and with vivid colours, and with a pale one otherwise in the
 * dark theme.
 */
fun callButtonColorsFromSeed(seedArgb: Int, darkTheme: Boolean, vivid: Boolean): CallButtonColors {
    val icon = tagTonesFromSeed(seedArgb, darkTheme).text
    if (darkTheme && !vivid) {
        val seed = colorToLch(Color(seedArgb))
        val chroma = seed[1].coerceIn(0f, SEED_CHROMA_MAX)
        return CallButtonColors(icon, toneColor(80f, chroma, seed[2]), toneColor(20f, chroma, seed[2]))
    }
    val accent = accentColorFromSeed(seedArgb)
    return CallButtonColors(icon, accent, contentColorOnAccent(accent))
}

val LocalCallButtonColors: ProvidableCompositionLocal<CallButtonColors> = staticCompositionLocalOf {
    val colors = aukCallColors(AukLightColorScheme, darkTheme = false, vivid = false)
    CallButtonColors(AukLightColorScheme.primary, colors.answer, colors.onAnswer)
}

val MaterialTheme.callButtonColors: CallButtonColors
    @Composable
    @ReadOnlyComposable
    get() = LocalCallButtonColors.current

fun aukColorSchemeFromSeed(seedArgb: Int, darkTheme: Boolean): ColorScheme {
    val seed = colorToLch(Color(seedArgb))
    val hue = seed[2]
    val primaryChroma = seed[1].coerceIn(0f, SEED_CHROMA_MAX)
    val secondaryChroma = primaryChroma / 3f
    val tertiaryHue = (hue + 60f) % 360f
    val tertiaryChroma = primaryChroma / 2f
    val neutralChroma = kotlin.math.min(primaryChroma / 8f, NEUTRAL_CHROMA_CAP)
    val neutralVariantChroma = kotlin.math.min(primaryChroma / 6f, NEUTRAL_VARIANT_CHROMA_CAP)

    fun p(tone: Float) = toneColor(tone, primaryChroma, hue)
    fun s(tone: Float) = toneColor(tone, secondaryChroma, hue)
    fun t(tone: Float) = toneColor(tone, tertiaryChroma, tertiaryHue)
    fun n(tone: Float) = toneColor(tone, neutralChroma, hue)
    fun nv(tone: Float) = toneColor(tone, neutralVariantChroma, hue)

    val primaryFixed = p(90f)
    val primaryFixedDim = p(80f)
    val onPrimaryFixed = p(10f)
    val onPrimaryFixedVariant = p(30f)
    val secondaryFixed = s(90f)
    val secondaryFixedDim = s(80f)
    val onSecondaryFixed = s(10f)
    val onSecondaryFixedVariant = s(30f)
    val tertiaryFixed = t(90f)
    val tertiaryFixedDim = t(80f)
    val onTertiaryFixed = t(10f)
    val onTertiaryFixedVariant = t(30f)

    return if (darkTheme) {
        darkColorScheme(
            primary = p(80f),
            onPrimary = p(20f),
            primaryContainer = p(30f),
            onPrimaryContainer = p(90f),
            inversePrimary = p(ACCENT_TONE),
            secondary = s(80f),
            onSecondary = s(20f),
            secondaryContainer = s(30f),
            onSecondaryContainer = s(90f),
            tertiary = t(80f),
            onTertiary = t(20f),
            tertiaryContainer = t(30f),
            onTertiaryContainer = t(90f),
            background = n(6f),
            onBackground = n(90f),
            surface = n(6f),
            onSurface = n(90f),
            surfaceVariant = nv(30f),
            onSurfaceVariant = nv(80f),
            surfaceTint = p(80f),
            inverseSurface = n(90f),
            inverseOnSurface = n(20f),
            error = Color(0xFFF2B8B5),
            onError = Color(0xFF601410),
            errorContainer = Color(0xFF8C1D18),
            onErrorContainer = Color(0xFFF9DEDC),
            outline = nv(60f),
            outlineVariant = nv(40f),
            scrim = Color(0xFF000000),
            surfaceBright = n(24f),
            surfaceContainer = n(12f),
            surfaceContainerHigh = n(17f),
            surfaceContainerHighest = n(22f),
            surfaceContainerLow = n(10f),
            surfaceContainerLowest = n(4f),
            surfaceDim = n(6f),
            primaryFixed = primaryFixed,
            primaryFixedDim = primaryFixedDim,
            onPrimaryFixed = onPrimaryFixed,
            onPrimaryFixedVariant = onPrimaryFixedVariant,
            secondaryFixed = secondaryFixed,
            secondaryFixedDim = secondaryFixedDim,
            onSecondaryFixed = onSecondaryFixed,
            onSecondaryFixedVariant = onSecondaryFixedVariant,
            tertiaryFixed = tertiaryFixed,
            tertiaryFixedDim = tertiaryFixedDim,
            onTertiaryFixed = onTertiaryFixed,
            onTertiaryFixedVariant = onTertiaryFixedVariant
        )
    } else {
        lightColorScheme(
            primary = p(ACCENT_TONE),
            onPrimary = p(100f),
            primaryContainer = p(90f),
            onPrimaryContainer = p(10f),
            inversePrimary = p(80f),
            secondary = s(40f),
            onSecondary = s(100f),
            secondaryContainer = s(90f),
            onSecondaryContainer = s(10f),
            tertiary = t(40f),
            onTertiary = t(100f),
            tertiaryContainer = t(90f),
            onTertiaryContainer = t(10f),
            background = n(98f),
            onBackground = n(10f),
            surface = n(98f),
            onSurface = n(10f),
            surfaceVariant = nv(90f),
            onSurfaceVariant = nv(30f),
            surfaceTint = p(ACCENT_TONE),
            inverseSurface = n(20f),
            inverseOnSurface = n(95f),
            error = Color(0xFFB3261E),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFF9DEDC),
            onErrorContainer = Color(0xFF410E0B),
            outline = nv(50f),
            outlineVariant = nv(80f),
            scrim = Color(0xFF000000),
            surfaceBright = n(98f),
            surfaceContainer = n(94f),
            surfaceContainerHigh = n(92f),
            surfaceContainerHighest = n(90f),
            surfaceContainerLow = n(96f),
            surfaceContainerLowest = n(100f),
            surfaceDim = n(87f),
            primaryFixed = primaryFixed,
            primaryFixedDim = primaryFixedDim,
            onPrimaryFixed = onPrimaryFixed,
            onPrimaryFixedVariant = onPrimaryFixedVariant,
            secondaryFixed = secondaryFixed,
            secondaryFixedDim = secondaryFixedDim,
            onSecondaryFixed = onSecondaryFixed,
            onSecondaryFixedVariant = onSecondaryFixedVariant,
            tertiaryFixed = tertiaryFixed,
            tertiaryFixedDim = tertiaryFixedDim,
            onTertiaryFixed = onTertiaryFixed,
            onTertiaryFixedVariant = onTertiaryFixedVariant
        )
    }
}

@Immutable
data class CallColors(
    val answer: Color,
    val onAnswer: Color,
    val answerContainer: Color,
    val onAnswerContainer: Color,
    val decline: Color,
    val onDecline: Color,
    val declineContainer: Color,
    val onDeclineContainer: Color,
    val hold: Color,
    val onHold: Color,
    val holdContainer: Color,
    val onHoldContainer: Color,
    /** A call control switched on: speaker, mute, hold. */
    val action: Color,
    val onAction: Color
)

private val ANSWER_SEED_LCH = colorToLch(Color(0xFF1B8B3A))
private const val ANSWER_CHROMA = 52f
private const val ANSWER_MAX_HUE_SHIFT = 15f
private const val MIN_MEANINGFUL_CHROMA = 4f

/**
 * The call screen's own colours. With [vivid], its pale fills are made full like the app's
 * containers: a control switched on takes the accent, and the answer and hang-up buttons in the dark
 * theme a full green and a full red rather than pastels. The on hold pill follows the theme's
 * tertiary container, which vivid colours already fill.
 */
fun aukCallColors(colorScheme: ColorScheme, darkTheme: Boolean, vivid: Boolean): CallColors {
    val colors = aukBaseCallColors(colorScheme, darkTheme)
    if (!vivid) return colors
    val accent = colorScheme.accentBarColor(darkTheme)
    // The dark theme's answer green is a pastel: the light theme's full green replaces it.
    val fullAnswer = if (darkTheme) aukBaseCallColors(colorScheme, darkTheme = false) else colors
    return colors.copy(
        answer = fullAnswer.answer,
        onAnswer = fullAnswer.onAnswer,
        action = accent,
        onAction = contentColorOnAccent(accent),
        decline = if (darkTheme) FullDecline else colors.decline,
        onDecline = if (darkTheme) Color.White else colors.onDecline
    )
}

// The light theme's full red: the dark theme's error is a pastel and its container too dull next
// to the accent.
private val FullDecline = Color(0xFFB3261E)

private fun aukBaseCallColors(colorScheme: ColorScheme, darkTheme: Boolean): CallColors {
    val primaryLch = colorToLch(colorScheme.primary)
    val baseHue = ANSWER_SEED_LCH[2]
    val hue = if (primaryLch[1] < MIN_MEANINGFUL_CHROMA) {
        baseHue
    } else {
        harmonizeHue(baseHue, primaryLch[2], ANSWER_MAX_HUE_SHIFT)
    }

    return if (darkTheme) {
        CallColors(
            answer = toneColor(80f, ANSWER_CHROMA, hue),
            onAnswer = toneColor(20f, ANSWER_CHROMA, hue),
            answerContainer = toneColor(30f, ANSWER_CHROMA, hue),
            onAnswerContainer = toneColor(90f, ANSWER_CHROMA, hue),
            decline = colorScheme.error,
            onDecline = colorScheme.onError,
            declineContainer = colorScheme.errorContainer,
            onDeclineContainer = colorScheme.onErrorContainer,
            hold = colorScheme.tertiary,
            onHold = colorScheme.onTertiary,
            holdContainer = colorScheme.tertiaryContainer,
            onHoldContainer = colorScheme.onTertiaryContainer,
            action = colorScheme.primary,
            onAction = colorScheme.onPrimary
        )
    } else {
        CallColors(
            answer = toneColor(40f, ANSWER_CHROMA, hue),
            onAnswer = toneColor(100f, ANSWER_CHROMA, hue),
            answerContainer = toneColor(90f, ANSWER_CHROMA, hue),
            onAnswerContainer = toneColor(10f, ANSWER_CHROMA, hue),
            decline = colorScheme.error,
            onDecline = colorScheme.onError,
            declineContainer = colorScheme.errorContainer,
            onDeclineContainer = colorScheme.onErrorContainer,
            hold = colorScheme.tertiary,
            onHold = colorScheme.onTertiary,
            holdContainer = colorScheme.tertiaryContainer,
            onHoldContainer = colorScheme.onTertiaryContainer,
            action = colorScheme.primary,
            onAction = colorScheme.onPrimary
        )
    }
}

val LocalCallColors: ProvidableCompositionLocal<CallColors> = staticCompositionLocalOf {
    aukCallColors(AukLightColorScheme, darkTheme = false, vivid = false)
}

val MaterialTheme.callColors: CallColors
    @Composable
    @ReadOnlyComposable
    get() = LocalCallColors.current

/**
 * The pale tints of the accent, kept even when vivid colours fill the containers: a selected row or
 * the field being typed in stays soft and easy to read on.
 */
@Immutable
data class SoftAccentColors(
    val selection: Color,
    val onSelection: Color,
    /** Pale primary tint, a deep one in the dark theme: the field being typed in, a picked option. */
    val field: Color,
    /** The label, icon and cursor of that field. */
    val onField: Color
)

fun ColorScheme.softAccentColors(darkTheme: Boolean) = SoftAccentColors(
    selection = secondaryContainer,
    onSelection = onSecondaryContainer,
    field = primaryContainer,
    onField = if (darkTheme) onPrimaryContainer else primary
)

val LocalSoftAccentColors: ProvidableCompositionLocal<SoftAccentColors> = staticCompositionLocalOf {
    AukLightColorScheme.softAccentColors(darkTheme = false)
}

val MaterialTheme.softAccentColors: SoftAccentColors
    @Composable
    @ReadOnlyComposable
    get() = LocalSoftAccentColors.current

/**
 * Vivid colours: the pale tinted containers (icon tiles, selected tab, tonal buttons, chips) take the
 * full accent of the app bars instead, with white or black content depending on its brightness. In
 * the light theme the error and tertiary containers are pale too, and take their full colour; in the
 * dark theme those are already deep, but primary itself is a pastel (buttons, card edges, icons,
 * links), and takes the accent.
 */
fun ColorScheme.withVividContainers(dark: Boolean): ColorScheme {
    val accent = accentBarColor(dark)
    val onAccent = contentColorOnAccent(accent)
    val vivid = copy(
        primaryContainer = accent,
        onPrimaryContainer = onAccent,
        secondaryContainer = accent,
        onSecondaryContainer = onAccent
    )
    return if (dark) {
        vivid.copy(primary = accent, onPrimary = onAccent)
    } else {
        vivid.copy(
            errorContainer = error,
            onErrorContainer = onError,
            tertiaryContainer = tertiary,
            onTertiaryContainer = onTertiary
        )
    }
}

/** Whether vivid colours are on, for the few fills a screen tints by hand. Provided by AukTheme. */
val LocalVividColors: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

/** A pale tint a screen fills something with by hand: the full accent instead with vivid colours. */
@Composable
@ReadOnlyComposable
fun aukTint(pale: Color): Color = if (LocalVividColors.current) LocalAccentBarColor.current else pale

/** What goes on an [aukTint]. */
@Composable
@ReadOnlyComposable
fun aukOnTint(onPale: Color): Color = if (LocalVividColors.current) LocalOnAccentBarColor.current else onPale

/**
 * One shade for the app bars and the system bars in both themes. Material lightens primary in dark
 * mode, but inversePrimary there is the light mode primary, so this stays the same colour.
 */
fun ColorScheme.accentBarColor(dark: Boolean): Color = if (dark) inversePrimary else primary

fun contentColorOnAccent(accent: Color): Color = if (accent.luminance() > 0.5f) Color.Black else Color.White

/** Black or white, whichever contrasts more with [background]: for the mixed tones in between. */
fun readableOn(background: Color): Color {
    val luminance = background.luminance()
    return if ((luminance + 0.05f) / 0.05f >= 1.05f / (luminance + 0.05f)) Color.Black else Color.White
}

/**
 * [color], brought towards the text colour of [background] until it reads on it: a theme colour made
 * to fill buttons can be too dark on a dark surface, or too light on a light one.
 */
fun readableOn(color: Color, background: Color, minContrast: Double = 4.5): Color {
    val bg = background.copy(alpha = 1f)
    val towards = if (bg.luminance() < 0.5f) Color.White else Color.Black
    var step = 0
    var candidate = color
    while (step < 10 && ColorUtils.calculateContrast(candidate.toArgb(), bg.toArgb()) < minContrast) {
        step++
        candidate = lerp(color, towards, step / 10f)
    }
    return candidate
}

/**
 * The accent for the small texts written in it. The vivid accent keeps its depth in the dark theme,
 * too dim for a text: it is lightened there until it reads on a dialog, the palest of its surfaces.
 */
fun ColorScheme.accentTextColor(dark: Boolean): Color = if (dark) readableOn(primary, surfaceContainerHigh) else primary

val LocalAccentTextColor: ProvidableCompositionLocal<Color> = staticCompositionLocalOf { AukLightColorScheme.primary }
