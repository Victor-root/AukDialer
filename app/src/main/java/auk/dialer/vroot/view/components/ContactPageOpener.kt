package auk.dialer.vroot.view.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import auk.dialer.vroot.controller.ContactsViewModel
import com.ramcosta.composedestinations.generated.destinations.ContactDetailsScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinActivityViewModel

/**
 * Opens contact pages once their details are loaded, a few milliseconds after the tap. Opened on what
 * the list knows of the contact, a page changed as its details landed, after its slide: buttons,
 * numbers and their types, emails.
 */
@Stable
class ContactPageOpener internal constructor(
    private val scope: CoroutineScope,
    private val contactsViewModel: ContactsViewModel,
    private val navigator: DestinationsNavigator
) {
    private var opening: Job? = null

    /** The page of [contactId], or of [phoneNumber] for a number that is no contact. A tap while one opens is ignored. */
    fun open(contactId: String?, phoneNumber: String? = null) {
        if (opening?.isActive == true) return
        opening = scope.launch {
            contactId?.takeIf { it != "null" }?.let { contactsViewModel.prefetchFullContact(it) }
            navigator.navigate(ContactDetailsScreenDestination(contactId = contactId, phoneNumber = phoneNumber))
        }
    }
}

@Composable
fun rememberContactPageOpener(navigator: DestinationsNavigator): ContactPageOpener {
    val contactsViewModel: ContactsViewModel = koinActivityViewModel()
    val scope = rememberCoroutineScope()
    return remember(navigator, contactsViewModel, scope) { ContactPageOpener(scope, contactsViewModel, navigator) }
}
