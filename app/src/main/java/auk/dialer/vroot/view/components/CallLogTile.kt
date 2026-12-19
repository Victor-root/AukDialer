package auk.dialer.vroot.view.components

import auk.dialer.vroot.view.theme.callButtonColors
import auk.dialer.vroot.view.theme.softAccentColors
import android.provider.CallLog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.formatDate
import auk.dialer.vroot.controller.util.formatTime
import auk.dialer.vroot.modal.data.CallLogEntry
import auk.dialer.vroot.modal.db.NumberTagEntity
import auk.dialer.vroot.controller.util.NumberTagStore
import androidx.compose.material.icons.automirrored.outlined.Label
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
fun CallLogTileSimple(
    log: CallLogEntry,
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
    onCallClick: () -> Unit = {},
    selected: Boolean = false
) {
    val icon = when (log.type) {
        CallLog.Calls.INCOMING_TYPE -> Icons.AutoMirrored.Filled.CallReceived
        CallLog.Calls.OUTGOING_TYPE -> Icons.AutoMirrored.Filled.CallMade
        CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE -> Icons.AutoMirrored.Filled.CallMissed
        CallLog.Calls.BLOCKED_TYPE -> Icons.Default.Block
        else -> Icons.Default.Call
    }

    val badgeColor = if (log.type == CallLog.Calls.MISSED_TYPE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val headlineColor = if (log.type == CallLog.Calls.MISSED_TYPE) MaterialTheme.colorScheme.error else Color.Unspecified

    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected && !LocalSelectionShownByCard.current) MaterialTheme.softAccentColors.selection else Color.Transparent)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                AukListItem(
                    headline = when (log.type) {
                        CallLog.Calls.INCOMING_TYPE -> stringResource(R.string.call_type_incoming)
                        CallLog.Calls.OUTGOING_TYPE -> stringResource(R.string.call_type_outgoing)
                        CallLog.Calls.MISSED_TYPE -> stringResource(R.string.call_type_missed)
                        CallLog.Calls.REJECTED_TYPE -> stringResource(R.string.call_type_declined)
                        CallLog.Calls.BLOCKED_TYPE -> stringResource(R.string.call_type_blocked)
                        else -> stringResource(R.string.action_call)
                    },
                    supporting = buildString {
                        append(formatDate(context, log.date))
                        if (log.duration > 0) append(" • ${android.text.format.DateUtils.formatElapsedTime(log.duration)}")
                    },
                    headlineMaxLines = 2,
                    supportingMaxLines = 2,
                    avatarName = "",
                    badgeIcon = icon,
                    badgeColor = badgeColor,
                    headlineColor = headlineColor,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    selected = selected
                )
            }
            
            if (!selected) {
                IconButton(
                    onClick = onCallClick,
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = stringResource(R.string.action_call),
                        tint = MaterialTheme.callButtonColors.icon,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * The icons every call log row draws, to be shared by all the rows of a list. A painter turns its
 * vector into a bitmap the first time it draws: one per row meant doing that again for each row
 * scrolling in, where the rows draw the same icons at the same size.
 */
@Stable
class CallLogTileIcons(
    val missed: Painter,
    val received: Painter,
    val made: Painter,
    val blocked: Painter,
    val other: Painter,
    val call: Painter
)

@Composable
fun rememberCallLogTileIcons(): CallLogTileIcons {
    val missed = rememberVectorPainter(Icons.AutoMirrored.Filled.CallMissed)
    val received = rememberVectorPainter(Icons.AutoMirrored.Filled.CallReceived)
    val made = rememberVectorPainter(Icons.AutoMirrored.Filled.CallMade)
    val blocked = rememberVectorPainter(Icons.Default.Block)
    val other = rememberVectorPainter(Icons.Default.Call)
    val call = rememberVectorPainter(Icons.Rounded.Call)
    return remember(missed, received, made, blocked, other, call) {
        CallLogTileIcons(missed, received, made, blocked, other, call)
    }
}

@Composable
fun CallLogTile(
    log: CallLogEntry,
    onTileClick: (CallLogEntry) -> Unit,
    onButtonClick: (CallLogEntry) -> Unit,
    onLongClick: (CallLogEntry) -> Unit = {},
    selected: Boolean = false,
    displayOrder: Int = 0,
    isFavorite: Boolean = false,
    icons: CallLogTileIcons = rememberCallLogTileIcons(),
    company: String? = null,
    tag: NumberTagEntity? = null
) {
    val icon = when (log.type) {
        CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE -> icons.missed
        CallLog.Calls.INCOMING_TYPE -> icons.received
        CallLog.Calls.OUTGOING_TYPE -> icons.made
        CallLog.Calls.BLOCKED_TYPE -> icons.blocked
        else -> icons.other
    }
    
    val badgeColor = if (log.type == CallLog.Calls.MISSED_TYPE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val headlineColor = if (log.type == CallLog.Calls.MISSED_TYPE) MaterialTheme.colorScheme.error else Color.Unspecified
    
    val context = LocalContext.current
    val time = remember(log.date) { formatTime(context, log.date) }
    val privacy = LocalPrivacyMask.current
    val formattedNumber = remember(log.number, privacy) { privacy.number(log.number) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected && !LocalSelectionShownByCard.current) MaterialTheme.softAccentColors.selection else Color.Transparent)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                // A caller with no name is listed under their number, which is then shown formatted.
                val displayName = remember(log.name, log.number, displayOrder, formattedNumber, privacy) {
                    log.name?.takeIf { it.isNotEmpty() && it != log.number }?.let {
                        privacy.name(it, auk.dialer.vroot.controller.util.ContactUtils.formatContactName(it, displayOrder))
                    } ?: formattedNumber
                }

                AukListItem(
                    headline = buildString {
                        append(displayName)
                        if (log.count > 1) append(" (${log.count})")
                    },
                    headlineMaxLines = 2,
                    // One line of detail, not two. The number is dropped when the
                    // contact is known, since the name already identifies them and
                    // spelling it out is what pushed the time off the row.
                    supportingContent = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            Icon(
                                painter = icon,
                                contentDescription = null,
                                tint = badgeColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = time,
                                style = AukListItemDefaults.supportingStyle(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // The caller's company, or a number's tag, after the time; it gives way first
                            // when the row is short.
                            val supportingStyle = AukListItemDefaults.supportingStyle()
                            val supportingColor = MaterialTheme.colorScheme.onSurfaceVariant
                            val detailModifier = Modifier.weight(1f, fill = false)
                            when {
                                !company.isNullOrBlank() -> {
                                    Text(text = " · ", style = supportingStyle, color = supportingColor)
                                    ContactCompany(company, supportingStyle, supportingColor, detailModifier)
                                }
                                tag != null -> {
                                    Text(text = " · ", style = supportingStyle, color = supportingColor)
                                    NumberTagText(tag.label, supportingStyle, rememberTagTones(tag.color)?.text ?: supportingColor, detailModifier)
                                }
                            }
                        }
                    },
                    // No initial for a withheld caller: the generic silhouette, like any unknown number.
                    avatarName = if (log.number.isEmpty()) "" else log.name ?: formattedNumber,
                    photoUri = log.photoUri,
                    headlineColor = headlineColor,
                    trailingIcon = if (isFavorite) Icons.Default.Star else null,
                    onClick = { onTileClick(log) },
                    onLongClick = { onLongClick(log) },
                    selected = selected
                )
            }
            
            // A withheld number cannot be called back.
            if (!selected && log.number.isNotEmpty()) {
                // 40dp rather than the default 48dp touch target, and no trailing
                // padding: the card and the screen already inset this edge, and
                // every point reserved here is a point the name does not get.
                IconButton(
                    onClick = { onButtonClick(log) },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        painter = icons.call,
                        contentDescription = stringResource(R.string.action_call),
                        tint = MaterialTheme.callButtonColors.icon
                    )
                }
            }
        }
    }
}

