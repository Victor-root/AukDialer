package auk.dialer.vroot.view.components

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R

internal enum class SelectionPanel { Embedded, Floating, Split }

private val LocalSelectionPanel = staticCompositionLocalOf<SelectionPanel?> { null }

/** Measure the normal bar, including filters and scaled labels, but place only the active controls. */
@Composable
internal fun BarWithSelection(
    selection: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    panel: SelectionPanel = SelectionPanel.Embedded,
    content: @Composable () -> Unit
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            if (selection == null) Modifier else Modifier.outOfReach().layout { measurable, constraints ->
                val bar = measurable.measure(constraints)
                layout(bar.width, bar.height) {}
            }
        ) { content() }
        if (selection != null) {
            Box(Modifier.matchParentSize().pointerInput(Unit) {}, contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalSelectionPanel provides panel, content = selection)
            }
        }
    }
}

/** The header shown while rows are selected: how many, a way out, and [actions] on them. */
@Composable
fun AukSelectionActionBar(
    selectedCount: Int,
    onClearSelection: () -> Unit,
    actions: @Composable RowScope.() -> Unit
) {
    val countDescription = pluralStringResource(R.plurals.selection_count_selected, selectedCount, selectedCount)
    val count: @Composable (Modifier) -> Unit = { modifier ->
        Text(
            text = selectedCount.toString(),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            modifier = modifier.padding(start = 8.dp).semantics { contentDescription = countDescription }
        )
    }
    val close: @Composable () -> Unit = {
        IconButton(onClick = onClearSelection) {
            Icon(Icons.Default.Close, stringResource(R.string.action_clear_selection))
        }
    }
    val panel = LocalSelectionPanel.current
    if (panel != null) {
        val split = panel == SelectionPanel.Split
        val controls: @Composable () -> Unit = {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!split) close()
                count(Modifier.padding(end = 8.dp))
                Row(
                    Modifier.weight(1f).scrollableBar(rememberScrollState()),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
        }
        if (panel == SelectionPanel.Embedded) controls()
        else FloatingBarRow(if (split) onClearSelection else null, selecting = true, content = controls)
        return
    }
    val inGlassHeader = LocalInGlassHeader.current
    val glassBackdrop = LocalGlassBackdrop.current
    val shape = RoundedCornerShape(28.dp)
    val container = MaterialTheme.colorScheme.secondaryContainer
    val bar: @Composable () -> Unit = {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (inGlassHeader) {
                        Modifier
                    } else if (glassBackdrop == null) {
                        // As tall as a TopAppBar, or as the header it stands in for: the list below stays put.
                        Modifier.padding(vertical = 4.dp)
                    } else {
                        // Floating: clear of the navigation bar, and of the screen's edges.
                        Modifier
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = MainPageSideMargin)
                            .padding(bottom = 8.dp)
                            .glass(glassBackdrop, shape, container)
                    }
                ),
            shape = shape,
            color = if (inGlassHeader) Color.Transparent else glassContainerColor(glassBackdrop, container),
            contentColor = if (inGlassHeader) LocalContentColor.current else MaterialTheme.colorScheme.onSecondaryContainer
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // In the accent band the close and action buttons sit where a top bar's would, by the
                    // screen's edges; in a floating bar the bar's own rounded ends keep them in.
                    .padding(
                        horizontal = if (glassBackdrop == null && !inGlassHeader) 4.dp else 8.dp,
                        vertical = if (inGlassHeader) 8.dp else 4.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                close()
                count(Modifier.weight(1f))
                actions()
            }
        }
    }
    if (glassBackdrop == null) AukAccentHeader(contentAlignment = Alignment.Center) { bar() } else bar()
}

/** A selection header whose one action deletes the selected rows, once confirmed. */
@Composable
fun SelectionDeleteActionBar(
    selectedCount: Int,
    onClearSelection: () -> Unit,
    confirmTitle: String,
    confirmMessage: String,
    onDelete: () -> Unit
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    AukSelectionActionBar(selectedCount, onClearSelection) {
        IconButton(onClick = { showDeleteConfirm = true }) {
            Icon(Icons.Default.Delete, stringResource(R.string.content_desc_delete_selected))
        }
    }
    if (showDeleteConfirm) {
        AukConfirmationDialog(
            onDismissRequest = { showDeleteConfirm = false },
            onConfirm = onDelete,
            title = confirmTitle,
            message = confirmMessage,
            confirmLabel = stringResource(R.string.action_delete),
            dismissLabel = stringResource(R.string.action_cancel),
            icon = Icons.Default.Delete,
            isDestructive = true
        )
    }
}
