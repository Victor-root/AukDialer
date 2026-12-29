package auk.dialer.vroot.view.components

import auk.dialer.vroot.view.theme.LocalCollapsingHeader
import auk.dialer.vroot.view.theme.LocalContentBehindHeader
import auk.dialer.vroot.view.theme.LocalAccentTextColor
import auk.dialer.vroot.view.components.mainPagePadding
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import auk.dialer.vroot.controller.util.subtitle
import auk.dialer.vroot.R
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.controller.util.ContactUtils
import auk.dialer.vroot.controller.util.PreferenceManager
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import auk.dialer.vroot.controller.util.indexLetter

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun AZListScroll(
    contacts: List<Contact>,
    navigator: DestinationsNavigator,
    modifier: Modifier = Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    selectedIds: Set<String> = emptySet(),
    onToggleSelection: (String) -> Unit = {},
    grouped: Map<Char, List<Contact>>? = null
) {
    val contactPage = rememberContactPageOpener(navigator)
    val prefs = org.koin.compose.koinInject<auk.dialer.vroot.controller.util.PreferenceManager>()
    val settingsState by prefs.settingsChanged.collectAsState()

    val displayOrder = remember(settingsState) { prefs.getInt(PreferenceManager.KEY_CONTACT_DISPLAY_ORDER, 0) }

    ListScrollHaptics(listState, prefs)

    val finalGrouped = remember(contacts, grouped) {
        if (grouped != null) return@remember grouped
        
        val mainGroups = contacts.groupBy { indexLetter(it.name) }.toMutableMap()

        val finalMap = linkedMapOf<Char, List<Contact>>()

        mainGroups.keys.filter { it.isLetter() }.sorted().forEach { char ->
            finalMap[char] = mainGroups[char]!!
        }

        val hashGroup = mainGroups['#']
        if (hashGroup != null) finalMap['#'] = hashGroup

        finalMap
    }

    val alphabetIndices = remember(finalGrouped) {
        val map = mutableMapOf<Char, Int>()
        var currentIndex = 0
        finalGrouped.forEach { (char, contactsForChar) ->
            map[char] = currentIndex
            currentIndex += 1 + contactsForChar.size
        }
        map
    }

    val alphabet = remember(alphabetIndices) { alphabetIndices.keys.toList() }

    val scope = rememberCoroutineScope()
    var draggingChar by remember { mutableStateOf<Char?>(null) }
    // The letter last jumped to. Near the end of the list its section cannot reach the top, where the
    // highlight is read from, so it stays highlighted until the list is scrolled by hand.
    var jumpedChar by remember { mutableStateOf<Char?>(null) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) jumpedChar = null }
    }

    val scrollingChar by remember(alphabetIndices) {
        derivedStateOf {
            val firstVisible = listState.firstVisibleItemIndex
            jumpedChar ?: alphabetIndices.entries
                .filter { it.value <= firstVisible }
                .maxByOrNull { it.value }
                ?.key ?: alphabetIndices.keys.firstOrNull()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        val behindHeader = LocalContentBehindHeader.current
        val header = LocalCollapsingHeader.current
        val unknownLabel = stringResource(R.string.label_unknown)
        val privacy = LocalPrivacyMask.current
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = mainPagePadding(top = 8.dp, bottom = 100.dp)
        ) {
            finalGrouped.entries.forEach { (initial, contactsForChar) ->
                // A letter sticks to the top of the list, which lies behind a glass header.
                if (behindHeader) {
                    item(key = "header:$initial", contentType = "header") { ContactsLetterHeader(initial) }
                } else {
                    stickyHeader(key = "header:$initial", contentType = "header") { ContactsLetterHeader(initial) }
                }

                itemsIndexed(
                    contactsForChar,
                    key = { _, contact -> contact.id },
                    contentType = { _, _ -> "contact" }
                ) { index, contact ->
                    val isLast = index == contactsForChar.lastIndex
                    val displayName = if (contact.name.isNotEmpty()) {
                        privacy.name(contact.name, ContactUtils.formatContactName(contact.name, displayOrder))
                    } else {
                        contact.phoneNumbers.firstOrNull()?.let { privacy.number(it) } ?: unknownLabel
                    }
                    // Right side leaves room for the alphabet index bar so its letters don't sit on
                    // top of the card's own border.
                    AukExpressiveCardSegment(
                        isFirst = index == 0,
                        isLast = isLast,
                        isCompact = true,
                        selected = selectedIds.contains(contact.id),
                        modifier = Modifier
                            .padding(start = MainPageSideMargin, end = 36.dp)
                            .padding(bottom = if (isLast) 8.dp else 0.dp)
                    ) {
                        AukListItem(
                            headline = displayName,
                            supporting = contact.subtitle?.let(privacy::text),
                            headlineMaxLines = 2,
                            avatarName = contact.name,
                            photoUri = contact.photoUri,
                            onClick = {
                                if (selectedIds.isNotEmpty()) {
                                    onToggleSelection(contact.id)
                                } else {
                                    contactPage.open(contact.id)
                                }
                            },
                            onLongClick = {
                                onToggleSelection(contact.id)
                            },
                            selected = selectedIds.contains(contact.id),
                            isCompact = true
                        )
                    }
                }
            }
        }

        AlphabetSideBar(
            alphabet = alphabet,
            selectedChar = { draggingChar ?: scrollingChar },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 4.dp),
            onLetterSelected = { char ->
                // A drag reports every move: only a new letter scrolls.
                if (char == draggingChar) return@AlphabetSideBar
                draggingChar = char
                jumpedChar = char
                val index = alphabetIndices[char] ?: return@AlphabetSideBar
                // The letter lands clear of a glass header: hidden, that room would show as a gap.
                if (behindHeader) header?.state?.heightOffset = 0f
                scope.launch { listState.scrollToItem(index) }
            },
            onDragEnd = { draggingChar = null }
        )

        LetterBubble(letter = { draggingChar }, modifier = Modifier.align(Alignment.Center))
    }
}

