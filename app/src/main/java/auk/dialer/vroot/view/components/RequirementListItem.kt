package auk.dialer.vroot.view.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.hasOplusBatteryPage
import auk.dialer.vroot.controller.util.openOplusBatteryRow
import auk.dialer.vroot.controller.util.requestUnrestrictedInBackground

/** Something the user has to allow, with the button that asks for it, or a tick once it is. */
@Composable
fun RequirementListItem(
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes supporting: Int,
    done: Boolean,
    onRequest: () -> Unit
) {
    AukListItem(
        headline = stringResource(title),
        supporting = stringResource(supporting),
        leadingIcon = icon,
        onClick = { if (!done) onRequest() },
        trailingContent = {
            if (done) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = stringResource(R.string.onboarding_essentials_done),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            } else {
                FilledTonalButton(onClick = onRequest) {
                    Text(stringResource(R.string.onboarding_essentials_allow))
                }
            }
        }
    )
}

/** The app left alone in the background, with the steps to follow first on phones that cannot be asked directly. */
@Composable
fun BackgroundActivityListItem(@StringRes supporting: Int, done: Boolean) {
    val context = LocalContext.current
    var showSteps by remember { mutableStateOf(false) }
    RequirementListItem(
        icon = Icons.Outlined.BatteryChargingFull,
        title = R.string.onboarding_essentials_background,
        supporting = supporting,
        done = done,
        onRequest = { if (hasOplusBatteryPage(context)) showSteps = true else requestUnrestrictedInBackground(context) }
    )
    if (showSteps) {
        AukDialog(
            onDismissRequest = { showSteps = false },
            title = stringResource(R.string.onboarding_essentials_background),
            icon = Icons.Outlined.BatteryChargingFull,
            supportingText = stringResource(R.string.background_activity_how_to),
            confirmAction = AukDialogAction(stringResource(R.string.contact_save_open_settings), {
                showSteps = false
                openOplusBatteryRow(context)
            }),
            dismissAction = AukDialogAction(stringResource(R.string.action_cancel), { showSteps = false })
        ) {}
    }
}
