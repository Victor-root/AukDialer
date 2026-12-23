package auk.dialer.vroot.view.screen.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.DebugBatteryPages
import auk.dialer.vroot.view.components.AukDialog
import auk.dialer.vroot.view.components.AukDialogAction
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.rememberClipboardCopy

/** Tries each of [DebugBatteryPages], and keeps what came of it to copy. */
@Composable
internal fun DebugBatteryPagesDialog(onDismissRequest: () -> Unit) {
    val context = LocalContext.current
    val copyToClipboard = rememberClipboardCopy()
    val pages = remember { DebugBatteryPages.all(context) }
    val results = remember { mutableStateMapOf<Int, String>() }
    val log = remember { mutableStateListOf<String>() }
    var state by remember { mutableStateOf(DebugBatteryPages.state(context)) }
    LifecycleResumeEffect(Unit) {
        state = DebugBatteryPages.state(context)
        log += "back: $state"
        onPauseOrDispose { }
    }

    AukDialog(
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.settings_debug_battery_pages),
        supportingText = state,
        confirmAction = AukDialogAction(stringResource(R.string.settings_debug_battery_pages_copy), onClick = {
            copyToClipboard((listOf(DebugBatteryPages.device()) + log).joinToString("\n"))
        }),
        dismissAction = AukDialogAction(stringResource(R.string.action_close), onDismissRequest)
    ) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            itemsIndexed(pages) { index, page ->
                AukListItem(
                    headline = "${index + 1}. ${page.name}",
                    supporting = results[index],
                    leadingIcon = Icons.Outlined.BatteryChargingFull,
                    onClick = {
                        val result = DebugBatteryPages.open(context, page)
                        results[index] = result
                        log += "${index + 1}. ${page.name}: $result"
                    }
                )
            }
        }
    }
}
