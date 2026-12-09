package auk.dialer.vroot.view.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * [text] at the largest size, from [style]'s down to [minFontSize], at which no word is cut in two
 * across lines and, with [wholeText], at which it fits whole in [preferredLines]; only when even
 * [minFontSize] is not enough does it take more lines, up to [maxLines]. Without [wholeText], what
 * does not fit at that size ends in an ellipsis rather than shrinking further.
 */
@Composable
fun FittedText(
    text: String,
    style: TextStyle,
    minFontSize: TextUnit,
    maxLines: Int,
    modifier: Modifier = Modifier,
    preferredLines: Int = maxLines,
    wholeText: Boolean = true
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        // The line height follows the size, as the style's own does at its size.
        fun sized(size: Float) = style.copy(
            fontSize = size.sp,
            lineHeight = if (style.lineHeight.isSp) (style.lineHeight.value * size / style.fontSize.value).sp else style.lineHeight
        )
        val fitted = remember(text, style, minFontSize, maxLines, preferredLines, width, wholeText) {
            val max = style.fontSize.value
            val min = minFontSize.value.coerceAtMost(max)
            fun fits(size: Float, lines: Int): Boolean {
                val layout = measurer.measure(text, sized(size), maxLines = lines, constraints = Constraints(maxWidth = width))
                val wordCut = (0 until layout.lineCount - 1).any { line ->
                    val end = layout.getLineEnd(line)
                    end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()
                }
                return !wordCut && (!wholeText || !layout.hasVisualOverflow)
            }
            var lines = preferredLines.coerceAtMost(maxLines)
            var size = max
            while (!fits(size, lines)) {
                if (size - 1f >= min) {
                    size -= 1f
                } else if (lines < maxLines) {
                    // At the smallest size, as it did not fit in fewer lines even there.
                    lines++
                } else {
                    size = min
                    break
                }
            }
            sized(size) to lines
        }
        BasicText(
            text = text,
            style = fitted.first,
            maxLines = fitted.second,
            overflow = TextOverflow.Ellipsis
        )
    }
}
