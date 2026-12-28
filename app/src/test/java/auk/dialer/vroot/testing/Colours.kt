package auk.dialer.vroot.testing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** How far apart two colours are to the eye, from 1 to 21: a text takes 4.5 to be read, an icon 3. */
fun contrast(one: Color, other: Color): Float {
    val (light, dark) = listOf(one.luminance(), other.luminance()).sortedDescending()
    return (light + 0.05f) / (dark + 0.05f)
}
