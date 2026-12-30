package auk.dialer.vroot.view.screen.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.AlphabetSideBar
import auk.dialer.vroot.view.components.AukExpressiveCardSegment
import auk.dialer.vroot.view.components.ContactsLetterHeader
import auk.dialer.vroot.view.components.AukListItem
import auk.dialer.vroot.view.components.TopBar
import auk.dialer.vroot.view.components.rememberHeaderSearchState
import auk.dialer.vroot.view.screen.settings.AvatarSettingsCard
import com.ramcosta.composedestinations.navigation.EmptyDestinationsNavigator

/** How contacts' avatars look, shown on a contact list. */
@Composable
internal fun ContactsPage() {
    CenteredPreview { PhonePreview { ContactsPreview() } }
    Piece { AvatarSettingsCard() }
}

/** The contacts tab as the app shows it: made-up contacts filed by letter, the letters at the side. */
@Composable
private fun ContactsPreview() {
    val photo = samplePhotoUri()
    val groups = listOf(
        'A' to listOf(SampleContact("Aaron Mitchell", "Globex"), SampleContact("Ava Thompson")),
        'B' to listOf(SampleContact("Benjamin Hayes")),
        'C' to listOf(SampleContact("Chloe Ramirez", "Initech"), SampleContact("Connor Walsh")),
        'D' to listOf(SampleContact("Daniel Foster", photoUri = photo)),
        'E' to listOf(SampleContact("Emma Brooks"), SampleContact("Ethan Cole", "Acme Corp")),
        'G' to listOf(SampleContact("Grace Kim")),
        'L' to listOf(SampleContact("Liam Carter"), SampleContact("Lucy Nguyen", "Hooli")),
        'M' to listOf(SampleContact("Mason Hughes"))
    )
    PreviewScreen(
        header = {
            TopBar(
                navigator = EmptyDestinationsNavigator,
                title = stringResource(R.string.nav_contacts),
                search = rememberHeaderSearchState()
            )
        }
    ) {
        Box(modifier = Modifier.weight(1f)) {
            PreviewList(modifier = Modifier.fillMaxSize().padding(top = 8.dp)) {
                groups.forEach { (letter, contacts) ->
                    ContactsLetterHeader(letter)
                    contacts.forEachIndexed { index, contact ->
                        val isLast = index == contacts.lastIndex
                        // Clear of the letters at the side, as in the list itself.
                        AukExpressiveCardSegment(
                            isFirst = index == 0,
                            isLast = isLast,
                            isCompact = true,
                            modifier = Modifier
                                .padding(start = 16.dp, end = 36.dp)
                                .padding(bottom = if (isLast) 8.dp else 0.dp)
                        ) {
                            Piece(detail = true) {
                                AukListItem(
                                    headline = contact.name,
                                    supporting = contact.company,
                                    avatarName = contact.name,
                                    photoUri = contact.photoUri,
                                    onClick = {},
                                    isCompact = true
                                )
                            }
                        }
                    }
                }
            }
            Piece(detail = true) {
                AlphabetSideBar(
                    alphabet = ('A'..'Z').toList(),
                    selectedChar = { 'A' },
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp),
                    onLetterSelected = {},
                    onDragEnd = {}
                )
            }
        }
    }
}

private data class SampleContact(val name: String, val company: String? = null, val photoUri: String? = null)
