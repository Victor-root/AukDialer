package auk.dialer.vroot.view.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R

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
