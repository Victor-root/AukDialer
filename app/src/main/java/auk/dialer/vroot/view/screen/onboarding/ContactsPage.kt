package auk.dialer.vroot.view.screen.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.TopBar
import auk.dialer.vroot.view.components.rememberHeaderSearchState
import auk.dialer.vroot.view.screen.settings.AvatarSettingsCard
import com.ramcosta.composedestinations.navigation.EmptyDestinationsNavigator

/** How contacts' avatars look, shown on a contact list. */
@Composable
internal fun ContactsPage() {
    OnboardingPage(
        title = stringResource(R.string.onboarding_contacts_title),
        description = stringResource(R.string.onboarding_contacts_description),
        icon = Icons.Outlined.Contacts
    ) {
        CenteredPreview { ContactsPreview() }
        AvatarSettingsCard()
    }
}

/** The contacts tab's rows, with made-up contacts, one of them with a photo. */
@Composable
private fun ContactsPreview() {
    val photo = "android.resource://${LocalContext.current.packageName}/${R.drawable.call_background_sample_photo}"
    val contacts = listOf(
        "Ava Thompson" to null,
        "Daniel Foster" to photo,
        "Emma Brooks" to null,
        "Grace Kim" to null,
        "Liam Carter" to null
    )
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        TopBar(
            navigator = EmptyDestinationsNavigator,
            title = stringResource(R.string.nav_contacts),
            search = rememberHeaderSearchState(),
            hasFilters = false
        )
        AukExpressiveCard(modifier = Modifier.padding(12.dp)) {
            contacts.forEach { (name, photoUri) ->
                AukListItem(headline = name, avatarName = name, photoUri = photoUri, onClick = {})
            }
        }
    }
}
