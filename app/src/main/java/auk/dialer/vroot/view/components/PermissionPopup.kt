package auk.dialer.vroot.view.components

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.ESSENTIAL_PERMISSIONS

@Composable
fun PermissionPopup(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        onDismiss()
    }

    val permissions = ESSENTIAL_PERMISSIONS + Manifest.permission.RECORD_AUDIO

    AukDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.permission_popup_title),
        icon = Icons.Default.Security,
        confirmAction = AukDialogAction(
            label = stringResource(R.string.permission_popup_grant),
            onClick = {
                permissionLauncher.launch(permissions)
            }
        ),
        dismissOnBackPress = false,
        dismissOnClickOutside = false,
        dismissButton = {
            TextButton(
                onClick = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                    context.startActivity(intent)
                    onDismiss()
                }
            ) {
                Text(stringResource(R.string.permission_popup_settings))
            }
        }
    ) {
        Text(
            stringResource(R.string.permission_popup_body),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
