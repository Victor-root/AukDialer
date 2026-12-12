package auk.dialer.vroot.view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.accounts.Account
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.ContactUtils
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.CallLogSort
import auk.dialer.vroot.modal.data.FavoritesLayout
import auk.dialer.vroot.modal.data.FavoritesSort
import auk.dialer.vroot.modal.data.RecordingSort
import auk.dialer.vroot.modal.data.VoicemailSort
import auk.dialer.vroot.modal.data.atOrFirst
import org.koin.compose.koinInject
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

/** The chip that opens the sort sheet, first in the header's row of filters, named after the current order. */
@Composable
fun AukSortChip(label: String, onClick: () -> Unit) {
    AukFilterChip(
        label = label,
        selected = false,
        onClick = { onClick() },
        leadingIcon = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Sort,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        },
        onAccentBar = true
    )
}

/**
 * The sheet every choice here is made in, from the top or the bottom of the screen as the settings
 * say; either plays its way out before it is dismissed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceSheet(
    title: String,
    onDismissRequest: () -> Unit,
    content: @Composable (close: () -> Unit) -> Unit
) {
    val prefs = koinInject<PreferenceManager>()
    val changed by prefs.settingsChanged.collectAsState()
    val fromTop = remember(changed) {
        prefs.getInt(PreferenceManager.KEY_SORT_SHEET_POSITION, PreferenceManager.SHEET_POSITION_TOP) == PreferenceManager.SHEET_POSITION_TOP
    }
    if (fromTop) {
        AukTopSheet(onDismissRequest = onDismissRequest, title = title) { close ->
            content(close)
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        val close: () -> Unit = {
            scope.launch { sheetState.hide() }.invokeOnCompletion { onDismissRequest() }
        }
        AukBottomSheet(onDismissRequest = onDismissRequest, title = title, sheetState = sheetState) {
            content(close)
        }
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
        SortOption(stringResource(R.string.contact_sort_first_name), Icons.Rounded.Person, sortOrder == ContactSort.FIRST_NAME) {
            onSortOrder(ContactSort.FIRST_NAME)
        }
        SortOption(stringResource(R.string.contact_sort_last_name), Icons.Rounded.Badge, sortOrder == ContactSort.LAST_NAME) {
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

/** One way to order a list, as a sort sheet shows it and as the chip that opens the sheet names it. */
@Immutable
class SortChoice<T>(val value: T, val label: String, val icon: ImageVector, val hint: String? = null)

@Composable
fun <T> SortChoiceSheet(
    title: String,
    choices: List<SortChoice<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismissRequest: () -> Unit
) {
    ChoiceSheet(title, onDismissRequest) { close ->
        choices.forEach { choice ->
            SortOption(choice.label, choice.icon, selected == choice.value, choice.hint) {
                onSelect(choice.value)
                close()
            }
        }
    }
}

@Composable
fun callLogSortChoices(): List<SortChoice<CallLogSort>> = listOf(
    SortChoice(CallLogSort.Newest, stringResource(R.string.call_sort_newest), Icons.Rounded.ArrowDownward, stringResource(R.string.call_sort_newest_hint)),
    SortChoice(CallLogSort.Oldest, stringResource(R.string.call_sort_oldest), Icons.Rounded.ArrowUpward),
    SortChoice(CallLogSort.MostCalled, stringResource(R.string.call_sort_most_called), Icons.Rounded.TrendingUp, stringResource(R.string.call_sort_most_called_hint)),
    SortChoice(CallLogSort.Name, stringResource(R.string.call_sort_name), Icons.Rounded.SortByAlpha, stringResource(R.string.call_sort_name_hint))
)

@Composable
fun voicemailSortChoices(): List<SortChoice<VoicemailSort>> = listOf(
    SortChoice(VoicemailSort.Newest, stringResource(R.string.call_sort_newest), Icons.Rounded.ArrowDownward, stringResource(R.string.call_sort_newest_hint)),
    SortChoice(VoicemailSort.Oldest, stringResource(R.string.call_sort_oldest), Icons.Rounded.ArrowUpward),
    SortChoice(VoicemailSort.Unread, stringResource(R.string.sort_unread_first), Icons.Rounded.MarkEmailUnread, stringResource(R.string.sort_unread_first_hint)),
    SortChoice(VoicemailSort.Name, stringResource(R.string.voicemail_sort_name), Icons.Rounded.SortByAlpha)
)

