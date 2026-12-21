package auk.dialer.vroot.modal.`interface`

import android.accounts.Account
import android.net.Uri
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactSaveResult

interface IContactsRepository {
    /** Hidden private contacts included, flagged so: each list decides whether to show them. */
    fun getContacts(includePrivate: Boolean = true): List<Contact>
    fun getContactById(contactId: String): Contact?

    /**
     * Every contact in the device address book with all its numbers and emails, including those
     * with no number. Private contacts are not part of it: they have their own export.
     */
    fun getDeviceContactsWithDetails(): List<Contact>
    /** Null for a hidden contact's number, which is then shown as unknown. */
    fun getContactByNumber(number: String): Contact?
    fun toggleFavorite(contactId: String, isFavorite: Boolean)
    /**
     * Creates or updates [contact]. An existing contact whose isPrivate no longer matches where it is
     * stored is moved to the other storage.
     */
    fun saveContact(contact: Contact): ContactSaveResult
    fun deleteContact(contactId: String)
    fun deleteContacts(contactIds: List<String>)
    fun moveContacts(contactIds: List<String>, accountName: String?, accountType: String?)
    fun getAvailableAccounts(): List<Account>

    /**
     * The cloud account the system puts new contacts in when that is its default. Device storage
     * then takes no contact from any app. Null when device storage is open or the system cannot tell.
     */
    fun getCloudDefaultAccount(): Account?
    fun setCustomRingtone(contactId: String, ringtoneUri: String?)
    fun formatAllPhoneNumbers(onProgress: ((current: Int, total: Int) -> Unit)? = null)

    /** Hides or shows again the private contacts among [contactIds]; the others have no such state. */
    fun setContactsHidden(contactIds: List<String>, hidden: Boolean)
    fun makeContactPrivate(contactId: String)
    fun makeContactPublic(contactId: String)
    fun exportPrivateContacts(uri: Uri)
    fun importPrivateContacts(uri: Uri)
}