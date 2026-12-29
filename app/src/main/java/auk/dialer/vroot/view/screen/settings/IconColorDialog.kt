package auk.dialer.vroot.view.screen.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.LauncherIcon
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.view.components.AukColorSwatch
import auk.dialer.vroot.view.components.AukDialog
import auk.dialer.vroot.view.components.AukDialogAction
import auk.dialer.vroot.view.theme.accentColorFromSeed

private val SwatchSpacing = 12.dp
private const val SwatchColumns = 5
private val IconPreviewSize = 96.dp
private val IconPreviewSpacing = 12.dp
private val RestartIconSize = 72.dp

/** The swatch of a launcher icon: the colours of the app show the accent they give, the others their own. */
private fun swatchColor(icon: LauncherIcon): Color =
    if (icon in LauncherIconManager.ICONS) accentColorFromSeed(icon.color) else Color(icon.color)

fun iconSwatchOf(color: Int): Color? =
    LauncherIconManager.SELECTABLE_ICONS.firstOrNull { it.color == color }?.let(::swatchColor)

@Composable
private fun rememberIconPreview(color: Int): ImageBitmap {
    val context = LocalContext.current
    val resources = LocalResources.current
    val icon = LauncherIconManager.SELECTABLE_ICONS.first { it.color == color }
    return remember(resources, icon) { requireNotNull(resources.getDrawable(icon.preview, context.theme)).toBitmap().asImageBitmap() }
}

/** The colours the launcher icon can take, with a preview of the icon as it would look. */
@Composable
fun IconColorDialog(
    selected: Int,
    onConfirm: (Int) -> Unit,
    onDismissRequest: () -> Unit
) {
    var picked by rememberSaveable { mutableIntStateOf(selected) }
    val icons = LauncherIconManager.SELECTABLE_ICONS
    val names = stringArrayResource(R.array.palette_color_names).toList() + listOf(
        stringResource(R.string.app_icon_black),
        stringResource(R.string.app_icon_white),
        stringResource(R.string.app_icon_monochrome)
    )

    AukDialog(
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.settings_interface_app_icon_color),
        confirmAction = AukDialogAction(
            label = stringResource(R.string.action_confirm),
            onClick = { onConfirm(picked) }
        ),
        dismissAction = AukDialogAction(
            label = stringResource(R.string.action_cancel),
            onClick = onDismissRequest
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(IconPreviewSpacing)
        ) {
            Image(rememberIconPreview(picked), contentDescription = null, modifier = Modifier.size(IconPreviewSize))
            Text(
                text = names[icons.indexOfFirst { it.color == picked }],
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SwatchSpacing, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(SwatchSpacing),
            maxItemsInEachRow = SwatchColumns
        ) {
            icons.forEachIndexed { index, icon ->
                AukColorSwatch(
                    color = swatchColor(icon),
                    selected = icon.color == picked,
                    onClick = { picked = icon.color },
                    name = names[index]
                )
            }
        }
    }
}

/**
 * Announces that the app is about to close, so that it does not read like a crash: for the launcher
 * icon, or the system colours, which both take effect when the app starts. The icon shown is the one
 * the app will have.
 */
@Composable
fun AppRestartDialog(
    title: String,
    message: String,
    iconColor: Int,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit
) {
    AukDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        header = { Image(rememberIconPreview(iconColor), contentDescription = null, modifier = Modifier.size(RestartIconSize)) },
        supportingText = message,
        confirmAction = AukDialogAction(
            label = stringResource(R.string.app_icon_change_confirm),
            onClick = onConfirm
        ),
        dismissAction = AukDialogAction(
            label = stringResource(R.string.action_cancel),
            onClick = onDismissRequest
        )
    ) {}
}
