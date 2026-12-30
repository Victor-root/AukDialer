package auk.dialer.vroot.view.screen

import auk.dialer.vroot.view.components.LocalPrivacyMask
import auk.dialer.vroot.view.components.AukScaffold
import auk.dialer.vroot.view.theme.softAccentColors
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.matchesSearch
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.view.theme.LocalCardRoundness
import auk.dialer.vroot.view.components.AukAvatar
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukFilterChip
import auk.dialer.vroot.view.components.AukLoadingIndicatorView
import auk.dialer.vroot.view.theme.AukMaterialShapes
import auk.dialer.vroot.view.theme.AukShapeDefaults
import auk.dialer.vroot.view.theme.rememberAukMorphShape
import auk.dialer.vroot.view.theme.aukCornerDp
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.generated.destinations.ContactEditScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import com.ramcosta.composedestinations.result.ResultBackNavigator
import org.koin.compose.viewmodel.koinActivityViewModel
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding
import auk.dialer.vroot.view.theme.LocalAccentTextColor
import auk.dialer.vroot.controller.util.groupedByInitial

@OptIn(ExperimentalMaterial3Api::class)
@Destination<RootGraph>
@Composable
fun ContactSelectionScreen(
    navigator: DestinationsNavigator,
    resultNavigator: ResultBackNavigator<String>,
    title: String,
    actionButtonText: String,
    // Contact ids rather than their numbers: a number typed in is then no answer, and not offered.
    returnContactId: Boolean = false,
    // Off where a new contact makes no sense, as when picking numbers to block.
    offerNewContact: Boolean = true,
    searchPlaceholder: String? = null
) {
    val viewModel: ContactsViewModel = koinActivityViewModel()
    val allContacts by viewModel.allContacts.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val roundness = LocalCardRoundness.current

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilterTab by remember { mutableIntStateOf(0) }
    var selectedContactIds by remember { mutableStateOf(setOf<String>()) }
    var typedNumbers by remember { mutableStateOf(setOf<String>()) }

    val heroCornerDp = aukCornerDp(AukShapeDefaults.BaseExtraLarge, roundness)
    val itemCornerDp = aukCornerDp(AukShapeDefaults.BaseLarge, roundness)
    val logoMorph = rememberAukMorphShape(AukMaterialShapes.Cookie12Sided, AukMaterialShapes.Circle) { 0.25f }

    LaunchedEffect(Unit) {
        viewModel.fetchContacts()
    }

    val filteredContacts = remember(allContacts, searchQuery, selectedFilterTab) {
        var list = when (selectedFilterTab) {
            1 -> allContacts.filter { it.isFavorite }
            2 -> allContacts.filter { it.isPrivate }
            else -> allContacts
        }
        if (searchQuery.isNotBlank()) {
            list = list.filter { it.matchesSearch(searchQuery) }
        }
        list
    }

    val groupedContacts = remember(filteredContacts) {
        filteredContacts.groupedByInitial(byLastName = false, { it.name.trim() }, { it.name })
    }

    val totalSelectedCount = selectedContactIds.size + typedNumbers.size

    AukScaffold(
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                title = {
                    AukTopBarTitle(
                        text = if (totalSelectedCount > 0) {
                            pluralStringResource(R.plurals.selection_count_selected, totalSelectedCount, totalSelectedCount)
                        } else {
                            title
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (offerNewContact) {
                        IconButton(onClick = { navigator.navigate(ContactEditScreenDestination()) }) {
                            Icon(Icons.Outlined.PersonAdd, contentDescription = stringResource(R.string.content_desc_create_new_contact))
                        }
                    }
                    if (totalSelectedCount > 0) {
                        IconButton(onClick = {
                            selectedContactIds = emptySet()
                            typedNumbers = emptySet()
                        }) {
                            Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.action_cancel))
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (totalSelectedCount > 0) {
                ExtendedFloatingActionButton(
                    onClick = {
                        // A comma can be part of a number, as a pause.
                        val picked = if (returnContactId) {
                            selectedContactIds
                        } else {
                            allContacts.filter { it.id in selectedContactIds }.flatMap { it.phoneNumbers } + typedNumbers
                        }
                        resultNavigator.navigateBack(result = picked.joinToString("\n"))
                    },
                    // The button leaves its text out for a screen reader: the icon says it.
                    icon = { Icon(Icons.Default.Check, contentDescription = "$actionButtonText ($totalSelectedCount)") },
                    text = { Text("$actionButtonText ($totalSelectedCount)", fontWeight = FontWeight.Bold) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    ) { padding ->
        if (isLoading) {
            AukLoadingIndicatorView(modifier = Modifier.fillMaxSize())
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding.aukExceptBottom()),
                contentPadding = aukScrollContentPadding(16.dp, padding),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(heroCornerDp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    modifier = Modifier.size(52.dp),
                                    shape = logoMorph,
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Outlined.Contacts,
                                            contentDescription = null,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(R.string.contact_selection_hero_supporting, allContacts.size),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (offerNewContact) {
                                Spacer(Modifier.height(14.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { navigator.navigate(ContactEditScreenDestination()) },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(itemCornerDp)
                                    ) {
                                        Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.contact_create_title), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(searchPlaceholder ?: stringResource(R.string.search_contacts_placeholder)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.action_clear))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(heroCornerDp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AukFilterChip(
                            label = stringResource(R.string.contact_selection_filter_all, allContacts.size),
                            selected = selectedFilterTab == 0,
                            onClick = { selectedFilterTab = 0 },
                            leadingIcon = { Icon(Icons.Outlined.People, contentDescription = null) }
                        )
                        AukFilterChip(
                            label = stringResource(R.string.nav_favorites),
                            selected = selectedFilterTab == 1,
                            onClick = { selectedFilterTab = 1 },
                            leadingIcon = { Icon(Icons.Outlined.Star, contentDescription = null) }
                        )
                        AukFilterChip(
                            label = stringResource(R.string.contact_filter_private),
                            selected = selectedFilterTab == 2,
                            onClick = { selectedFilterTab = 2 },
                            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) }
                        )
                    }
                }

                val cleanQuery = searchQuery.trim()
                val offersNumber = !returnContactId && (cleanQuery.any { it.isDigit() } || cleanQuery.startsWith("+"))

                if (offersNumber) {
                    item {
                        val isCustomSelected = cleanQuery in typedNumbers
                        val toggle = { typedNumbers = if (isCustomSelected) typedNumbers - cleanQuery else typedNumbers + cleanQuery }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(itemCornerDp))
                                .clickable(onClick = toggle),
                            shape = RoundedCornerShape(itemCornerDp),
                            color = if (isCustomSelected) {
                                MaterialTheme.softAccentColors.field
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                            },
                            border = if (isCustomSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isCustomSelected,
                                    onCheckedChange = { toggle() },
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                                Surface(
                                    modifier = Modifier.size(46.dp),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Outlined.Dialpad, contentDescription = null, modifier = Modifier.size(22.dp))
                                    }
                                }
                                Spacer(Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.contact_selection_use_number, cleanQuery),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(R.string.contact_selection_tap_to_select),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (filteredContacts.isEmpty() && !offersNumber) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            shape = RoundedCornerShape(heroCornerDp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier.padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Surface(
                                    modifier = Modifier.size(64.dp),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Outlined.PersonSearch,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = stringResource(R.string.search_no_results_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.search_no_results_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    groupedContacts.forEach { (initial, contactsInGroup) ->
                        item(key = "header_$initial") {
                            Text(
                                text = initial,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = LocalAccentTextColor.current,
                                modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp)
                            )
                        }

                        items(contactsInGroup, key = { it.id }) { contact ->
                            val primaryNumber = contact.phoneNumbers.firstOrNull() ?: ""
                            val isSelected = contact.id in selectedContactIds
                            val toggle = { selectedContactIds = if (isSelected) selectedContactIds - contact.id else selectedContactIds + contact.id }

                            AukExpressiveCard(
                                modifier = Modifier.clip(RoundedCornerShape(itemCornerDp)),
                                containerColor = if (isSelected) {
                                    MaterialTheme.softAccentColors.field.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(onClick = toggle)
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { toggle() },
                                        modifier = Modifier.padding(end = 8.dp)
                                    )

                                    AukAvatar(
                                        name = contact.name,
                                        photoUri = contact.photoUri,
                                        modifier = Modifier.size(46.dp)
                                    )

                                    Spacer(Modifier.width(16.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = LocalPrivacyMask.current.name(contact.name),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (contact.isPrivate) {
                                                Spacer(Modifier.width(6.dp))
                                                Icon(
                                                    Icons.Outlined.Lock,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        if (contact.phoneNumbers.isNotEmpty()) {
                                            Text(
                                                text = if (contact.phoneNumbers.size > 1) {
                                                    stringResource(R.string.contact_selection_more_numbers, LocalPrivacyMask.current.number(primaryNumber), contact.phoneNumbers.size - 1)
                                                } else {
                                                    LocalPrivacyMask.current.number(primaryNumber)
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
}
