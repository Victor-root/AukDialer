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
 * across lines and, with [wholeText], at which it fits whole in [maxLines]. Without [wholeText], what
 * does not fit at that size ends in an ellipsis rather than shrinking further.
 */
@Composable
fun FittedText(
    text: String,
    style: TextStyle,
    minFontSize: TextUnit,
    maxLines: Int,
    modifier: Modifier = Modifier,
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
        val fittedStyle = remember(text, style, minFontSize, maxLines, width, wholeText) {
            val max = style.fontSize.value
            val min = minFontSize.value.coerceAtMost(max)
            var size = max
            while (size > min) {
                val layout = measurer.measure(
                    text,
                    sized(size),
                    maxLines = maxLines,
                    constraints = Constraints(maxWidth = width)
                )
                val wordCut = (0 until layout.lineCount - 1).any { line ->
                    val end = layout.getLineEnd(line)
                    end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()
                }
                if (!wordCut && (!wholeText || !layout.hasVisualOverflow)) break
                size -= 1f
            }
            sized(size.coerceAtLeast(min))
        }
        BasicText(
            text = text,
            style = fittedStyle,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}
