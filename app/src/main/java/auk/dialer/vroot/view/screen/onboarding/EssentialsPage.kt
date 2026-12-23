package auk.dialer.vroot.view.screen.onboarding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.ESSENTIAL_PERMISSIONS
import auk.dialer.vroot.controller.util.getDefaultDialerIntent
import auk.dialer.vroot.controller.util.hasEssentialPermissions
import auk.dialer.vroot.controller.util.isAlreadyDefaultDialer
import auk.dialer.vroot.controller.util.isUnrestrictedInBackground
import auk.dialer.vroot.controller.util.requestUnrestrictedInBackground
import auk.dialer.vroot.view.components.AukDivider
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.RequirementListItem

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
        RequirementListItem(
            icon = Icons.Outlined.PhoneAndroid,
            title = R.string.onboarding_essentials_default,
            supporting = R.string.onboarding_essentials_default_supporting,
            done = isDefault,
            onRequest = { roleRequest.launch(getDefaultDialerIntent(context)) }
        )
        AukDivider(Modifier.padding(horizontal = 16.dp))
        RequirementListItem(
            icon = Icons.Outlined.Contacts,
            title = R.string.onboarding_essentials_permissions,
            supporting = R.string.onboarding_essentials_permissions_supporting,
            done = hasPermissions,
            onRequest = { permissionRequest.launch(ESSENTIAL_PERMISSIONS) }
        )
        AukDivider(Modifier.padding(horizontal = 16.dp))
        RequirementListItem(
            icon = Icons.Outlined.BatteryChargingFull,
            title = R.string.onboarding_essentials_background,
            supporting = R.string.onboarding_essentials_background_supporting,
            done = runsInBackground,
            onRequest = { requestUnrestrictedInBackground(context) }
        )
    }
}
