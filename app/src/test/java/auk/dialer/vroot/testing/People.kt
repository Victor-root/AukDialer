package auk.dialer.vroot.testing

import android.content.ContentUris
import android.content.Intent
import android.provider.ContactsContract
import auk.dialer.vroot.R
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import org.koin.core.component.get

/** Puts [contact] among the phone's, and gives the id it got there. */
fun AppRule.save(contact: Contact): String = get<IContactsRepository>().run {
    saveContact(contact)
    getContacts().single { it.name == contact.name }.id
}

fun AppRule.save(name: String, vararg numbers: String): String = save(Contact(id = "", name = name, phoneNumbers = numbers.toList()))

/** The contact [id] as the phone holds it now. */
fun AppRule.contact(id: String): Contact? = get<IContactsRepository>().getContactById(id)

/** Opens the page of the contact [id], as from another app. */
fun ScreenRule.openContact(id: String) {
    open(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id.toLong())))
    waitUntil("the page of $id") { sees(R.string.action_edit) }
}
