package auk.dialer.vroot.view.screen.onboarding

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.PhoneAndroid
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.ESSENTIAL_PERMISSIONS
import auk.dialer.vroot.controller.util.getDefaultDialerIntent
import auk.dialer.vroot.controller.util.hasEssentialPermissions
import auk.dialer.vroot.controller.util.isAlreadyDefaultDialer
import auk.dialer.vroot.view.components.AukDivider
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem

/** Being the phone app, and the permissions a phone app needs: without them nothing else works. */
@Composable
internal fun EssentialsPage() {
    val context = LocalContext.current
    var isDefault by remember { mutableStateOf(isAlreadyDefaultDialer(context)) }
    var hasPermissions by remember { mutableStateOf(hasEssentialPermissions(context)) }
    var runsInBackground by remember { mutableStateOf(isUnrestrictedInBackground(context)) }
    // Read again on each return, from the system's dialogs or from its settings.
    LifecycleResumeEffect(Unit) {
        isDefault = isAlreadyDefaultDialer(context)
        hasPermissions = hasEssentialPermissions(context)
        runsInBackground = isUnrestrictedInBackground(context)
        onPauseOrDispose {}
    }
    val roleRequest = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = isAlreadyDefaultDialer(context)
        // Becoming the phone app grants most of them.
        hasPermissions = hasEssentialPermissions(context)
    }
    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPermissions = hasEssentialPermissions(context)
    }

    AukExpressiveCard {
        Requirement(
            icon = Icons.Outlined.PhoneAndroid,
            title = R.string.onboarding_essentials_default,
            supporting = R.string.onboarding_essentials_default_supporting,
            done = isDefault,
            onRequest = { roleRequest.launch(getDefaultDialerIntent(context)) }
        )
        AukDivider(Modifier.padding(horizontal = 16.dp))
        Requirement(
            icon = Icons.Outlined.Contacts,
            title = R.string.onboarding_essentials_permissions,
            supporting = R.string.onboarding_essentials_permissions_supporting,
            done = hasPermissions,
            onRequest = { permissionRequest.launch(ESSENTIAL_PERMISSIONS) }
        )
        AukDivider(Modifier.padding(horizontal = 16.dp))
        // Android only lets the user lift this, on the app's own page of the system settings.
        Requirement(
            icon = Icons.Outlined.BatteryChargingFull,
            title = R.string.onboarding_essentials_background,
            supporting = R.string.onboarding_essentials_background_supporting,
            done = runsInBackground,
            actionLabel = R.string.onboarding_essentials_open,
            onRequest = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                )
            }
        )
    }
}

/**
 * Whether the system leaves the app alone in the background, battery usage set to unrestricted:
 * otherwise an incoming call can find it asleep, on phones that save battery hard.
 */
private fun isUnrestrictedInBackground(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

@Composable
private fun Requirement(
    icon: ImageVector,
    title: Int,
    supporting: Int,
    done: Boolean,
    actionLabel: Int = R.string.onboarding_essentials_allow,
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
                    Text(stringResource(actionLabel))
                }
            }
        }
    )
}
