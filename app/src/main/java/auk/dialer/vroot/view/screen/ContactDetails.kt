package auk.dialer.vroot.view.screen

import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.util.tagFor
import auk.dialer.vroot.modal.db.NumberTagEntity
import auk.dialer.vroot.view.components.NumberTagDialog
import auk.dialer.vroot.view.components.NumberTagText
import auk.dialer.vroot.view.components.numberTagUntil
import auk.dialer.vroot.view.components.rememberTagTones
import androidx.compose.material.icons.automirrored.outlined.Label
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.view.components.LocalPrivacyMask
import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.media.RingtoneManager
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import auk.dialer.vroot.controller.util.EventDates
import androidx.compose.ui.res.pluralStringResource
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import coil.compose.AsyncImage
import coil.compose.rememberAsyncImagePainter
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.PrivateContactsLock
import auk.dialer.vroot.controller.CallLogViewModel
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.util.*
import auk.dialer.vroot.modal.data.AddressEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.EmailEntry
import auk.dialer.vroot.modal.data.PhoneNumberEntry
import auk.dialer.vroot.view.components.*
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.generated.destinations.CallLogFullScreenDestination
import com.ramcosta.composedestinations.generated.destinations.ContactEditScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinActivityViewModel
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors
import auk.dialer.vroot.view.theme.aukExceptBottom
import auk.dialer.vroot.view.theme.aukScrollContentPadding

