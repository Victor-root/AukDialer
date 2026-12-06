package auk.dialer.vroot.view.screen.settings

import android.app.Activity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AppShortcut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukDialog
import auk.dialer.vroot.view.components.AukDialogAction
import auk.dialer.vroot.view.components.AukScaffold
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Destination<RootGraph>
@Composable
fun AppIconScreen(navigator: DestinationsNavigator) {
    val context = LocalContext.current
    val manager = koinInject<LauncherIconManager>()
    val prefs = koinInject<PreferenceManager>()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedColor by remember { mutableStateOf(manager.currentColor()) }
    var pendingColor by rememberSaveable { mutableStateOf<Int?>(null) }
    var applying by remember { mutableStateOf(false) }

    val title = stringResource(R.string.settings_app_icon_title)
    val failedMessage = stringResource(R.string.app_icon_change_failed)
    val names = stringArrayResource(R.array.palette_color_names).toList()
    val labels = listOf(stringResource(R.string.app_icon_original_purple)) + names.drop(1) + listOf(
        stringResource(R.string.app_icon_black),
        stringResource(R.string.app_icon_white),
        stringResource(R.string.app_icon_monochrome),
    )

    AukScaffold(
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                title = { AukTopBarTitle(title) },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }, enabled = !applying) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(96.dp),
            modifier = Modifier.fillMaxSize().padding(padding.aukExceptBottom()).selectableGroup(),
            contentPadding = aukScrollContentPadding(16.dp, padding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(LauncherIconManager.SELECTABLE_ICONS, key = { _, icon -> icon.color }) { index, icon ->
                val selected = icon.color == selectedColor
                val preview = remember(context, icon.preview) {
                    requireNotNull(context.getDrawable(icon.preview)).toBitmap().asImageBitmap()
                }
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().selectable(
                            selected = selected,
                            enabled = !applying,
                            role = Role.RadioButton,
                            onClick = { if (!selected) pendingColor = icon.color }
                        ).padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Image(preview, contentDescription = null, modifier = Modifier.size(56.dp))
                        Text(labels[index], style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }

    pendingColor?.let { color ->
        AukDialog(
            onDismissRequest = { pendingColor = null },
            title = stringResource(R.string.app_icon_change_title),
            icon = Icons.Outlined.AppShortcut,
            supportingText = stringResource(R.string.app_icon_change_message),
            confirmAction = AukDialogAction(
                label = stringResource(R.string.app_icon_change_confirm),
                onClick = {
                    pendingColor = null
                    applying = true
                    manager.apply(color) { applied ->
                        applying = false
                        selectedColor = manager.currentColor()
                        if (applied) {
                            prefs.setBoolean(PreferenceManager.KEY_APPLY_COLOR_TO_ICON, false)
                            (context as? Activity)?.finishAffinity()
                        } else {
                            scope.launch { snackbar.showSnackbar(failedMessage) }
                        }
                    }
                }
            ),
            dismissAction = AukDialogAction(
                label = stringResource(R.string.app_icon_change_cancel),
                onClick = { pendingColor = null }
            ),
        ) {}
    }
}
