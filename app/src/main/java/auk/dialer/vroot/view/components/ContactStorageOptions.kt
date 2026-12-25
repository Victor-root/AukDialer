package auk.dialer.vroot.view.components

import android.accounts.Account
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.ContactStorage
import auk.dialer.vroot.controller.util.ContactUtils

/** A place a contact can be saved in, [key] being one of [ContactStorage]. */
@Immutable
data class ContactStorageOption(
    val key: String,
    val label: String,
    val supporting: String,
    val icon: ImageVector,
    val enabled: Boolean = true
)

/**
 * The app's private storage, the phone's own and [accounts]. The phone's own cannot be used where the
 * system only takes new contacts into a [cloudDefaultAccount].
 */
@Composable
fun rememberContactStorageOptions(accounts: List<Account>, cloudDefaultAccount: Account?): List<ContactStorageOption> {
    val context = LocalContext.current
    val privacy = LocalPrivacyMask.current
    val privateTitle = stringResource(R.string.contact_edit_private_storage)
    val privateDescription = stringResource(R.string.contact_edit_private_storage_description)
    val localTitle = stringResource(R.string.label_local_memory)
    val localUnavailable = stringResource(R.string.contact_edit_local_memory_unavailable)
    val localEnabled = cloudDefaultAccount == null
    return remember(accounts, localEnabled, privacy, privateTitle, privateDescription, localTitle, localUnavailable) {
        listOf(
            ContactStorageOption(ContactStorage.PRIVATE, privateTitle, privateDescription, Icons.Default.Lock),
            ContactStorageOption(
                ContactStorage.LOCAL, localTitle, if (localEnabled) "" else localUnavailable, Icons.Default.CloudOff, localEnabled
            )
        ) + accounts.map { account ->
            ContactStorageOption(
                key = ContactStorage.of(account),
                label = ContactUtils.getAccountTitle(context, account, privacy),
                supporting = ContactUtils.getAccountSubtitle(context, account, privacy).orEmpty(),
                icon = ContactUtils.getAccountIcon(account)
            )
        }
    }
}
