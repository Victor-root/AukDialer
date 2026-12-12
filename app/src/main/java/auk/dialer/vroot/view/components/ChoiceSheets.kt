package auk.dialer.vroot.view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.accounts.Account
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.ContactUtils
import auk.dialer.vroot.modal.data.CallLogSort
import kotlinx.coroutines.launch

/** Contacts are sorted by first name, or by last name; [ContactDisplay] is only how a name reads. */
object ContactSort {
    const val FIRST_NAME = 0
    const val LAST_NAME = 1
}

object ContactDisplay {
    const val FIRST_LAST = 0
    const val LAST_FIRST = 1
}

@Composable
fun contactSortLabel(sortOrder: Int): String = stringResource(
    if (sortOrder == ContactSort.LAST_NAME) R.string.contact_sort_last_name else R.string.contact_sort_first_name
)

@Composable
fun callLogSortLabel(sort: CallLogSort): String = stringResource(
    when (sort) {
        CallLogSort.Newest -> R.string.call_sort_newest
        CallLogSort.Oldest -> R.string.call_sort_oldest
        CallLogSort.MostCalled -> R.string.call_sort_most_called
        CallLogSort.Name -> R.string.call_sort_name
    }
)

/** The chip that opens the sort sheet, first in the header's row of filters, named after the current order. */
@Composable
fun AukSortChip(label: String, onClick: () -> Unit) {
    AukFilterChip(
        label = label,
        selected = false,
        onClick = { onClick() },
        leadingIcon = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Sort,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        },
        onAccentBar = true
    )
}

/** A sheet that folds away before it is dismissed, so choosing one of its rows does not cut it short. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceSheet(
    title: String,
    onDismissRequest: () -> Unit,
    content: @Composable (close: () -> Unit) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismissRequest() }
    }
    AukBottomSheet(
        onDismissRequest = onDismissRequest,
        title = title,
        sheetState = sheetState
    ) {
        content(close)
    }
}

@Composable
private fun SortGroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun SortOption(label: String, icon: ImageVector, selected: Boolean, supporting: String? = null, onClick: () -> Unit) {
    AukSelectionRow(label = label, onClick = onClick, supporting = supporting, icon = icon, selected = selected)
}

@Composable
fun ContactSortSheet(
    sortOrder: Int,
    displayOrder: Int,
    onSortOrder: (Int) -> Unit,
    onDisplayOrder: (Int) -> Unit,
    onDismissRequest: () -> Unit
) {
    ChoiceSheet(stringResource(R.string.contact_sort_title), onDismissRequest) { _ ->
        SortGroupLabel(stringResource(R.string.sort_group_by))
        SortOption(stringResource(R.string.contact_sort_first_name), Icons.Default.Person, sortOrder == ContactSort.FIRST_NAME) {
            onSortOrder(ContactSort.FIRST_NAME)
        }
        SortOption(stringResource(R.string.contact_sort_last_name), Icons.Default.Badge, sortOrder == ContactSort.LAST_NAME) {
            onSortOrder(ContactSort.LAST_NAME)
        }
        SortGroupLabel(stringResource(R.string.sort_group_display))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AukToggleButton(
                checked = displayOrder == ContactDisplay.FIRST_LAST,
                onCheckedChange = { onDisplayOrder(ContactDisplay.FIRST_LAST) },
                label = stringResource(R.string.contact_display_first_last),
                modifier = Modifier.weight(1f)
            )
            AukToggleButton(
                checked = displayOrder == ContactDisplay.LAST_FIRST,
                onCheckedChange = { onDisplayOrder(ContactDisplay.LAST_FIRST) },
                label = stringResource(R.string.contact_display_last_first),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun CallLogSortSheet(
    sort: CallLogSort,
    onSort: (CallLogSort) -> Unit,
    onDismissRequest: () -> Unit
) {
    ChoiceSheet(stringResource(R.string.call_sort_title), onDismissRequest) { close ->
        CallLogSort.entries.forEach { option ->
            SortOption(
                label = callLogSortLabel(option),
                icon = when (option) {
                    CallLogSort.Newest -> Icons.Default.Schedule
                    CallLogSort.Oldest -> Icons.Default.History
                    CallLogSort.MostCalled -> Icons.Default.TrendingUp
                    CallLogSort.Name -> Icons.Default.SortByAlpha
                },
                selected = sort == option,
                supporting = when (option) {
                    CallLogSort.Newest -> stringResource(R.string.call_sort_newest_hint)
                    CallLogSort.MostCalled -> stringResource(R.string.call_sort_most_called_hint)
                    CallLogSort.Name -> stringResource(R.string.call_sort_name_hint)
                    CallLogSort.Oldest -> null
                }
            ) {
                onSort(option)
                close()
            }
        }
    }
}

@Composable
fun contactFilterLabel(selectedAccount: Account?, showLocalOnly: Boolean, showPrivateOnly: Boolean): String = when {
    showLocalOnly -> stringResource(R.string.label_local_memory)
    showPrivateOnly -> stringResource(R.string.contact_filter_private)
    selectedAccount != null -> ContactUtils.getFriendlyAccountName(LocalContext.current, selectedAccount, LocalPrivacyMask.current)
    else -> stringResource(R.string.filter_all)
}

/** Which contacts the list shows: all of them, the phone's own memory, the private ones, or one account's. */
@Composable
fun ContactFilterSheet(
    accounts: List<Account>,
    selectedAccount: Account?,
    showLocalOnly: Boolean,
    showPrivateOnly: Boolean,
    onAll: () -> Unit,
    onLocalOnly: () -> Unit,
    onPrivateOnly: () -> Unit,
    onAccount: (Account) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val privacy = LocalPrivacyMask.current
    ChoiceSheet(stringResource(R.string.contact_filter_title), onDismissRequest) { close ->
        SortOption(
            label = stringResource(R.string.filter_all),
            icon = Icons.Default.Groups,
            selected = selectedAccount == null && !showLocalOnly && !showPrivateOnly
        ) { onAll(); close() }
        SortOption(stringResource(R.string.label_local_memory), Icons.Default.PhoneAndroid, showLocalOnly) { onLocalOnly(); close() }
        SortOption(stringResource(R.string.contact_filter_private), Icons.Default.Lock, showPrivateOnly) { onPrivateOnly(); close() }
        accounts.forEach { account ->
            SortOption(
                label = ContactUtils.getAccountTitle(context, account, privacy),
                icon = ContactUtils.getAccountIcon(account),
                selected = selectedAccount == account,
                supporting = ContactUtils.getAccountSubtitle(context, account, privacy)
            ) { onAccount(account); close() }
        }
    }
}
