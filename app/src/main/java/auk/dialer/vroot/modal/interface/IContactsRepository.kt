package auk.dialer.vroot.modal.`interface`

import android.accounts.Account
import android.net.Uri
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactSaveResult
import auk.dialer.vroot.modal.data.IncomingRule
import kotlinx.coroutines.flow.Flow

interface IContactsRepository {
    /** Each change of the phone's contacts, whoever makes it, or of the private ones. */
    val changes: Flow<Unit>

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
    fun isHiddenContact(number: String): Boolean
    fun toggleFavorite(contactId: String, isFavorite: Boolean)
    /**
     * Creates or updates [contact]. An existing contact whose isPrivate no longer matches where it is
     * stored is moved to the other storage.
     */
    fun saveContact(contact: Contact): ContactSaveResult
    fun deleteContact(contactId: String)
    fun deleteContacts(contactIds: List<String>)
    /** False when a private contact could not be moved: it is then still where it was. */
    fun moveContacts(contactIds: List<String>, accountName: String?, accountType: String?): Boolean
    fun getAvailableAccounts(): List<Account>

    /** The [getAvailableAccounts] a contact can be put in, which those of messaging apps are not. */
    fun getWritableAccounts(): List<Account>

    /**
     * The cloud account the system puts new contacts in when that is its default. Device storage
     * then takes no contact from any app. Null when device storage is open or the system cannot tell.
     */
    fun getCloudDefaultAccount(): Account?
    fun setCustomRingtone(contactId: String, ringtoneUri: String?)

    /** What becomes of a contact's calls: what was chosen here, or else what another app told Android. */
    fun getIncomingRule(contactId: String): IncomingRule
    fun setIncomingRule(contactId: String, rule: IncomingRule)

    /** The rule of the contact with this [number], a hidden one included. */
    fun getIncomingRuleOf(number: String): IncomingRule
    fun formatAllPhoneNumbers(onProgress: ((current: Int, total: Int) -> Unit)? = null)

    /** Hides or shows again the private contacts among [contactIds]; the others have no such state. */
    fun setContactsHidden(contactIds: List<String>, hidden: Boolean)
    fun makeContactPrivate(contactId: String)

    /** Puts a private contact back in its [getHomeAccount], or else where new contacts go. False when it could not be. */
    fun makeContactPublic(contactId: String): Boolean

    /** The account a private contact was in before, while it is still on the phone. */
    fun getHomeAccount(contactId: String): Account?
    fun exportPrivateContacts(uri: Uri)
    fun importPrivateContacts(uri: Uri)
}