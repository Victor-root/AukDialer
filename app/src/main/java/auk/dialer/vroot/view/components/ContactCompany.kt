package auk.dialer.vroot.view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.remember
import auk.dialer.vroot.view.theme.TagTones
import auk.dialer.vroot.view.theme.tagTonesFromSeed
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** A contact's company, after a building icon sized to the text. */
@Composable
fun ContactCompany(
    company: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) = IconLabel(company, Icons.Outlined.Business, style, color, modifier)

/** The tag set on a number that is not a contact, after a label icon sized to the text. */
@Composable
fun NumberTagText(
    tag: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    iconColor: Color = color
) = IconLabel(tag, Icons.AutoMirrored.Outlined.Label, style, color, modifier, iconColor)

/** The colours of a tag's [seed], for the theme in use; none for a tag in the theme's own. */
@Composable
fun rememberTagTones(seed: Int?): TagTones? = seed?.let { rememberTagTones(it) }

@Composable
fun rememberTagTones(seed: Int): TagTones {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(seed, dark) { tagTonesFromSeed(seed, dark) }
}

@Composable
private fun IconLabel(
    text: String,
    icon: ImageVector,
    style: TextStyle,
    color: Color,
    modifier: Modifier,
    iconColor: Color = color
) {
    val iconSize = with(LocalDensity.current) { style.fontSize.toDp() * 1.15f }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(iconSize))
        Text(text = LocalPrivacyMask.current.text(text), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** [ContactCompany] in a pill of the theme's tonal colour, for a contact's header. */
@Composable
fun ContactCompanyPill(company: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        ContactCompany(
            company = company,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}