/**
 * The letter being dragged to, large in the middle of the list. Read in here alone, as the bar's
 * highlight is in the bar: read by the list around them, each new letter recomposed all of it.
 */
@Composable
private fun LetterBubble(letter: () -> Char?, modifier: Modifier = Modifier) {
    val shown = letter() ?: return
    Surface(
        modifier = modifier.size(100.dp),
        shape = RoundedCornerShape(40.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 8.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = shown.toString(),
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

/** The letter heading its contacts in the list. */
@Composable
fun ContactsLetterHeader(letter: Char) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 2.dp)
    ) {
        Text(
            text = letter.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = LocalAccentTextColor.current,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

@Composable
fun AlphabetSideBar(
    alphabet: List<Char>,
    selectedChar: () -> Char?,
    modifier: Modifier = Modifier,
    onLetterSelected: (Char) -> Unit,
    onDragEnd: () -> Unit
) {
    var columnHeight by remember { mutableStateOf(0) }
    val verticalPadding = 8.dp

    Surface(
        modifier = modifier
            .width(24.dp)
            .wrapContentHeight()
            .onGloballyPositioned { columnHeight = it.size.height }
            .pointerInput(alphabet) {
                // The letter under y, measured on the letters alone, without the bar's own padding.
                fun letterAt(y: Float): Char? {
                    val padding = verticalPadding.toPx()
                    val lettersHeight = columnHeight - 2 * padding
                    if (lettersHeight <= 0f || alphabet.isEmpty()) return null
                    val index = ((y - padding) / (lettersHeight / alphabet.size)).toInt()
                    return alphabet[index.coerceIn(0, alphabet.lastIndex)]
                }
                // Started at once: the first touch is what starts this block, and detectors launched
                // the usual way only began listening after it had gone by, losing the first tap.
                coroutineScope {
                    // A plain tap jumps too: a drag only starts once the finger has moved.
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        detectTapGestures { offset ->
                            letterAt(offset.y)?.let(onLetterSelected)
                            onDragEnd()
                        }
                    }
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        detectVerticalDragGestures(
                            onDragStart = { offset -> letterAt(offset.y)?.let(onLetterSelected) },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() }
                        ) { change, _ ->
                            letterAt(change.position.y)?.let(onLetterSelected)
                        }
                    }
                }
            },
        color = Color.Transparent,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(vertical = verticalPadding),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val selected = selectedChar()
            alphabet.forEach { char ->
                val isSelected = char == selected

                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = char.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}
