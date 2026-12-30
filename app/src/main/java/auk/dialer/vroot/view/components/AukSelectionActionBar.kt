package auk.dialer.vroot.view.components

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R

/** The header shown while rows are selected: how many, a way out, and [actions] on them. */
@Composable
fun AukSelectionActionBar(
    selectedCount: Int,
    onClearSelection: () -> Unit,
    actions: @Composable RowScope.() -> Unit
) {
    val inGlassHeader = LocalInGlassHeader.current
    AukAccentHeader(contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                // As tall as a TopAppBar, or as the header it stands in for: the list below stays put.
                .then(if (inGlassHeader) Modifier else Modifier.padding(vertical = 4.dp)),
            shape = RoundedCornerShape(28.dp),
            color = if (inGlassHeader) Color.Transparent else MaterialTheme.colorScheme.secondaryContainer,
            contentColor = if (inGlassHeader) LocalContentColor.current else MaterialTheme.colorScheme.onSecondaryContainer
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // Still there for a moment once nothing is selected, with nothing left to say.
                    .alpha(if (selectedCount == 0) 0f else 1f)
                    // In the accent band the close and action buttons sit where a top bar's would, by the
                    // screen's edges; in a floating header the header's own rounded ends keep them in.
                    .then(if (inGlassHeader) Modifier.defaultMinSize(minHeight = 64.dp).padding(horizontal = 8.dp) else Modifier.padding(4.dp)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClearSelection) {
                    Icon(Icons.Default.Close, stringResource(R.string.action_clear_selection))
                }
                // The count alone, as large as the close button: the words said nothing the
                // selected rows do not, and took the room of the actions. Spoken in full.
                val countDescription = pluralStringResource(R.plurals.selection_count_selected, selectedCount, selectedCount)
                Text(
                    text = selectedCount.toString(),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp).semantics { contentDescription = countDescription }
                )
                // A narrow screen has no room for all of them.
                Row(
                    modifier = Modifier.weight(1f).scrollableBar(rememberScrollState()),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
        }
    }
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