@Composable
fun recordingSortChoices(): List<SortChoice<RecordingSort>> = listOf(
    SortChoice(RecordingSort.Newest, stringResource(R.string.call_sort_newest), Icons.Rounded.ArrowDownward, stringResource(R.string.call_sort_newest_hint)),
    SortChoice(RecordingSort.Oldest, stringResource(R.string.call_sort_oldest), Icons.Rounded.ArrowUpward),
    SortChoice(RecordingSort.Longest, stringResource(R.string.sort_longest_first), Icons.Rounded.Timer),
    SortChoice(RecordingSort.Name, stringResource(R.string.call_sort_name), Icons.Rounded.SortByAlpha)
)

@Composable
fun favoritesSortChoices(): List<SortChoice<FavoritesSort>> = listOf(
    SortChoice(FavoritesSort.Manual, stringResource(R.string.favorites_sort_manual), Icons.Rounded.SwapVert, stringResource(R.string.favorites_sort_manual_hint)),
    SortChoice(FavoritesSort.Name, stringResource(R.string.call_sort_name), Icons.Rounded.SortByAlpha),
    SortChoice(FavoritesSort.MostCalled, stringResource(R.string.call_sort_most_called), Icons.Rounded.TrendingUp)
)

/** A tab's saved order, read where the tab and its sort chip are, which then follow the same setting. */
@Stable
class TabSort<E : Enum<E>>(val value: E, val set: (E) -> Unit)

@Composable
fun <E : Enum<E>> rememberTabSort(key: String, entries: List<E>): TabSort<E> {
    val prefs = koinInject<PreferenceManager>()
    val changed by prefs.settingsChanged.collectAsState()
    val value = remember(changed) { entries.atOrFirst(prefs.getInt(key, 0)) }
    return remember(value) { TabSort(value) { prefs.setInt(key, it.ordinal) } }
}

/** The header's row of a tab with nothing to filter: the sort chip alone, and the sheet it opens. */
@Composable
fun SortOnlyFilterBar(label: String, sheet: @Composable (dismiss: () -> Unit) -> Unit) {
    var showSheet by remember { mutableStateOf(false) }
    if (showSheet) sheet { showSheet = false }
    AukAccentFilterBar {
        item { AukSortChip(label) { showSheet = true } }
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
            icon = Icons.Rounded.People,
            selected = selectedAccount == null && !showLocalOnly && !showPrivateOnly
        ) { onAll(); close() }
        SortOption(stringResource(R.string.label_local_memory), Icons.Rounded.PhoneAndroid, showLocalOnly) { onLocalOnly(); close() }
        SortOption(stringResource(R.string.contact_filter_private), Icons.Rounded.Lock, showPrivateOnly) { onPrivateOnly(); close() }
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

/** Whether names are filed by last name, as the contacts' sort says. */
@Composable
fun rememberSortByLastName(): Boolean {
    val prefs = koinInject<PreferenceManager>()
    val changed by prefs.settingsChanged.collectAsState()
    return remember(changed) { prefs.getInt(PreferenceManager.KEY_CONTACT_SORT_ORDER, 0) == ContactSort.LAST_NAME }
}

/** The favorites' order, and whether they show as a grid or as rows. */
@Composable
fun FavoritesSortSheet(
    sort: FavoritesSort,
    onSort: (FavoritesSort) -> Unit,
    layout: FavoritesLayout,
    onLayout: (FavoritesLayout) -> Unit,
    onDismissRequest: () -> Unit
) {
    ChoiceSheet(stringResource(R.string.favorites_sort_title), onDismissRequest) { _ ->
        SortGroupLabel(stringResource(R.string.sort_group_by))
        favoritesSortChoices().forEach { choice ->
            SortOption(choice.label, choice.icon, sort == choice.value, choice.hint) { onSort(choice.value) }
        }
        SortGroupLabel(stringResource(R.string.sort_group_display))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AukToggleButton(
                checked = layout == FavoritesLayout.Grid,
                onCheckedChange = { onLayout(FavoritesLayout.Grid) },
                label = stringResource(R.string.favorites_layout_grid),
                icon = Icons.Rounded.GridView,
                modifier = Modifier.weight(1f)
            )
            AukToggleButton(
                checked = layout == FavoritesLayout.List,
                onCheckedChange = { onLayout(FavoritesLayout.List) },
                label = stringResource(R.string.favorites_layout_list),
                icon = Icons.Rounded.ViewAgenda,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
