package auk.dialer.vroot.view.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import auk.dialer.vroot.R
import auk.dialer.vroot.view.theme.LocalAccentBarColor

/** The app's icon as the launcher shows it, on the accent colour, [size] wide. */
@Composable
fun AukLogoTile(size: Dp, modifier: Modifier = Modifier) {
    // The launcher artwork fills only the middle of its canvas, so it is drawn larger than the
    // tile that clips it, as the launcher does.
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * LOGO_CORNER_RATIO))
            .background(LocalAccentBarColor.current),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(size * LOGO_ARTWORK_RATIO)
        )
    }
}

private const val LOGO_CORNER_RATIO = 14f / 48f
private const val LOGO_ARTWORK_RATIO = 1.5f
