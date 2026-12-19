package auk.dialer.vroot.view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.NumberTagDuration
import auk.dialer.vroot.controller.util.NumberTagColors
import auk.dialer.vroot.controller.util.LauncherIconManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringArrayResource
import auk.dialer.vroot.modal.db.NumberTagEntity
import android.text.format.DateUtils
import androidx.compose.ui.platform.LocalContext

const val NumberTagMaxLength = 30

/**
 * Sets the tag of a number that is not a contact. With a [current] tag, its other button removes it,
 * and its end stays as it is (a null duration) until another duration is picked.
 */
@Composable
fun NumberTagDialog(
    current: NumberTagEntity?,
    onDismissRequest: () -> Unit,
    onSave: (String, NumberTagDuration?, Int?) -> Unit,
    onRemove: () -> Unit
) {
    var label by rememberSaveable { mutableStateOf(current?.label.orEmpty()) }
    var color by rememberSaveable { mutableStateOf(current?.color) }
    var duration by rememberSaveable {
        mutableStateOf(if (current?.expiresAt != null) null else NumberTagDuration.Forever)
    }
    AukDialog(
        onDismissRequest = onDismissRequest,
        title = stringResource(if (current == null) R.string.number_tag_add else R.string.number_tag_edit),
        icon = Icons.AutoMirrored.Outlined.Label,
        supportingText = stringResource(R.string.number_tag_hint),
        confirmAction = AukDialogAction(
            stringResource(R.string.action_save),
            { onSave(label, duration, color) },
            enabled = label.isNotBlank()
        ),
        dismissAction = if (current == null) {
            AukDialogAction(stringResource(R.string.action_cancel), onDismissRequest)
        } else {
            AukDialogAction(stringResource(R.string.number_tag_remove), onRemove, destructive = true)
        }
    ) {
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
        OutlinedTextField(
            value = label,
            onValueChange = { label = it.take(NumberTagMaxLength) },
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            label = { Text(stringResource(R.string.number_tag_label)) },
            supportingText = { Text("${label.length} / $NumberTagMaxLength") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp)
        )
        Text(
            text = stringResource(R.string.number_tag_color),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val paletteNames = stringArrayResource(R.array.palette_color_names)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            maxItemsInEachRow = 5
        ) {
            // The theme's own colour first: a tag with none follows the theme.
            AukColorSwatch(
                color = MaterialTheme.colorScheme.secondaryContainer,
                selected = color == null,
                onClick = { color = null },
                icon = Icons.AutoMirrored.Outlined.Label,
                name = stringResource(R.string.number_tag_color_default)
            )
            NumberTagColors.forEach { seed ->
                AukColorSwatch(
                    color = rememberTagTones(seed).text,
                    selected = color == seed,
                    onClick = { color = seed },
                    name = paletteNames.getOrNull(LauncherIconManager.ICONS.indexOfFirst { it.color == seed })
                )
            }
        }
        Text(
            text = stringResource(R.string.number_tag_keep_for),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val currentEnd = current?.expiresAt
        if (duration == null && currentEnd != null) {
            Text(
                text = numberTagUntil(currentEnd),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // Two by two: the four of them do not fit in one row, and three over one looked lopsided.
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = 2
        ) {
            NumberTagDuration.entries.forEach { option ->
                AukFilterChip(
                    label = stringResource(option.labelRes),
                    selected = duration == option,
                    onClick = { duration = option },
                    modifier = Modifier.weight(1f),
                    centeredLabel = true
                )
            }
        }
    }
}

/** "Until" the day a tag ends. */
@Composable
fun numberTagUntil(end: Long): String {
    val context = LocalContext.current
    return stringResource(
        R.string.number_tag_until,
        DateUtils.formatDateTime(context, end, DateUtils.FORMAT_SHOW_DATE)
    )
}

private val NumberTagDuration.labelRes: Int
    get() = when (this) {
        NumberTagDuration.Forever -> R.string.number_tag_forever
        NumberTagDuration.Day -> R.string.number_tag_day
        NumberTagDuration.Week -> R.string.number_tag_week
        NumberTagDuration.Month -> R.string.number_tag_month
    }
