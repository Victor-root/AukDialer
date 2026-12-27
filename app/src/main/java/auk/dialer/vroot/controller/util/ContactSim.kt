package auk.dialer.vroot.controller.util

import android.telecom.PhoneAccountHandle
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import org.koin.core.context.GlobalContext

/**
 * The one of [accounts] always used to call the contact with this [number], as set on the contact's
 * page. The contact is looked up by the number when the caller does not know it. Null when none is
 * set, or when that SIM is no longer in the phone.
 */
fun contactSim(prefs: PreferenceManager, accounts: List<PhoneAccountHandle>, number: String, contactId: String?): PhoneAccountHandle? {
    if (accounts.size < 2 || !prefs.hasContactSims()) return null
    val id = contactId ?: GlobalContext.get().get<IContactsRepository>().getContactByNumber(number)?.id ?: return null
    val set = prefs.getContactSim(id) ?: return null
    return accounts.find { it.id == set }
        .also { Journal.note { "placing a call: the SIM set for this contact${if (it == null) " is not in the phone" else ""}" } }
}
