package auk.dialer.vroot.view.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.R

private val TitleMinFontSize = 16.sp

// The orange of the ribbon on the trial build's launcher icon, the same whatever the app's theme.
// It also marks what only the debug and test builds have.
internal val TrialBadgeColor = Color(0xFFFF8C00)

/**
 * A top bar title kept within the bar, whatever the language or the name in it: one too long for
 * the room the actions leave shrinks a little, takes up to [maxLines] lines, then ends in an ellipsis.
 * The trial build adds its badge after it, so that every screen tells it apart from the real app.
 */
@Composable
fun AukTopBarTitle(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = FontWeight.Bold,
    maxLines: Int = 1
) {
    val title: @Composable (Modifier) -> Unit = { titleModifier ->
        BasicText(
            text = text,
            modifier = titleModifier,
            style = style.copy(color = LocalContentColor.current, fontWeight = fontWeight ?: style.fontWeight),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            autoSize = if (style.fontSize.isSpecified && style.fontSize > TitleMinFontSize) {
                TextAutoSize.StepBased(minFontSize = TitleMinFontSize, maxFontSize = style.fontSize)
            } else {
                null
            }
        )
    }
    if (BuildConfig.TRIAL) {
        Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
            title(Modifier.weight(1f, fill = false))
            TrialBadge(Modifier.padding(start = 8.dp))
        }
    } else {
        title(modifier)
    }
}

@Composable
private fun TrialBadge(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.trial_badge),
        modifier = modifier
            .background(TrialBadgeColor, RoundedCornerShape(9.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        color = Color.White,
        fontSize = 10.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.8.sp,
        // Its own height, not the title's taller line.
        lineHeight = 12.sp,
        maxLines = 1
    )
}
