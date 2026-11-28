package auk.dialer.vroot.view.screen.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Gradient
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.components.AukDivider
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.AukSelectListItem
import auk.dialer.vroot.view.screen.ExpressiveBackground
import auk.dialer.vroot.view.screen.HeroAvatar
import auk.dialer.vroot.view.screen.HorizontalSwipeToAnswer
import auk.dialer.vroot.view.screen.IPhoneSwipeToAnswer
import auk.dialer.vroot.view.screen.IncomingCallButtons
import auk.dialer.vroot.view.screen.VerticalSwipeToAnswer
import auk.dialer.vroot.view.screen.settings.CallBackgroundPickerDialog
import auk.dialer.vroot.view.screen.settings.IncomingCallUiPreview
import auk.dialer.vroot.view.screen.settings.callBackgroundStyleLabel
import org.koin.compose.koinInject

/** The incoming call screen: its background and the way to answer, shown ringing. */
@Composable
internal fun CallScreenPage() {
    val prefs = koinInject<PreferenceManager>()
    var background by remember {
        mutableIntStateOf(prefs.getInt(PreferenceManager.KEY_CALL_BACKGROUND_STYLE, PreferenceManager.CALL_BACKGROUND_ANIMATED))
    }
    var answerMode by remember { mutableIntStateOf(prefs.getInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, 0)) }
    var showBackgroundPicker by rememberSaveable { mutableStateOf(false) }

    OnboardingPage(
        title = stringResource(R.string.onboarding_call_title),
        description = stringResource(R.string.onboarding_call_description),
        icon = Icons.Outlined.PhoneInTalk
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            PhonePreview(width = 200.dp, height = 400.dp) { IncomingCallPreview(background, answerMode) }
        }
        AukExpressiveCard {
            AukListItem(
                headline = stringResource(R.string.settings_call_background_style),
                supporting = callBackgroundStyleLabel(background),
                leadingIcon = Icons.Outlined.Gradient,
                onClick = { showBackgroundPicker = true }
            )
            AukDivider(Modifier.padding(horizontal = 16.dp))
            AukSelectListItem(
                headline = stringResource(R.string.settings_call_incoming_ui),
                supporting = stringResource(R.string.settings_call_incoming_ui_supporting),
                leadingIcon = Icons.Outlined.PhoneInTalk,
                options = answerModeOptions(),
                selectedValue = answerMode,
                onValueChange = {
                    answerMode = it
                    prefs.setInt(PreferenceManager.KEY_INCOMING_CALL_UI_MODE, it)
                },
                preview = { value -> IncomingCallUiPreview(value) }
            )
        }
    }

    if (showBackgroundPicker) {
        CallBackgroundPickerDialog(
            selected = background,
            onSelect = {
                background = it
                prefs.setInt(PreferenceManager.KEY_CALL_BACKGROUND_STYLE, it)
            },
            onDismissRequest = { showBackgroundPicker = false }
        )
    }
}

/** A call ringing, on the call screen's own background and with its own answer control. */
@Composable
private fun IncomingCallPreview(background: Int, answerMode: Int) {
    // The photo style needs a caller with a photo: the settings' stand-in picture shows it.
    val samplePhoto = if (background == PreferenceManager.CALL_BACKGROUND_PHOTO) {
        "android.resource://${LocalContext.current.packageName}/${R.drawable.call_background_sample_photo}"
    } else {
        null
    }
    Box(modifier = Modifier.fillMaxSize()) {
        ExpressiveBackground(photoUri = samplePhoto, backgroundUri = null, style = background)
        Column(
            modifier = Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 96.dp, bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            HeroAvatar(photoUri = samplePhoto)
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.settings_call_background_preview_caller),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.call_status_incoming),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f))
            when (answerMode) {
                1 -> IncomingCallButtons(onAnswer = {}, onDecline = {})
                2 -> IPhoneSwipeToAnswer(onAnswer = {}, onDecline = {}, onMessage = {})
                3 -> VerticalSwipeToAnswer(onAnswer = {}, onDecline = {})
                else -> HorizontalSwipeToAnswer(onAnswer = {}, onDecline = {})
            }
        }
    }
}

/** The ways to answer a call, each named, as the call settings list them. */
@Composable
internal fun answerModeOptions(): List<Pair<String, Int>> = listOf(
    stringResource(R.string.settings_call_incoming_ui_horizontal_swipe) to 0,
    stringResource(R.string.settings_call_incoming_ui_buttons) to 1,
    stringResource(R.string.settings_call_incoming_ui_slide_ios) to 2,
    stringResource(R.string.settings_call_incoming_ui_vertical_swipe) to 3
)
