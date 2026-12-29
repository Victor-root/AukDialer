package auk.dialer.vroot.view.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.controller.util.SimBadges
import auk.dialer.vroot.modal.data.SimBadge

/**
 * A SIM as a small plain card in the colour Android's settings give it, its slot number on it.
 * [outline] sets it off from a coloured background.
 */
@Composable
fun SimBadgeIcon(sim: SimBadge, modifier: Modifier = Modifier, height: Dp = 15.dp, outline: Color = Color.Unspecified) {
    val color = Color(sim.color)
    val description = SimBadges.label(LocalContext.current, sim)
    val fontSize = with(LocalDensity.current) { (height * 0.6f).toSp() }
    Box(
        modifier = modifier
            .size(width = height * 0.8f, height = height)
            .semantics { contentDescription = description }
            .drawBehind {
                // The outline of a SIM card: rounded corners and its cut top right corner.
                val radius = 2.dp.toPx()
                val cut = size.width * 0.38f
                val path = Path().apply {
                    moveTo(radius, 0f)
                    lineTo(size.width - cut, 0f)
                    lineTo(size.width, cut)
                    lineTo(size.width, size.height - radius)
                    quadraticTo(size.width, size.height, size.width - radius, size.height)
                    lineTo(radius, size.height)
                    quadraticTo(0f, size.height, 0f, size.height - radius)
                    lineTo(0f, radius)
                    quadraticTo(0f, 0f, radius, 0f)
                    close()
                }
                if (outline.isSpecified) drawPath(path, outline, style = Stroke(3.dp.toPx()))
                drawPath(path, color)
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = sim.number.toString(),
            // A little low: the cut corner leaves the top of the card narrower.
            modifier = Modifier.padding(top = height * 0.13f),
            color = if (color.luminance() > 0.5f) Color.Black else Color.White,
            fontSize = fontSize,
            lineHeight = fontSize,
            fontWeight = FontWeight.Bold
        )
    }
}

/** A SIM's badge, with its name beside it when the settings ask for it. */
@Composable
fun SimBadgeWithName(
    sim: SimBadge,
    showName: Boolean,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    height: Dp = 15.dp,
    textColor: Color = Color.Unspecified
) {
    if (!showName) {
        SimBadgeIcon(sim, modifier, height)
        return
    }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        SimBadgeIcon(sim, height = height)
        Text(
            text = SimBadges.label(LocalContext.current, sim),
            modifier = Modifier.padding(start = height * 0.35f),
            style = textStyle,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