@Composable
fun BatchCallLogActionBar(
    selectedCount: Int,
    onClearSelection: () -> Unit,
    onDelete: () -> Unit,
    onBlock: () -> Unit,
    onAddContact: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    // A selected row can stand for several calls in a row: the confirmation counts the calls.
    deleteCount: Int = selectedCount,
    // Numbers that are no contact's, tagged together; none hides the action.
    tagNumbers: List<String> = emptyList(),
    onTagged: () -> Unit = {}
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showBlockConfirm by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }

    AukSelectionActionBar(selectedCount, onClearSelection) {
        if (onAddContact != null) {
            IconButton(onClick = onAddContact) {
                Icon(Icons.Default.PersonAdd, stringResource(R.string.contact_add_to_contacts))
            }
        }
        if (onCopy != null) {
            IconButton(onClick = onCopy) {
                Icon(Icons.Default.ContentCopy, stringResource(R.string.action_copy_number))
            }
        }
        if (tagNumbers.isNotEmpty()) {
            IconButton(onClick = { showTagDialog = true }) {
                Icon(Icons.AutoMirrored.Outlined.Label, stringResource(R.string.number_tag_add))
            }
        }
        IconButton(onClick = { showBlockConfirm = true }) {
            Icon(Icons.Default.Block, stringResource(R.string.action_block_number))
        }
        IconButton(onClick = { showDeleteConfirm = true }) {
            Icon(Icons.Default.Delete, stringResource(R.string.content_desc_delete_selected))
        }
    }

    if (showDeleteConfirm) {
        AukConfirmationDialog(
            onDismissRequest = { showDeleteConfirm = false },
            onConfirm = onDelete,
            title = stringResource(R.string.call_log_delete_title),
            message = pluralStringResource(R.plurals.call_log_delete_confirm, deleteCount, deleteCount),
            confirmLabel = stringResource(R.string.action_delete),
            dismissLabel = stringResource(R.string.action_cancel),
            icon = Icons.Default.Delete,
            isDestructive = true
        )
    }

    if (showTagDialog) {
        val tagStore = koinInject<NumberTagStore>()
        val scope = rememberCoroutineScope()
        // The tag the numbers share, to edit or remove for all of them; otherwise a new one for all.
        val current = remember(tagNumbers) {
            val tags = tagNumbers.map { tagStore.find(it) }
            tags.first()?.takeIf { first -> tags.all { it?.label == first.label && it.color == first.color } }
        }
        fun apply(change: (String) -> Unit) {
            showTagDialog = false
            val numbers = tagNumbers
            scope.launch(Dispatchers.IO) { numbers.forEach(change) }
            onTagged()
        }
        NumberTagDialog(
            current = current,
            onDismissRequest = { showTagDialog = false },
            onSave = { label, duration, color -> apply { tagStore.set(it, label, duration, color) } },
            onRemove = { apply(tagStore::remove) }
        )
    }

    if (showBlockConfirm) {
        AukConfirmationDialog(
            onDismissRequest = { showBlockConfirm = false },
            onConfirm = onBlock,
            title = stringResource(R.string.call_log_block_title),
            message = pluralStringResource(R.plurals.call_log_block_message, selectedCount, selectedCount),
            confirmLabel = stringResource(R.string.action_block),
            dismissLabel = stringResource(R.string.action_cancel),
            icon = Icons.Default.Block,
            isDestructive = true
        )
    }
}