@Composable
private fun CallBackgroundRow(
    background: String?,
    saving: Boolean,
    onClick: () -> Unit
) {
    val previewDescription = stringResource(R.string.contact_call_background_preview)
    val headline = stringResource(R.string.contact_call_background)
    val supporting = when {
        saving -> stringResource(R.string.contact_call_background_saving)
        background != null -> stringResource(R.string.contact_call_background_set)
        else -> stringResource(R.string.contact_call_background_none)
    }

    if (background == null) {
        AukListItem(
            headline = headline,
            supporting = supporting,
            leadingIcon = Icons.Default.Wallpaper,
            onClick = onClick
        )
    } else {
        AukListItem(
            headline = headline,
            supporting = supporting,
            leadingIcon = Icons.Default.Wallpaper,
            onClick = onClick,
            trailingContent = {
                AsyncImage(
                    model = background,
                    contentDescription = previewDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 56.dp, height = 40.dp)
                        .clip(MaterialTheme.shapes.small)
                )
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Destination<RootGraph>
@Composable
fun ContactDetailsScreen(
    contactId: String? = null,
    phoneNumber: String? = null,
    navigator: DestinationsNavigator,
    animatedVisibilityScope: AnimatedVisibilityScope
) {
    val prefs = org.koin.compose.koinInject<auk.dialer.vroot.controller.util.PreferenceManager>()
    val contactsViewModel: ContactsViewModel = koinActivityViewModel()
    val callLogViewModel: CallLogViewModel = koinActivityViewModel()
    val copyToClipboard = rememberClipboardCopy()

    val callIndex by callLogViewModel.callIndex.collectAsState()

    // What is already known of the contact, so the page slides in whole rather than loading.
    var fullContact by remember {
        mutableStateOf(contactId?.takeIf { it != "null" }?.let(contactsViewModel::cachedContact))
    }
    // The voicemail line stands in for a contact but is none: no favorite, edit, ringtone, storage
    // or delete applies to it, and the contacts database would refuse each of them.
    val isVoicemailEntry = fullContact?.id == "voicemail"
    // A number with no contact behind it has nothing to wait for: the page is its number and its
    // calls, shown at once, and a contact the number turns out to belong to replaces them.
    val isNumberOnly = contactId == null || contactId == "null"
    var isFullLoading by remember { mutableStateOf(fullContact == null && !(isNumberOnly && phoneNumber != null)) }
    val scope = rememberCoroutineScope()

    suspend fun loadContact(): Contact? {
        return try {
            val byId = if (contactId != null && contactId != "null") {
                contactsViewModel.getFullContactById(contactId)
            } else null
            if (byId != null) return byId
            if (phoneNumber != null) contactsViewModel.getFullContactByNumber(phoneNumber) else null
        } catch (e: Exception) {
            Journal.failed(e) { "contact page" }
            null
        }
    }

    LaunchedEffect(contactId, phoneNumber) {
        val loaded = loadContact()
        // Building the page while it slides in stalls the slide: the details land once it is still.
        snapshotFlow { animatedVisibilityScope.transition.isRunning }.first { !it }
        fullContact = loaded
        isFullLoading = false
        // Back from its edit screen, this screen starts afresh: a contact deleted there, or moved to
        // other storage under a new id, is simply not found, and only an empty page would be left.
        if (fullContact == null && phoneNumber == null && contactId != null && contactId != "null") {
            navigator.navigateUp()
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                scope.launch {
                    val updated = loadContact()
                    if (updated != null) {
                        fullContact = updated
                    } else if (fullContact != null) {
                        // The contact was deleted meanwhile, from its edit screen for one.
                        navigator.navigateUp()
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val unknownLabel = stringResource(R.string.label_unknown)
    val displayPhone = phoneNumber ?: fullContact?.phoneNumbers?.firstOrNull() ?: unknownLabel
    val displayName = fullContact?.name ?: phoneNumber ?: unknownLabel
    val privacy = LocalPrivacyMask.current
    // A number with no contact behind it is the title: in its national form.
    val shownTitle = if (fullContact?.name == null) privacy.number(displayName) else privacy.name(displayName)
    val shareContactLabel = stringResource(R.string.contact_share)

    val context = LocalContext.current
    // A hidden contact's page closes once the private contacts lock again, the app having left the
    // screen: back on the private contacts, the phone's lock is asked again.
    val lockedOut = fullContact?.isHidden == true && !PrivateContactsLock.isUnlocked &&
        PrivateContactsLock.isAvailable(context)
    LaunchedEffect(lockedOut) {
        if (lockedOut) navigator.navigateUp()
    }
    val callLauncher = rememberCallLauncher()
    val messageLauncher = rememberMessageLauncher()
    val emailLauncher = rememberEmailLauncher()
    val videoLauncher = rememberVideoLauncher()

    var showQrDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showNumberSelectionDialog by remember { mutableStateOf(false) }
    var pendingSocialAction by remember { mutableStateOf<((String) -> Unit)?>(null) }
    var selectionTitle by remember { mutableStateOf("") }

    var favoriteNumber by remember { mutableStateOf<String?>(null) }
    var favoriteEmail by remember { mutableStateOf<String?>(null) }
    var callBackground by remember { mutableStateOf<String?>(null) }
    var backgroundSaving by remember { mutableStateOf(false) }
    var showBackgroundDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val contactsVM: ContactsViewModel = koinActivityViewModel()

    LaunchedEffect(fullContact) {
        fullContact?.id?.let {
            favoriteNumber = prefs.getFavoriteNumber(it)
            favoriteEmail = prefs.getFavoriteEmail(it)
        }
    }

    // A number that is no contact can carry a tag of its own.
    val tagStore = org.koin.compose.koinInject<auk.dialer.vroot.controller.util.NumberTagStore>()
    val numberTags by tagStore.tags.collectAsState()
    LaunchedEffect(tagStore) { withContext(Dispatchers.IO) { tagStore.load() } }
    val taggableNumber = phoneNumber?.takeIf { fullContact == null && !isVoicemailEntry && it != unknownLabel && it.isNotEmpty() }
    val numberTag = remember(taggableNumber, numberTags) { numberTags?.tagFor(taggableNumber) }
    var showTagDialog by remember { mutableStateOf(false) }

    var blockedVersion by remember { mutableIntStateOf(0) }
    val knownNumbers = remember(fullContact, phoneNumber) {
        ((fullContact?.phoneNumbers ?: emptyList()) + listOfNotNull(phoneNumber)).distinct()
    }
    // Each check asks the system's blocked numbers list, off the main thread.
    val blockedNumbers by produceState(emptySet<String>(), knownNumbers, blockedVersion) {
        value = withContext(Dispatchers.IO) {
            knownNumbers.filter { BlockedNumbersManager.isBlocked(context, it) }.toSet()
        }
    }
    val isNumberBlocked: (String) -> Boolean = { number ->
        blockedNumbers.any { areNumbersEqual(it, number) }
    }

    val backgroundContactId = fullContact?.id?.takeIf { it.isNotBlank() }
    val backgroundNumbers = knownNumbers
    val backgroundKeys = remember(backgroundNumbers) {
        CallBackgroundStore.numberKeys(backgroundNumbers)
    }
    val backgroundAvailable = backgroundContactId != null || backgroundKeys.isNotEmpty()
    val backgroundErrorMessage = stringResource(R.string.contact_call_background_error)
    val backgroundNoTargetMessage = stringResource(R.string.contact_call_background_no_target)

    LaunchedEffect(backgroundContactId, backgroundNumbers) {
        callBackground = CallBackgroundStore.peek(context, backgroundContactId, backgroundNumbers)
    }

    val backgroundPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }.noted { "contact page" }
            scope.launch {
                backgroundSaving = true
                val saved = CallBackgroundStore.save(
                    context,
                    backgroundContactId,
                    backgroundNumbers,
                    uri
                )
                backgroundSaving = false
                if (saved) {
                    callBackground = CallBackgroundStore.peek(context, backgroundContactId, backgroundNumbers)
                } else {
                    snackbarHostState.showSnackbar(backgroundErrorMessage)
                }
            }
        }
    }

    val onBackgroundClick: () -> Unit = {
        when {
            !backgroundAvailable -> {
                scope.launch { snackbarHostState.showSnackbar(backgroundNoTargetMessage) }
            }
            callBackground != null -> showBackgroundDialog = true
            else -> backgroundPickerLauncher.launch(arrayOf("image/*"))
        }
    }

    val contactLogs = remember(fullContact, phoneNumber, callIndex) {
        callIndex.callsOf(fullContact?.id, fullContact?.phoneNumbers.orEmpty() + listOfNotNull(phoneNumber))
    }

    val isFavorite = fullContact?.isFavorite ?: false
    val listState = rememberLazyListState()
    val showButton by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 2
        }
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val uri = result.data?.let {
                IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            }
            // The contacts convention: no ringtone is stored as an empty value, the default ringtone
            // as no value at all. The picker hands back no URI for "None".
            val stored = when {
                uri == null -> ""
                RingtoneManager.isDefault(uri) -> null
                else -> uri.toString()
            }
            if (fullContact != null) {
                contactsViewModel.setCustomRingtone(fullContact!!.id, stored)
                fullContact = fullContact!!.copy(customRingtone = stored)
            }
        }
    }

    val openWhatsApp = { num: String -> SocialUtils.openWhatsApp(context, num) }
    val openTelegram = { num: String -> SocialUtils.openTelegram(context, num) }
    val openSignal = { num: String -> SocialUtils.openSignal(context, num) }

    val shareContactText = stringResource(R.string.contact_share_text, displayName, displayPhone)
    val shareContact = {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareContactText)
        }
        context.startActivity(Intent.createChooser(intent, shareContactLabel))
    }

    val onNumberActionClick = { action: (String) -> Unit, title: String ->
        if (fullContact != null && fullContact!!.phoneNumbers.size > 1) {
            selectionTitle = title
            pendingSocialAction = { action(it) }
            showNumberSelectionDialog = true
        } else {
            action(displayPhone)
        }
    }

    if (showDeleteDialog) {
        AukConfirmationDialog(
            onDismissRequest = { showDeleteDialog = false },
            onConfirm = {
                val targetId = fullContact?.id?.takeIf { it.isNotBlank() } ?: contactId
                if (targetId != null) {
                    contactsVM.deleteContact(targetId)
                    navigator.navigateUp()
                }
            },
            title = stringResource(R.string.contact_delete_dialog_title),
            message = stringResource(R.string.contact_delete_dialog_message),
            confirmLabel = stringResource(R.string.action_delete),
            icon = Icons.Default.Delete,
            isDestructive = true
        )
    }

    if (showNumberSelectionDialog && fullContact != null) {
        val mobileLabel = stringResource(R.string.label_mobile)
        AukSelectionDialog(
            onDismissRequest = { showNumberSelectionDialog = false },
            title = selectionTitle,
            items = fullContact!!.phoneNumbers,
            itemLabel = { privacy.number(it) },
            onItemSelected = { pendingSocialAction?.invoke(it) },
            itemSupporting = { mobileLabel },
            icon = Icons.Default.Phone,
            itemIcon = { if (areNumbersEqual(favoriteNumber, it)) Icons.Default.Star else Icons.Default.Phone },
            isSelected = { areNumbersEqual(favoriteNumber, it) }
        )
    }

    if (showBackgroundDialog) {
        AukDialog(
            onDismissRequest = { showBackgroundDialog = false },
            title = stringResource(R.string.contact_call_background),
            icon = Icons.Default.Wallpaper,
            dismissButton = {
                TextButton(onClick = { showBackgroundDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        ) {
            callBackground?.let { current ->
                AsyncImage(
                    model = current,
                    contentDescription = stringResource(R.string.contact_call_background_preview),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(MaterialTheme.shapes.large)
                )
                Spacer(Modifier.height(12.dp))
            }
            AukListItem(
                headline = if (callBackground != null) {
                    stringResource(R.string.contact_call_background_change)
                } else {
                    stringResource(R.string.contact_call_background_choose)
                },
                leadingIcon = Icons.Default.Image,
                onClick = {
                    showBackgroundDialog = false
                    backgroundPickerLauncher.launch(arrayOf("image/*"))
                }
            )
            if (callBackground != null) {
                AukListItem(
                    headline = stringResource(R.string.contact_call_background_remove),
                    leadingIcon = Icons.Default.Delete,
                    onClick = {
                        showBackgroundDialog = false
                        scope.launch {
                            CallBackgroundStore.clear(context, backgroundContactId, backgroundNumbers)
                            callBackground = null
                        }
                    }
                )
            }
        }
    }

    if (showTagDialog && taggableNumber != null) {
        NumberTagDialog(
            current = numberTag,
            onDismissRequest = { showTagDialog = false },
            onSave = { label, duration, color ->
                showTagDialog = false
                scope.launch(Dispatchers.IO) { tagStore.set(taggableNumber, label, duration, color) }
            },
            onRemove = {
                showTagDialog = false
                scope.launch(Dispatchers.IO) { tagStore.remove(taggableNumber) }
            }
        )
    }

    if (showQrDialog) {
        AukDialog(
            onDismissRequest = { showQrDialog = false },
            title = stringResource(R.string.contact_details_qr_title),
            icon = Icons.Default.QrCode,
            confirmButton = {
                Button(
                    onClick = { showQrDialog = false },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.action_close))
                }
            }
        ) {
            val vCard = remember(displayName, displayPhone, fullContact?.emails?.firstOrNull(), privacy) {
                // The real number only: displayPhone falls back to the "Unknown" label for the screen.
                val number = phoneNumber ?: fullContact?.phoneNumbers?.firstOrNull()
                val email = fullContact?.emails?.firstOrNull()
                // In screenshot mode the code carries what the screen shows, not the real details.
                if (privacy.enabled) {
                    QrCodeUtils.generateVCard(privacy.name(displayName), number?.let(privacy::number), email?.let(privacy::text))
                } else {
                    QrCodeUtils.generateVCard(displayName, number, email)
                }
            }
            val qrBitmap = remember(vCard) { QrCodeUtils.generateQrCode(vCard, 600) }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                qrBitmap?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = stringResource(R.string.contact_details_qr_content_desc),
                        modifier = Modifier
                            .size(240.dp)
                            .background(Color.White, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    privacy.name(displayName),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
                Text(
                    privacy.number(displayPhone),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    AukScaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ScrollToTopButton(
                visible = showButton,
                onClick = {
                    scope.launch {
                        listState.scrollBackToTop()
                    }
                }
            )
        },
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                // A long name goes on a second line, never cut: the bar keeps its height.
                title = { if (!isFullLoading) AukTopBarTitle(shownTitle, maxLines = 2) },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (fullContact != null && !isVoicemailEntry) {
                        IconButton(onClick = {
                            fullContact?.let { contact ->
                                val newFavorite = !contact.isFavorite
                                fullContact = contact.copy(isFavorite = newFavorite)
                                contactsViewModel.toggleFavorite(contact)
                            }
                        }) {
                            // Filled or outlined says it all: the accent the bar is painted in would hide it.
                            Icon(
                                if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = stringResource(R.string.content_desc_favorite)
                            )
                        }
                        IconButton(onClick = {
                            fullContact?.let {
                                navigator.navigate(ContactEditScreenDestination(contactId = it.id))
                            }
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit))
                        }
                    } else if (fullContact == null && phoneNumber != null && phoneNumber != unknownLabel) {
                        IconButton(onClick = {
                            navigator.navigate(ContactEditScreenDestination(initialPhone = phoneNumber))
                        }) {
                            Icon(Icons.Default.PersonAdd, contentDescription = stringResource(R.string.action_add_contact))
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding.aukExceptBottom()).fillMaxSize()) {
            if (isFullLoading) {
                AukLoadingIndicatorView(modifier = Modifier.fillMaxSize())
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = aukScrollContentPadding(16.dp, innerPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AukAvatar(
                                name = displayName,
                                photoUri = fullContact?.photoUri,
                                modifier = Modifier.size(140.dp),
                                textStyle = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold),
                                iconSize = 72.dp
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = shownTitle,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold
                            )
                            fullContact?.nickname?.takeIf { it.isNotBlank() }?.let { nickname ->
                                Text(
                                    text = privacy.text(nickname),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            fullContact?.company?.takeIf { it.isNotBlank() }?.let { company ->
                                ContactCompanyPill(company, modifier = Modifier.padding(top = 12.dp))
                            }
                            if (taggableNumber != null) {
                                NumberTagHeader(
                                    tag = numberTag,
                                    onClick = { showTagDialog = true },
                                    modifier = Modifier.padding(top = 12.dp)
                                )
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AukExpressiveButton(
                                icon = Icons.Default.Call,
                                label = stringResource(R.string.contact_details_call),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                onClick = {
                                    callLauncher.dial(if (fullContact == null) displayPhone else "", fullContact)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            AukExpressiveButton(
                                icon = Icons.AutoMirrored.Filled.Message,
                                label = stringResource(R.string.action_message),
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                onClick = {
                                    messageLauncher.sendMessage(if (fullContact == null) displayPhone else "", fullContact)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            if (fullContact == null) {
                                AukExpressiveButton(
                                    icon = Icons.Default.PersonAdd,
                                    label = stringResource(R.string.contact_add_to_contacts),
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    onClick = {
                                        navigator.navigate(
                                            ContactEditScreenDestination(
                                                initialPhone = displayPhone
                                            )
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                val numberBlocked = isNumberBlocked(displayPhone)
                                AukExpressiveButton(
                                    icon = if (numberBlocked) Icons.Default.LockOpen else Icons.Default.Block,
                                    label = if (numberBlocked) stringResource(R.string.action_unblock_number) else stringResource(R.string.action_block_number),
                                    containerColor = if (numberBlocked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                                    onClick = {
                                        if (numberBlocked) {
                                            BlockedNumbersManager.unblock(context, displayPhone)
                                        } else {
                                            BlockedNumbersManager.block(context, displayPhone)
                                        }
                                        blockedVersion++
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                AukExpressiveButton(
                                    icon = Icons.Default.VideoCall,
                                    label = stringResource(R.string.contact_details_video),
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    onClick = {
                                        videoLauncher.startVideoCall(displayPhone, fullContact)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                if (fullContact?.emails?.isNotEmpty() == true) {
                                    AukExpressiveButton(
                                        icon = Icons.Default.Email,
                                        label = stringResource(R.string.label_email),
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        onClick = { emailLauncher.sendEmail("", fullContact) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    item {
                        val lastUsed = fullContact?.id?.let { prefs.getLastUsedNumber(it) }
                        val mobileLabel = stringResource(R.string.label_mobile)
                        val bulletFavorite = stringResource(R.string.contact_bullet_favorite)
                        val bulletRecent = stringResource(R.string.contact_bullet_recent)
                        AukExpressiveCard(title = stringResource(R.string.contact_details_info_title), icon = Icons.Default.Info) {
                            if (fullContact != null) {
                                val phoneEntries = remember(fullContact) {
                                    val fc = fullContact ?: return@remember emptyList()
                                    if (fc.phones.isNotEmpty()) fc.phones
                                    else deduplicateNumbers(fc.phoneNumbers).map { PhoneNumberEntry(it) }
                                }
                                phoneEntries.forEachIndexed { index, phoneEntry ->
                                    val number = phoneEntry.number
                                    val typeText = ContactTypeLabels.phoneTypeLabel(context, phoneEntry.type, phoneEntry.label)
                                    val isRecent = lastUsed != null && areNumbersEqual(lastUsed, number)
                                    val isFav = areNumbersEqual(favoriteNumber, number)

                                    var showMenu by remember { mutableStateOf(false) }

                                    Box {
                                        AukListItem(
                                            headline = privacy.number(number),
                                            supporting = buildString {
                                                append(typeText.ifBlank { mobileLabel })
                                                if (isFav) append(bulletFavorite)
                                                if (isRecent) append(bulletRecent)
                                            },
                                            leadingIcon = Icons.Default.Phone,
                                            trailingIcon = if (isFav) Icons.Default.Star else if (isRecent) Icons.Default.History else null,
                                            onClick = { callLauncher.dial(number, fullContact) },
                                            onLongClick = { showMenu = true }
                                        )

                                        AukDropdownMenu(
                                            expanded = showMenu,
                                            onDismissRequest = { showMenu = false }
                                        ) {
                                            AukDropdownMenuItem(
                                                text = { Text(if (isFav) stringResource(R.string.contact_clear_favorite) else stringResource(R.string.contact_set_as_favorite)) },
                                                onClick = {
                                                    showMenu = false
                                                    fullContact?.id?.let { cid ->
                                                        if (isFav) {
                                                            prefs.setFavoriteNumber(cid, null)
                                                            prefs.setFavoriteSim(cid, null)
                                                            favoriteNumber = null
                                                        } else {
                                                            prefs.setFavoriteNumber(cid, number)
                                                            favoriteNumber = number
                                                        }
                                                    }
                                                },
                                                leadingIcon = { Icon(if (isFav) Icons.Default.StarOutline else Icons.Default.Star, null) }
                                            )
                                            AukDropdownMenuItem(
                                                text = { Text(stringResource(R.string.contact_copy_to_clipboard)) },
                                                onClick = {
                                                    showMenu = false
                                                    copyToClipboard(number)
                                                },
                                                leadingIcon = { Icon(Icons.Default.ContentCopy, null) }
                                            )
                                            val numberBlocked = isNumberBlocked(number)
                                            AukDropdownMenuItem(
                                                text = { Text(if (numberBlocked) stringResource(R.string.action_unblock_number) else stringResource(R.string.action_block_number)) },
                                                onClick = {
                                                    showMenu = false
                                                    if (numberBlocked) {
                                                        BlockedNumbersManager.unblock(context, number)
                                                    } else {
                                                        BlockedNumbersManager.block(context, number)
                                                    }
                                                    blockedVersion++
                                                },
                                                leadingIcon = { Icon(if (numberBlocked) Icons.Default.LockOpen else Icons.Default.Block, null) }
                                            )
                                        }
                                    }
                                    if (index < phoneEntries.size - 1 || fullContact?.emails?.isNotEmpty() == true) {
                                        AukDivider(Modifier.padding(horizontal = 16.dp))
                                    }
                                }
                                val emailEntries = remember(fullContact) {
                                    val fc = fullContact ?: return@remember emptyList()
                                    if (fc.emailEntries.isNotEmpty()) fc.emailEntries
                                    else fc.emails.map { EmailEntry(it) }
                                }
                                emailEntries.forEachIndexed { index, emailEntry ->
                                    val email = emailEntry.address
                                    val emailTypeText = ContactTypeLabels.emailTypeLabel(context, emailEntry.type, emailEntry.label)
                                    val isFav = email == favoriteEmail
                                    var showMenu by remember { mutableStateOf(false) }

                                    Box {
                                        AukListItem(
                                            headline = privacy.text(email),
                                            supporting = emailTypeText.ifBlank { stringResource(R.string.label_email) } + if (isFav) stringResource(R.string.contact_bullet_favorite) else "",
                                            leadingIcon = Icons.Default.Email,
                                            onClick = { emailLauncher.sendEmail(email, fullContact) },
                                            onLongClick = { showMenu = true }
                                        )

                                        AukDropdownMenu(
                                            expanded = showMenu,
                                            onDismissRequest = { showMenu = false }
                                        ) {
                                            AukDropdownMenuItem(
                                                text = { Text(if (isFav) stringResource(R.string.contact_clear_default) else stringResource(R.string.contact_set_as_default)) },
                                                onClick = {
                                                    showMenu = false
                                                    if (isFav) {
                                                        prefs.setFavoriteEmail(fullContact!!.id, null)
                                                        favoriteEmail = null
                                                    } else {
                                                        prefs.setFavoriteEmail(fullContact!!.id, email)
                                                        favoriteEmail = email
                                                    }
                                                },
                                                leadingIcon = { Icon(if (isFav) Icons.Default.StarOutline else Icons.Default.Star, null) }
                                            )
                                            AukDropdownMenuItem(
                                                text = { Text(stringResource(R.string.contact_copy_to_clipboard)) },
                                                onClick = {
                                                    showMenu = false
                                                    copyToClipboard(email)
                                                },
                                                leadingIcon = { Icon(Icons.Default.ContentCopy, null) }
                                            )
                                        }
                                    }
                                    if (index < emailEntries.size - 1) {
                                        AukDivider(Modifier.padding(horizontal = 16.dp))
                                    }
                                }
                            } else if (phoneNumber != null && phoneNumber != unknownLabel) {
                                var showMenu by remember { mutableStateOf(false) }
                                Box {
                                    AukListItem(
                                        headline = privacy.number(phoneNumber),
                                        supporting = stringResource(R.string.label_unknown_number),
                                        leadingIcon = Icons.Default.Phone,
                                        onClick = { callLauncher.dial(phoneNumber, null) },
                                        onLongClick = { showMenu = true }
                                    )

                                    AukDropdownMenu(
                                        expanded = showMenu,
                                        onDismissRequest = { showMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.contact_add_to_contacts)) },
                                            onClick = {
                                                showMenu = false
                                                navigator.navigate(
                                                    ContactEditScreenDestination(
                                                        initialPhone = phoneNumber
                                                    )
                                                )
                                            },
                                            leadingIcon = { Icon(Icons.Default.PersonAdd, null) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(if (numberTag == null) R.string.number_tag_add else R.string.number_tag_edit)) },
                                            onClick = {
                                                showMenu = false
                                                showTagDialog = true
                                            },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Label, null) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.contact_copy_to_clipboard)) },
                                            onClick = {
                                                showMenu = false
                                                copyToClipboard(phoneNumber)
                                            },
                                            leadingIcon = { Icon(Icons.Default.ContentCopy, null) }
                                        )
                                        val numberBlocked = isNumberBlocked(phoneNumber)
                                        DropdownMenuItem(
                                            text = { Text(if (numberBlocked) stringResource(R.string.action_unblock_number) else stringResource(R.string.action_block_number)) },
                                            onClick = {
                                                showMenu = false
                                                if (numberBlocked) {
                                                    BlockedNumbersManager.unblock(context, phoneNumber)
                                                } else {
                                                    BlockedNumbersManager.block(context, phoneNumber)
                                                }
                                                blockedVersion++
                                            },
                                            leadingIcon = { Icon(if (numberBlocked) Icons.Default.LockOpen else Icons.Default.Block, null) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val addressEntries = fullContact?.let { contact ->
                        contact.addressEntries.ifEmpty { contact.addresses.map { AddressEntry(it) } }
                    }.orEmpty()
                    if (addressEntries.isNotEmpty()) {
                        item {
                            AukExpressiveCard(title = stringResource(R.string.contact_details_addresses_title), icon = Icons.Default.LocationOn) {
                                addressEntries.forEachIndexed { index, addressEntry ->
                                    val address = addressEntry.address
                                    AukListItem(
                                        headline = privacy.text(address),
                                        supporting = ContactTypeLabels.addressTypeLabel(context, addressEntry.type, addressEntry.label)
                                            .ifBlank { stringResource(R.string.label_address) },
                                        leadingIcon = ContactTypeLabels.addressTypeIcon(addressEntry.type),
                                        onClick = {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(address)}"))
                                            context.startActivity(intent)
                                        }
                                    )
                                    if (index < addressEntries.size - 1) {
                                        AukDivider(Modifier.padding(horizontal = 16.dp))
                                    }
                                }
                            }
                        }
                    }

                    val events = fullContact?.events.orEmpty()
                    if (events.isNotEmpty()) {
                        item {
                            AukExpressiveCard(title = stringResource(R.string.contact_details_dates_title), icon = Icons.Default.Event) {
                                events.forEachIndexed { index, event ->
                                    val typeLabel = ContactTypeLabels.eventTypeLabel(context, event.type, event.label)
                                    // A birthday with its year also tells how old the contact is.
                                    val age = EventDates.parse(event.date)
                                        ?.takeIf { event.type == ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY && !privacy.enabled }
                                        ?.let { EventDates.age(it) }
                                    AukListItem(
                                        headline = privacy.text(EventDates.format(event.date)),
                                        supporting = if (age != null) {
                                            "$typeLabel · ${pluralStringResource(R.plurals.contact_age, age, age)}"
                                        } else {
                                            typeLabel
                                        },
                                        leadingIcon = ContactTypeLabels.eventTypeIcon(event.type),
                                        onClick = { copyToClipboard(EventDates.format(event.date)) }
                                    )
                                    if (index < events.size - 1) {
                                        AukDivider(Modifier.padding(horizontal = 16.dp))
                                    }
                                }
                            }
                        }
                    }

                    if (fullContact?.notes?.isNotBlank() == true) {
                        item {
                            var showNotesMenu by remember { mutableStateOf(false) }
                            AukExpressiveCard(title = stringResource(R.string.label_notes), icon = Icons.AutoMirrored.Filled.Notes) {
                                Box {
                                    Text(
                                        text = privacy.text(fullContact!!.notes!!),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .combinedClickable(
                                                onClick = { showNotesMenu = true },
                                                onLongClick = { showNotesMenu = true }
                                            )
                                            .padding(16.dp),
                                        style = MaterialTheme.typography.bodyLarge
                                    )

                                    AukDropdownMenu(
                                        expanded = showNotesMenu,
                                        onDismissRequest = { showNotesMenu = false }
                                    ) {
                                        AukDropdownMenuItem(
                                            text = { Text(stringResource(R.string.contact_copy_to_clipboard)) },
                                            onClick = {
                                                showNotesMenu = false
                                                copyToClipboard(fullContact!!.notes!!)
                                            },
                                            leadingIcon = { Icon(Icons.Default.ContentCopy, null) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (contactLogs.isNotEmpty()) {
                        item {
                            AukExpressiveCard(title = stringResource(R.string.contact_recent_activity_title), icon = Icons.Default.History) {
                                Column(modifier = Modifier.animateContentSize()) {
                                    contactLogs.take(3).forEachIndexed { index, log ->
                                        CallLogTileSimple(
                                            log = log,
                                            onCallClick = {
                                                callLauncher.dial(log.number, fullContact)
                                            }
                                        )
                                        if (index < 2 && index < contactLogs.size - 1) {
                                            AukDivider(Modifier.padding(horizontal = 16.dp))
                                        }
                                    }

                                    if (contactLogs.size > 3) {
                                        val finalContactId = if (fullContact?.id != null) fullContact!!.id else if (contactId != "null") contactId else null
                                        TextButton(
                                            onClick = {
                                                navigator.navigate(CallLogFullScreenDestination(
                                                    contactId = finalContactId,
                                                    phoneNumber = phoneNumber
                                                ))
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(stringResource(R.string.contact_show_full_history))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!isVoicemailEntry) item {
                        val whatsAppLabel = stringResource(R.string.brand_whatsapp)
                        val telegramLabel = stringResource(R.string.brand_telegram)
                        val signalLabel = stringResource(R.string.brand_signal)
                        AukExpressiveCard(title = stringResource(R.string.label_social_apps), icon = Icons.AutoMirrored.Filled.Chat) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(8.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                AukExpressiveButton(
                                    painter = rememberAsyncImagePainter("file:///android_asset/icons/whatsapp.png"),
                                    label = whatsAppLabel,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    size = 52.dp,
                                    iconSize = 32.dp,
                                    onClick = { onNumberActionClick(openWhatsApp, whatsAppLabel) }
                                )
                                AukExpressiveButton(
                                    painter = rememberAsyncImagePainter("file:///android_asset/icons/telegram.png"),
                                    label = telegramLabel,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    size = 52.dp,
                                    iconSize = 32.dp,
                                    onClick = { onNumberActionClick(openTelegram, telegramLabel) }
                                )
                                AukExpressiveButton(
                                    painter = rememberAsyncImagePainter("file:///android_asset/icons/signal.png"),
                                    label = signalLabel,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    size = 52.dp,
                                    iconSize = 32.dp,
                                    onClick = { onNumberActionClick(openSignal, signalLabel) }
                                )
                            }
                        }
                    }

                    if (fullContact == null && backgroundAvailable) {
                        item {
                            AukExpressiveCard(
                                title = stringResource(R.string.contact_settings_title),
                                icon = Icons.Default.Settings
                            ) {
                                CallBackgroundRow(
                                    background = callBackground,
                                    saving = backgroundSaving,
                                    onClick = onBackgroundClick
                                )
                            }
                        }
                    }

                    val fc = fullContact
                    if (fc != null && !isVoicemailEntry) {
                        item {
                            val defaultRingtoneLabel = stringResource(R.string.ringtone_default)
                            val customRingtoneLabel = stringResource(R.string.ringtone_custom)
                            val selectRingtoneLabel = stringResource(R.string.contact_select_ringtone)
                            AukExpressiveCard(title = stringResource(R.string.contact_settings_title), icon = Icons.Default.Settings) {
                                val noRingtoneLabel = stringResource(R.string.ringtone_none)
                                val currentRingtone = when (val uriStr = fc.customRingtone) {
                                    null -> defaultRingtoneLabel
                                    "" -> noRingtoneLabel
                                    else -> runCatching { RingtoneManager.getRingtone(context, Uri.parse(uriStr))?.getTitle(context) }.noted { "contact page" }.getOrNull() ?: customRingtoneLabel
                                }

                                AukListItem(
                                    headline = stringResource(R.string.contact_custom_ringtone),
                                    supporting = currentRingtone,
                                    leadingIcon = Icons.Default.MusicNote,
                                    onClick = {
                                        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, selectRingtoneLabel)
                                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                                            putExtra(
                                                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                                when (val current = fc.customRingtone) {
                                                    null -> android.provider.Settings.System.DEFAULT_RINGTONE_URI
                                                    "" -> null
                                                    else -> Uri.parse(current)
                                                }
                                            )
                                        }
                                        ringtonePickerLauncher.launch(intent)
                                    }
                                )
                                AukDivider(Modifier.padding(horizontal = 16.dp))
                                CallBackgroundRow(
                                    background = callBackground,
                                    saving = backgroundSaving,
                                    onClick = onBackgroundClick
                                )
                                AukDivider(Modifier.padding(horizontal = 16.dp))
                                val contactNumbers = fc.phoneNumbers
                                val contactBlocked = contactNumbers.isNotEmpty() && contactNumbers.all { isNumberBlocked(it) }
                                AukListItem(
                                    headline = if (contactBlocked) stringResource(R.string.contact_unblock) else stringResource(R.string.contact_block),
                                    supporting = if (contactBlocked) stringResource(R.string.contact_unblock_supporting) else stringResource(R.string.contact_block_supporting),
                                    leadingIcon = if (contactBlocked) Icons.Default.LockOpen else Icons.Default.Block,
                                    onClick = {
                                        contactNumbers.forEach { number ->
                                            if (contactBlocked) {
                                                BlockedNumbersManager.unblock(context, number)
                                            } else {
                                                BlockedNumbersManager.block(context, number)
                                            }
                                        }
                                        blockedVersion++
                                    }
                                )
                                AukDivider(Modifier.padding(horizontal = 16.dp))
                                AukListItem(
                                    headline = shareContactLabel,
                                    supporting = stringResource(R.string.contact_share_description),
                                    leadingIcon = Icons.Default.Share,
                                    onClick = shareContact
                                )
                                AukDivider(Modifier.padding(horizontal = 16.dp))
                                AukListItem(
                                    headline = stringResource(R.string.contact_qr_code),
                                    supporting = stringResource(R.string.contact_qr_code_description),
                                    leadingIcon = Icons.Outlined.QrCode2,
                                    onClick = { showQrDialog = true }
                                )
                                AukDivider(Modifier.padding(horizontal = 16.dp))
                                AukListItem(
                                    headline = if (fc.isPrivate) stringResource(R.string.contact_move_to_public_storage) else stringResource(R.string.private_contacts_make_private_action),
                                    supporting = if (fc.isPrivate) stringResource(R.string.contact_visible_to_other_apps) else stringResource(R.string.contact_hidden_from_other_apps),
                                    leadingIcon = if (fc.isPrivate) Icons.Default.LockOpen else Icons.Default.Lock,
                                    onClick = {
                                        if (fc.isPrivate) {
                                            contactsViewModel.makeContactPublic(fc.id)
                                        } else {
                                            contactsViewModel.makeContactPrivate(fc.id)
                                        }
                                        navigator.navigateUp()
                                    }
                                )
                                AukDivider(Modifier.padding(horizontal = 16.dp))
                                AukListItem(
                                    headline = stringResource(R.string.action_delete),
                                    supporting = stringResource(R.string.contact_remove_from_device),
                                    leadingIcon = Icons.Default.Delete,
                                    onClick = { showDeleteDialog = true }
                                )
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(100.dp)) }
                }
            }
        }
    }
}

/** A number's tag in a pill, with when it ends, or the button that adds one. */
@Composable
private fun NumberTagHeader(tag: NumberTagEntity?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (tag == null) {
        TextButton(onClick = onClick, modifier = modifier) {
            Icon(Icons.AutoMirrored.Outlined.Label, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.number_tag_add))
        }
        return
    }
    val tones = rememberTagTones(tag.color)
    val onContainer = tones?.onContainer ?: MaterialTheme.colorScheme.onSecondaryContainer
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = tones?.container ?: MaterialTheme.colorScheme.secondaryContainer,
            contentColor = onContainer
        ) {
            NumberTagText(
                tag = tag.label,
                style = MaterialTheme.typography.labelLarge,
                color = onContainer,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
        tag.expiresAt?.let { end ->
            Text(
                text = numberTagUntil(end),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}
