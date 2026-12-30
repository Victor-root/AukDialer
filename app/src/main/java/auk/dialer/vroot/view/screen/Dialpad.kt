package auk.dialer.vroot.view.screen

import auk.dialer.vroot.controller.journal.onOff
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.view.theme.callButtonColors
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.Backdrop
import auk.dialer.vroot.view.theme.LocalContentBehindHeader
import auk.dialer.vroot.view.components.DialKeyCompactHeight
import auk.dialer.vroot.view.components.DialKeyHeight
import auk.dialer.vroot.view.components.DialKeySurface
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import auk.dialer.vroot.view.components.rememberContactPageOpener
import auk.dialer.vroot.view.components.LocalPrivacyMask
import android.content.Context
import android.content.Intent
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.PhoneAccountHandle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.compose.rememberAsyncImagePainter
import auk.dialer.vroot.controller.util.unbroken
import auk.dialer.vroot.controller.util.subtitle
import auk.dialer.vroot.BuildConfig
import kotlinx.coroutines.delay
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.AukTopBarTitle
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.util.AukHaptics
import auk.dialer.vroot.controller.util.DialpadTones
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.SocialUtils
import auk.dialer.vroot.controller.ShizukuBridge
import auk.dialer.vroot.view.components.*
import auk.dialer.vroot.view.components.AukTextButton
import auk.dialer.vroot.view.screen.transitions.SlideUpTransitions
import kotlin.concurrent.thread
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.generated.destinations.ContactEditScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel
import auk.dialer.vroot.view.theme.aukAccentTopAppBarColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class,
    ExperimentalComposeUiApi::class
)
@Destination<RootGraph>(style = SlideUpTransitions::class)
@Composable
fun DialPadScreen(
    navController: NavController,
    navigator: DestinationsNavigator,
    initialNumber: String? = null,
    openedByOtherApp: Boolean = false
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val contactsVM: ContactsViewModel = koinActivityViewModel()
    val prefs = koinInject<PreferenceManager>()
    val settingsState by prefs.settingsChanged.collectAsState()

    val allContacts by contactsVM.allContacts.collectAsState()
    // Saved, so turning the phone does not wipe the number being typed.
    var textFieldValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initialNumber ?: ""))
    }
    val number = textFieldValue.text

    var showSocialDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = number.isNotEmpty()) {
        textFieldValue = TextFieldValue("")
    }

    // Opened by a tel: link or another app, Back goes back there in one press, as it does with
    // other phone apps, instead of clearing the number and then showing this app's home screen.
    BackHandler(enabled = openedByOtherApp) {
        val activity = context as? android.app.Activity
        navigator.navigateUp()
        if (activity != null) {
            val inOwnTask = activity.getSystemService(android.app.ActivityManager::class.java)
                .appTasks.any { it.taskInfo?.taskId == activity.taskId }
            // A copy stacked for this link (over the other app's screen, or over this app's
            // own) closes; this app's own window then steps aside, kept as the user left it.
            if (!activity.isTaskRoot) activity.finish()
            if (inOwnTask) activity.moveTaskToBack(true)
        }
    }

    val onDigitClick = { digit: String ->
        val selection = textFieldValue.selection
        val text = textFieldValue.text
        val newText = text.substring(0, selection.start) + digit + text.substring(selection.end)
        val newSelection = TextRange(selection.start + digit.length)
        textFieldValue = TextFieldValue(newText, newSelection)
    }

    val onBackspace = {
        val selection = textFieldValue.selection
        if (selection.collapsed) {
            if (selection.start > 0) {
                val newText = number.substring(0, selection.start - 1) + number.substring(selection.start)
                textFieldValue = TextFieldValue(newText, TextRange(selection.start - 1))
            }
        } else {
            val newText = number.substring(0, selection.start) + number.substring(selection.end)
            textFieldValue = TextFieldValue(newText, TextRange(selection.start))
        }
    }

    // A hardware keyboard types too: the number field itself takes no input, the on-screen keys do.
    val keyFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { keyFocus.requestFocus() }
    val onHardwareKey = { event: KeyEvent ->
        val typed = event.nativeKeyEvent.unicodeChar.toChar()
        when {
            event.type != KeyEventType.KeyDown -> false
            typed in "0123456789*#+" -> { onDigitClick(typed.toString()); true }
            event.key == Key.Backspace -> { onBackspace(); true }
            else -> false
        }
    }

    // Made and released off the main thread: both talk to the audio service over binder and can
    // briefly block, made in the frame that opened the dialpad, released in its closing slide.
    val toneGenerator by produceState<ToneGenerator?>(null) {
        val generator = withContext(NonCancellable + Dispatchers.IO) {
            DialpadTones.generator(DialpadTones.volume(prefs))
        }
        try {
            value = generator
            awaitCancellation()
        } finally {
            generator?.let { thread { it.release() } }
        }
    }

    val t9Enabled by remember(settingsState) {
        mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_T9_DIALING, true))
    }
    val speedDialEnabled by remember(settingsState) {
        mutableStateOf(prefs.getBoolean(PreferenceManager.KEY_SPEED_DIAL, true))
    }
    val displayOrder by remember(settingsState) {
        mutableIntStateOf(prefs.getInt(PreferenceManager.KEY_CONTACT_DISPLAY_ORDER, 0))
    }

    val isKnownSecretCode = remember {
        { input: String ->
            val knownExact = setOf(
                "*#06#", "*#07#", "*#0*#", "*#0228#", "*#9900#", "*#1234#", "*#0808#",
                "*#9090#", "*#2663#", "*#800#", "*#808#", "*#888#", "*#899#", "*#6776#"
            )
            if (input in knownExact) true
            else if (input.startsWith("*#*#") && input.endsWith("#*#*") && input.length >= 9) true
            else if (input.startsWith("##") && input.endsWith("##") && input.length >= 6) true
            else false
        }
    }

    val scope = rememberCoroutineScope()
    var shownImeis by remember { mutableStateOf<List<String>>(emptyList()) }

    // The IMEI is reserved to system apps: read through Shizuku when it runs, otherwise shown by
    // the system's own device info screen.
    fun showImei() {
        scope.launch {
            val imeis = ShizukuBridge.service()
                ?.let { service -> runCatching { service.deviceImeis().toList() }.noted { "dialpad" }.getOrNull() }
                .orEmpty()
            if (imeis.isNotEmpty()) {
                shownImeis = imeis
            } else {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.noted { "dialpad" }
            }
        }
    }

    /** Runs a code the dialpad handles itself. False when nothing took it. */
    fun handleSecretCode(code: String): Boolean = if (code == IMEI_CODE) {
        showImei()
        true
    } else {
        auk.dialer.vroot.controller.util.processSecretCode(context, code)
    }

    if (shownImeis.isNotEmpty()) {
        ImeiDialog(imeis = shownImeis, onDismissRequest = { shownImeis = emptyList() })
    }

    LaunchedEffect(number) {
        // A code runs by itself only once typed: from another app or a web link, it waits for the call button.
        if (number == initialNumber) return@LaunchedEffect
        val cleanNumber = number.replace(" ", "")
        if (isKnownSecretCode(cleanNumber) && handleSecretCode(cleanNumber)) {
            textFieldValue = TextFieldValue("")
        }
    }

    val callLauncher = rememberCallLauncher()
    val callLines = rememberCallLines()
    val contactPage = rememberContactPageOpener(navigator)

    val searchableContacts by contactsVM.searchableContacts.collectAsState()
    val searchResults = remember(number, searchableContacts, t9Enabled) {
        val query = number.replace(" ", "")
        if (query.isEmpty()) emptyList()
        else searchableContacts.asSequence()
            .filter { it.matchesDialled(query, byLetters = t9Enabled) }
            .take(50)
            .map { it.contact to it.numberDialled(query, byLetters = t9Enabled) }
            .toList()
    }

    if (BuildConfig.DEBUG_TOOLS) {
        LaunchedEffect(searchResults) {
            // Once the typing pauses: a line for each key would tell how many there were.
            delay(TYPING_PAUSE_MS)
            if (number.isNotEmpty()) {
                Journal.note { "dialpad: ${searchResults.size} matches among ${searchableContacts.size} contacts, by letters ${onOff(t9Enabled)}" }
            }
        }
    }

    val performCall = { targetNumber: String, contactId: String?, account: PhoneAccountHandle? ->
        val cleanNumber = targetNumber.replace(" ", "")
        // The same codes as those caught while typing. Network codes such as ##21# (cancel call
        // forwarding) are not among them: they have to reach the carrier as a call.
        if (isKnownSecretCode(cleanNumber)) {
            if (handleSecretCode(cleanNumber)) {
                textFieldValue = TextFieldValue("")
            } else {
                val contact = allContacts.find { it.id == contactId }
                callLauncher.dial(targetNumber, contact, account)
            }
        } else {
            val contact = allContacts.find { it.id == contactId }
            callLauncher.dial(targetNumber, contact, account)
            
            if (cleanNumber.startsWith("*") && cleanNumber.endsWith("#")) {
                textFieldValue = TextFieldValue("")
            }
        }
    }

    AukScaffold(
        modifier = Modifier
            .focusRequester(keyFocus)
            .focusable()
            .onKeyEvent(onHardwareKey),
        topBar = {
            TopAppBar(
                colors = aukAccentTopAppBarColors(),
                title = { AukTopBarTitle(stringResource(R.string.dialpad_title)) },
                navigationIcon = {
                    IconButton(onClick = { navigator.navigateUp() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (number.isNotEmpty()) {
                        IconButton(onClick = { showSocialDialog = true }) {
                            Icon(Icons.AutoMirrored.Filled.Chat, stringResource(R.string.label_social_apps))
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        // Side by side when the phone is turned: stacked, the keypad leaves no room for its last row
        // and the call button.
        val configuration = LocalConfiguration.current
        val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        // On a short screen the keypad gives up some height, or it hid the contacts found.
        val shortScreen = !landscape && isShortCallScreen(configuration)
        val glass = LocalContentBehindHeader.current
        val resultsBackdrop = rememberLayerBackdrop()
        val density = LocalDensity.current
        var keypadHeight by remember { mutableStateOf(0.dp) }

        // The room the info area keeps at its top and bottom for a glass header and keypad over it.
        val infoArea: @Composable (Modifier, Dp, Dp) -> Unit = { areaModifier, headerRoom, keypadRoom ->
            BoxWithConstraints(modifier = areaModifier) {
                val freeHeight = maxHeight - headerRoom - keypadRoom

                // Left out when the space above the keypad is too short to hold it: squeezed in,
                // it showed as a sliver under the header.
                if (number.isEmpty() && freeHeight >= DialpadHintMinHeight) {
                    // Scaled from the space actually left above the keypad on this device, between
                    // the two sizes already checked on a small phone and a tall emulator screen.
                    val heightRatio = ((freeHeight - 320.dp) / (500.dp - 320.dp)).coerceIn(0f, 1f)
                    val iconBoxSize = 64.dp + (88.dp - 64.dp) * heightRatio
                    val iconSize = 30.dp + (iconBoxSize - 64.dp) * 0.25f
                    val iconCornerRadius = 20.dp + (iconBoxSize - 64.dp) * (1f / 3f)

                    Column(
                        modifier = Modifier.fillMaxSize().padding(top = headerRoom, bottom = keypadRoom),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = RoundedCornerShape(iconCornerRadius),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.size(iconBoxSize)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Dialpad,
                                    null,
                                    modifier = Modifier.size(iconSize),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.dialpad_start_dialing),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            stringResource(R.string.dialpad_start_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                if (searchResults.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 6.dp + headerRoom, bottom = 16.dp + keypadRoom)
                    ) {
                        itemsIndexed(searchResults) { index, (contact, contactNumber) ->
                            val isFirst = index == 0
                            val isLast = index == searchResults.size - 1

                            Surface(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                shape = when {
                                    isFirst && isLast -> RoundedCornerShape(28.dp)
                                    isFirst -> RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                                    isLast -> RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
                                    else -> androidx.compose.ui.graphics.RectangleShape
                                },
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Column(
                                    modifier = Modifier.padding(
                                        top = if (isFirst) 8.dp else 0.dp,
                                        bottom = if (isLast) 8.dp else 0.dp
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            val privacy = LocalPrivacyMask.current
                                            AukListItem(
                                                headline = privacy.name(contact.name, auk.dialer.vroot.controller.util.ContactUtils.formatContactName(contact.name, displayOrder)),
                                                supporting = buildString {
                                                    contact.subtitle?.let { append("${privacy.text(it)} • ") }
                                                    contactNumber?.let { append(privacy.number(it).unbroken()) }
                                                }.ifEmpty { null },
                                                headlineMaxLines = 2,
                                                supportingMaxLines = 2,
                                                avatarName = contact.name,
                                                photoUri = contact.photoUri,
                                                onClick = { contactPage.open(contact.id) }
                                            )
                                        }
                                        contactNumber?.let { num ->
                                            IconButton(
                                                onClick = { performCall(num, contact.id, null) },
                                                modifier = Modifier.padding(end = 8.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Call,
                                                    contentDescription = stringResource(R.string.content_desc_call_named, LocalPrivacyMask.current.name(contact.name)),
                                                    tint = MaterialTheme.callButtonColors.icon
                                                )
                                            }
                                        }
                                    }
                                    if (!isLast) {
                                        AukDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Glass over the results running on behind it, where the glass effect is on.
        val keypadPanel: @Composable (Modifier, Backdrop?) -> Unit = { panelModifier, backdrop ->
            val panelShape = if (landscape) {
                RoundedCornerShape(topStart = 36.dp, bottomStart = 36.dp)
            } else {
                RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)
            }
            val panelColor = MaterialTheme.colorScheme.surfaceContainerLow
            val keysOverGlass = backdrop != null
            Surface(
                modifier = panelModifier,
                color = glassContainerColor(backdrop, panelColor),
                // Glass casts its own: an elevation shadow would show through it.
                shadowElevation = if (backdrop == null) 16.dp else 0.dp,
                shape = panelShape
            ) {
                Box {
                    if (backdrop != null) {
                        GlassPanelBackground(backdrop, panelShape, panelColor, GlassPanelEdge.Top)
                    }
                    // The panel reaches the bottom of the screen, behind the navigation bar, and only
                    // its keys stay above it. Turned, the navigation bar is at its side, and a phone too
                    // short for the whole keypad scrolls it rather than hiding the call button.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (landscape) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                            .padding(
                                top = if (landscape) 6.dp else if (shortScreen) 12.dp else 24.dp,
                                bottom = innerPadding.calculateBottomPadding(),
                                end = if (landscape) innerPadding.calculateEndPadding(layoutDirection) else 0.dp
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        InterceptPlatformTextInput(
                            interceptor = { _, _ ->
                                awaitCancellation()
                            }
                        ) {
                            val numberStyle = if (landscape) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displayMedium
                            // As tall at every size of the number, or the keypad would move while typing.
                            BoxWithConstraints(
                                modifier = Modifier.padding(horizontal = 16.dp).height(with(density) { numberStyle.lineHeight.toDp() }),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicTextField(
                                    value = textFieldValue,
                                    onValueChange = { textFieldValue = it },
                                    textStyle = numberStyle.copy(
                                        fontSize = numberStyle.fontSize * rememberNumberScale(number, numberStyle, constraints.maxWidth),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    ),
                                    keyboardOptions = KeyboardOptions(
                                        showKeyboardOnFocus = false,
                                        keyboardType = KeyboardType.Number
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color.Transparent),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    singleLine = true,
                                    decorationBox = { innerTextField ->
                                        Box(contentAlignment = Alignment.Center) {
                                            if (number.isEmpty()) {
                                                Text(
                                                    "",
                                                    style = MaterialTheme.typography.displayMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                        alpha = 0.5f
                                                    )
                                                )
                                            }
                                            innerTextField()
                                        }
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(if (landscape) 4.dp else if (shortScreen) 8.dp else 16.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (landscape) 4.dp else 8.dp, start = 4.dp, end = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (landscape) 4.dp else if (shortScreen) 6.dp else 8.dp)
                        ) {
                            val keys = listOf(
                                listOf("1", "2", "3"),
                                listOf("4", "5", "6"),
                                listOf("7", "8", "9"),
                                listOf("*", "0", "#")
                            )

                            val subKeys = mapOf(
                                "1" to "   ", "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL",
                                "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ", "0" to "+"
                            )

                            keys.forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    row.forEach { key ->
                                        DialPadKey(
                                            number = key,
                                            letters = subKeys[key] ?: "",
                                            compact = landscape,
                                            height = if (landscape) DialKeyCompactHeight else if (shortScreen) DialKeyShortHeight else DialKeyHeight,
                                            overGlass = keysOverGlass,
                                            toneGenerator = toneGenerator,
                                            context = context,
                                            onClick = onDigitClick,
                                            onLongClick = { digit ->
                                                // 0 has no speed dial slot (they run from 2 to 9): it always types +.
                                                if (digit == "0") {
                                                    onDigitClick("+")
                                                } else if (speedDialEnabled && number.isEmpty()) {
                                                    val mapping = prefs.getString("speed_dial_$digit", null)
                                                    // The number is after the last "|": the name before it may hold one too.
                                                    val speedNumber = mapping?.takeIf { "|" in it }?.substringAfterLast("|")
                                                    if (speedNumber != null) {
                                                        callLauncher.dial(speedNumber, null)
                                                    } else {
                                                        Journal.note { "dialpad: held a key without a speed dial number" }
                                                    }
                                                } else {
                                                    Journal.note { "dialpad: held a key, speed dial is ${if (speedDialEnabled) "for an empty number only" else "off"}" }
                                                }
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(if (landscape) 4.dp else if (shortScreen) 2.dp else 8.dp))

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 24.dp, end = 24.dp, bottom = if (landscape) 0.dp else if (shortScreen) 6.dp else 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    modifier = Modifier.align(Alignment.CenterStart),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    DialerActionExpressive(
                                        onClick = {
                                            navigator.navigate(
                                                ContactEditScreenDestination(
                                                    initialPhone = number
                                                )
                                            )
                                        },
                                        icon = Icons.Default.PersonAdd,
                                        contentDescription = stringResource(R.string.action_add_contact),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        overGlass = keysOverGlass
                                    )
                                }

                                val callButtonHeight = if (landscape) 56.dp else if (shortScreen) 64.dp else 72.dp
                                if (callLines.size == 2) {
                                    SimCallButton(
                                        lines = callLines,
                                        onCall = { account -> performCall(number, null, account) },
                                        overGlass = keysOverGlass,
                                        // Clear of the buttons at its sides, on a screen too narrow for its full width.
                                        modifier = Modifier
                                            .padding(horizontal = 72.dp)
                                            .widthIn(max = SimCallButtonWidth)
                                            .fillMaxWidth()
                                            .height(callButtonHeight)
                                    )
                                } else {
                                    DialerActionExpressive(
                                        onClick = { performCall(number, null, null) },
                                        icon = Icons.Default.Call,
                                        contentDescription = stringResource(R.string.action_call),
                                        containerColor = MaterialTheme.callButtonColors.container,
                                        contentColor = MaterialTheme.callButtonColors.onContainer,
                                        modifier = Modifier.width(100.dp).height(callButtonHeight),
                                        isLarge = true,
                                        overGlass = keysOverGlass,
                                        colouredOverGlass = true
                                    )
                                }

                                Row(
                                    modifier = Modifier.align(Alignment.CenterEnd),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    DialerActionExpressive(
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            textFieldValue = TextFieldValue("")
                                        },
                                        onClick = onBackspace,
                                        icon = Icons.AutoMirrored.Filled.Backspace,
                                        contentDescription = stringResource(R.string.content_desc_backspace),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        overGlass = keysOverGlass
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (landscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = innerPadding.calculateTopPadding(),
                        start = innerPadding.calculateStartPadding(layoutDirection)
                    )
            ) {
                infoArea(Modifier.weight(1f).fillMaxHeight(), 0.dp, 0.dp)
                keypadPanel(Modifier.weight(1f).fillMaxHeight(), null)
            }
        } else if (glass) {
            // The results run on behind the header and the keypad, which are glass over them.
            Box(modifier = Modifier.fillMaxSize()) {
                infoArea(
                    Modifier
                        .fillMaxSize()
                        .layerBackdrop(resultsBackdrop)
                        .background(MaterialTheme.colorScheme.background),
                    innerPadding.calculateTopPadding(),
                    keypadHeight
                )
                keypadPanel(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .onSizeChanged { keypadHeight = with(density) { it.height.toDp() } },
                    resultsBackdrop
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
            ) {
                infoArea(Modifier.weight(1f).fillMaxWidth(), 0.dp, 0.dp)
                keypadPanel(Modifier.fillMaxWidth(), null)
            }
        }
    }

    if (showSocialDialog) {
        AukDialog(
            onDismissRequest = { showSocialDialog = false },
            title = stringResource(R.string.dialpad_connect_via_social),
            icon = Icons.AutoMirrored.Filled.Chat,
            dismissButton = {
                AukTextButton(
                    onClick = { showSocialDialog = false },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(stringResource(R.string.action_close))
                }
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AukExpressiveButton(
                    painter = rememberAsyncImagePainter("file:///android_asset/icons/whatsapp.png"),
                    label = stringResource(R.string.brand_whatsapp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    size = 52.dp,
                    iconSize = 32.dp,
                    onClick = {
                        SocialUtils.openWhatsApp(context, number)
                        showSocialDialog = false
                    }
                )
                AukExpressiveButton(
                    painter = rememberAsyncImagePainter("file:///android_asset/icons/telegram.png"),
                    label = stringResource(R.string.brand_telegram),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    size = 52.dp,
                    iconSize = 32.dp,
                    onClick = {
                        SocialUtils.openTelegram(context, number)
                        showSocialDialog = false
                    }
                )
                AukExpressiveButton(
                    painter = rememberAsyncImagePainter("file:///android_asset/icons/signal.png"),
                    label = stringResource(R.string.brand_signal),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    size = 52.dp,
                    iconSize = 32.dp,
                    onClick = {
                        SocialUtils.openSignal(context, number)
                        showSocialDialog = false
                    }
                )
            }
        }
    }
}

/** The part of its size a [number] too long for [width] is written at, down to half of it: beyond, it scrolls. */
@Composable
private fun rememberNumberScale(number: String, style: TextStyle, width: Int): Float {
    val measurer = rememberTextMeasurer()
    return remember(number, style, width) {
        // The cursor needs a little room too.
        val needed = measurer.measure(number, style, maxLines = 1, softWrap = false).size.width * 1.03f
        if (needed <= width) 1f else (width / needed).coerceAtLeast(0.5f)
    }
}

/** A key's height on a short screen. */
private val DialKeyShortHeight = 54.dp

/** The least height the empty dialpad's hint (icon, title and line below) needs to show whole. */
private val DialpadHintMinHeight = 150.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialerActionExpressive(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    containerColor: Color,
    modifier: Modifier = Modifier.size(64.dp),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    isLarge: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    overGlass: Boolean = false,
    colouredOverGlass: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) (if (isLarge) 20.dp else 16.dp) else (if (isLarge) 28.dp else 24.dp),
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "ButtonShape"
    )

    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .then(if (overGlass) Modifier.overGlass(shape) else Modifier)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                interactionSource = interactionSource,
                indication = null
            ),
        shape = shape,
        color = if (overGlass) overGlassTint(containerColor, colouredOverGlass) else containerColor,
        contentColor = contentColor
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription, modifier = Modifier.size(if (isLarge) 36.dp else 24.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialPadKey(
    number: String,
    letters: String,
    toneGenerator: ToneGenerator?,
    context: Context,
    onClick: (String) -> Unit,
    onLongClick: ((String) -> Unit)? = null,
    compact: Boolean = false,
    height: Dp = DialKeyHeight,
    overGlass: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val prefs = koinInject<PreferenceManager>()

    DialKeySurface(
        interactionSource = interactionSource,
        compact = compact,
        height = height,
        overGlass = overGlass,
        modifier = Modifier
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    if (DialpadTones.shouldPlay(context, prefs)) {
                        DialpadTones.play(toneGenerator, number)
                    }
                    if (prefs.getBoolean(PreferenceManager.KEY_DIALPAD_VIBRATION, true)) {
                        AukHaptics.play(context, AukHaptics.Vibration.Dialpad, prefs)
                    }
                    onClick(number)
                },
                onLongClick = onLongClick?.let { { it(number) } }
            )
    ) { isPressed ->
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            Text(
                text = number,
                style = when {
                    compact -> MaterialTheme.typography.headlineSmall
                    height < DialKeyHeight -> MaterialTheme.typography.headlineMedium
                    else -> MaterialTheme.typography.displaySmall
                },
                fontWeight = FontWeight.Bold,
                color = if (isPressed) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
            if (letters.isNotBlank()) {
                Text(
                    text = letters,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isPressed) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 2.sp
                )
            }
        }
    }
}

private const val IMEI_CODE = "*#06#"

/** The IMEI of each SIM slot, each one copied on tap. */
@Composable
private fun ImeiDialog(imeis: List<String>, onDismissRequest: () -> Unit) {
    val context = LocalContext.current
    val copyToClipboard = rememberClipboardCopy()
    val copiedLabel = stringResource(R.string.imei_copied)
    AukDialog(
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.imei_dialog_title),
        icon = Icons.Default.PhoneAndroid,
        confirmAction = AukDialogAction(stringResource(R.string.action_close), onDismissRequest)
    ) {
        imeis.forEachIndexed { index, imei ->
            AukListItem(
                headline = imei,
                supporting = stringResource(R.string.imei_label, index + 1),
                onClick = {
                    copyToClipboard(imei)
                    // From Android 13 the system confirms every copy itself.
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        Toast.makeText(context, copiedLabel, Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
    }
}

private const val TYPING_PAUSE_MS = 1500L
