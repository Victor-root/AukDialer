package auk.dialer.vroot.modal.repository

import auk.dialer.vroot.controller.journal.accountKind
import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.controller.journal.Journal
import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import auk.dialer.vroot.controller.util.EventDates
import auk.dialer.vroot.controller.util.VCardWriter
import auk.dialer.vroot.R
import auk.dialer.vroot.modal.data.AddressEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactEvent
import auk.dialer.vroot.modal.data.ContactSaveResult
import auk.dialer.vroot.modal.data.EmailEntry
import auk.dialer.vroot.modal.data.IncomingRule
import auk.dialer.vroot.modal.data.PhoneNumberEntry
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.modal.db.PrivateContactDao
import auk.dialer.vroot.modal.db.PrivateContactEntity
import auk.dialer.vroot.controller.util.deduplicateNumbers
import auk.dialer.vroot.controller.util.areNumbersEqual
import auk.dialer.vroot.controller.util.withoutSeparators
import auk.dialer.vroot.controller.util.CallBackgroundStore
import auk.dialer.vroot.controller.util.decodeSampledBitmap
import java.io.File
import java.util.UUID
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import org.xmlpull.v1.XmlPullParser

class ContactsRepository(
    private val context: Context,
    private val privateContactDao: PrivateContactDao
) : IContactsRepository {

    private val contentResolver: ContentResolver = context.contentResolver
    private val preferenceManager = auk.dialer.vroot.controller.util.PreferenceManager(context)
    private val unknownLabel: String get() = context.getString(R.string.label_unknown)

    private val phoneContactChanges = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        // Refused without access to the contacts, none of which is shown then.
        runCatching { contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer) }
            .noted { "contacts: following their changes" }
        awaitClose { contentResolver.unregisterContentObserver(observer) }
    }

    override val changes = merge(phoneContactChanges, privateContactDao.watchAll().drop(1).map { })

    private companion object {
        const val CONTACT_PHOTO_SIZE = 720
        const val MAX_BATCH_OPERATIONS = 400
        const val SAMSUNG_CONTACTS_PROVIDER = "com.samsung.android.providers.contacts"
        const val SAMSUNG_DEVICE_STORAGE = "vnd.sec.contact.phone"
        // Known to take contacts without saying so, as in Android's own contacts app.
        val EditableAccountTypes = setOf("com.google", "com.android.exchange", "com.google.android.gm.exchange")
    }

    /** The account under which some makers file the contacts kept on the phone itself, null elsewhere. */
    private val deviceStorage: Account? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val type = ContactsContract.RawContacts.getLocalAccountType(context)
            val name = ContactsContract.RawContacts.getLocalAccountName(context)
            if (type.isNullOrEmpty() || name.isNullOrEmpty()) null else Account(name, type)
        } else {
            // Android does not tell before its version 11: only Samsung is known to do so.
            context.packageManager.resolveContentProvider(ContactsContract.AUTHORITY, 0)
                ?.takeIf { it.packageName == SAMSUNG_CONTACTS_PROVIDER }
                ?.let { Account(SAMSUNG_DEVICE_STORAGE, SAMSUNG_DEVICE_STORAGE) }
        }
    }

    /** The account of a contact's entry, as (name, type): nulls when the phone itself keeps it. */
    private fun accountOf(name: String?, type: String?): Pair<String?, String?> =
        if (type == null || type == deviceStorage?.type) null to null else name to type

    /** Files an entry under another account, nulls for the phone itself: there Samsung wants its own account named. */
    private fun changeAccountOperation(rawContactId: String, name: String?, type: String?): ContentProviderOperation {
        val account = if (type == null) deviceStorage else null
        return ContentProviderOperation.newUpdate(ContactsContract.RawContacts.CONTENT_URI)
            .withSelection("${ContactsContract.RawContacts._ID}=?", arrayOf(rawContactId))
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, account?.type ?: type)
            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, account?.name ?: name)
            .build()
    }

    private fun formatName(rawName: String): String {
        return rawName
    }

    override fun getContacts(includePrivate: Boolean): List<Contact> {
        val contactsMap = LinkedHashMap<String, Contact>()
        
        if (includePrivate) {
            privateContactDao.getAll().forEach {
                val contact = it.toContact()
                contactsMap[contact.id] = contact
            }
        }

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.STARRED,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL
        )

        try {
            contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val photoIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
                val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val starredIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)
                val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                val labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)

                while (cursor.moveToNext()) {
                    val id = cursor.getString(idIdx) ?: continue
                    val number = cursor.getString(numberIdx) ?: continue
                    val phone = PhoneNumberEntry(number, cursor.getInt(typeIdx), cursor.getString(labelIdx))

                    val existingContact = contactsMap[id]
                    if (existingContact != null) {
                        if (existingContact.phoneNumbers.none { areNumbersEqual(it, number) }) {
                            contactsMap[id] = existingContact.copy(
                                phoneNumbers = existingContact.phoneNumbers + number,
                                phones = existingContact.phones + phone
                            )
                        }
                    } else {
                        contactsMap[id] = Contact(
                            id = id,
                            name = formatName(cursor.getString(nameIdx) ?: unknownLabel),
                            photoUri = cursor.getString(photoIdx),
                            isFavorite = cursor.getInt(starredIdx) == 1,
                            phoneNumbers = listOf(number),
                            phones = listOf(phone)
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
        }
        val list = contactsMap.values.toList()
        
        // Nicknames and companies, shown under the name, and the family names sorting by last name
        // files contacts under.
        val nicknameMap = mutableMapOf<String, String>()
        val companyMap = mutableMapOf<String, String>()
        val familyNameMap = mutableMapOf<String, String>()
        val nicknameType = ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE
        val organizationType = ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE
        val nameType = ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
        try {
            contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.CONTACT_ID, ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1, ContactsContract.Data.DATA3),
                "${ContactsContract.Data.MIMETYPE} IN (?, ?, ?)",
                arrayOf(nicknameType, organizationType, nameType),
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    when (cursor.getString(1)) {
                        nicknameType -> cursor.getString(2)?.let { nicknameMap[id] = it }
                        organizationType -> cursor.getString(2)?.takeIf { it.isNotBlank() }?.let { companyMap.putIfAbsent(id, it) }
                        nameType -> cursor.getString(3)?.takeIf { it.isNotBlank() }?.let { familyNameMap.putIfAbsent(id, it) }
                    }
                }
            }
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
        }

        val accounts = contactAccounts()
        val finalList = list.map { contact ->
            if (contact.isPrivate) return@map contact
            val account = accounts[contact.id]
            contact.copy(
                nickname = nicknameMap[contact.id] ?: contact.nickname,
                company = companyMap[contact.id] ?: contact.company,
                familyName = familyNameMap[contact.id],
                accountName = account?.first,
                accountType = account?.second
            )
        }

        return finalList.sortedBy { it.name.lowercase() }
    }

    private fun resolveLookupKey(lookupKey: String): String? {
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.Contacts.CONTENT_LOOKUP_URI,
                Uri.encode(lookupKey)
            )
            var resolved: String? = null
            contentResolver.query(
                uri,
                arrayOf(ContactsContract.Contacts._ID),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) resolved = cursor.getString(0)
            }
            resolved
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
            null
        }
    }

    private fun getCompanyForContactId(contactId: String): String? = try {
        contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Organization.COMPANY),
            "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
            arrayOf(contactId, ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE),
            null
        )?.use { cursor ->
            var company: String? = null
            while (company == null && cursor.moveToNext()) {
                company = cursor.getString(0)?.takeIf { it.isNotBlank() }
            }
            company
        }
    } catch (e: Exception) {
        Journal.failed(e) { "contacts" }
        null
    }

    private fun getNumbersForContactId(contactId: String): List<String> {
        val numbers = mutableListOf<String>()
        try {
            contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                arrayOf(contactId),
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.let { numbers.add(it) }
                }
            }
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
        }
        return numbers
    }

    override fun getDeviceContactsWithDetails(): List<Contact> {
        val ids = mutableListOf<String>()
        try {
            contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts._ID),
                null,
                null,
                "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext()) cursor.getString(0)?.let(ids::add)
            }
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
        }
        return ids.mapNotNull { getContactById(it) }
    }

    override fun getContactById(contactId: String): Contact? {
        if (contactId.startsWith("p")) {
            val id = contactId.substring(1).toLongOrNull() ?: return null
            return privateContactDao.getById(id)?.toContact()
        }
        val resolvedId = if (contactId.toLongOrNull() != null) {
            contactId
        } else {
            resolveLookupKey(contactId) ?: return null
        }
        val projection = arrayOf(
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.DISPLAY_NAME_PRIMARY,
            ContactsContract.Data.PHOTO_URI,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.DATA2,
            ContactsContract.Data.DATA3,
            ContactsContract.Data.STARRED,
            ContactsContract.Data.CUSTOM_RINGTONE,
            ContactsContract.Data.RAW_CONTACT_ID,
            ContactsContract.Contacts.NAME_RAW_CONTACT_ID
        )

        var contact: Contact? = null

        try {
            contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                "${ContactsContract.Data.CONTACT_ID} = ?",
                arrayOf(resolvedId),
                "${ContactsContract.Data._ID} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.Data.DISPLAY_NAME_PRIMARY)
                val photoIdx = cursor.getColumnIndex(ContactsContract.Data.PHOTO_URI)
                val mimeIdx = cursor.getColumnIndex(ContactsContract.Data.MIMETYPE)
                val data1Idx = cursor.getColumnIndex(ContactsContract.Data.DATA1)
                val data2Idx = cursor.getColumnIndex(ContactsContract.Data.DATA2)
                val data3Idx = cursor.getColumnIndex(ContactsContract.Data.DATA3)
                val starredIdx = cursor.getColumnIndex(ContactsContract.Data.STARRED)
                val ringtoneIdx = cursor.getColumnIndex(ContactsContract.Data.CUSTOM_RINGTONE)
                val rawContactIdx = cursor.getColumnIndex(ContactsContract.Data.RAW_CONTACT_ID)
                val nameRawContactIdx = cursor.getColumnIndex(ContactsContract.Contacts.NAME_RAW_CONTACT_ID)

                while (cursor.moveToNext()) {
                    val id = cursor.getString(idIdx) ?: continue
                    val mimeType = cursor.getString(mimeIdx)
                    val data1 = cursor.getString(data1Idx) ?: continue
                    val isStarred = cursor.getInt(starredIdx) == 1
                    val ringtone = cursor.getString(ringtoneIdx)

                    val currentContact = contact ?: run {
                        val (accName, accType) = getAccountInfo(resolvedId)
                        Contact(
                            id = id,
                            name = formatName(cursor.getString(nameIdx) ?: unknownLabel),
                            photoUri = cursor.getString(photoIdx),
                            isFavorite = isStarred,
                            customRingtone = ringtone,
                            accountName = accName,
                            accountType = accType
                        )
                    }

                    contact = when (mimeType) {
                        // The parts of the name shown, not those of another linked entry (WhatsApp's own).
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE -> {
                            val nameRawContactId = cursor.getString(nameRawContactIdx)
                            if (nameRawContactId == null || nameRawContactId == cursor.getString(rawContactIdx)) {
                                currentContact.copy(
                                    givenName = cursor.getString(data2Idx),
                                    familyName = cursor.getString(data3Idx)
                                )
                            } else {
                                currentContact
                            }
                        }
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                            val entry = PhoneNumberEntry(
                                number = data1,
                                type = cursor.getInt(data2Idx),
                                label = cursor.getString(data3Idx)
                            )
                            val alreadyPresent = currentContact.phones.any { areNumbersEqual(it.number, data1) }
                            currentContact.copy(
                                phoneNumbers = deduplicateNumbers(currentContact.phoneNumbers + data1),
                                phones = if (alreadyPresent) currentContact.phones else currentContact.phones + entry
                            )
                        }
                        ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> {
                            val entry = EmailEntry(
                                address = data1,
                                type = cursor.getInt(data2Idx),
                                label = cursor.getString(data3Idx)
                            )
                            val alreadyPresent = currentContact.emailEntries.any { it.address == data1 }
                            currentContact.copy(
                                emails = (currentContact.emails + data1).distinct(),
                                emailEntries = if (alreadyPresent) currentContact.emailEntries else currentContact.emailEntries + entry
                            )
                        }
                        ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> {
                            val entry = AddressEntry(
                                address = data1,
                                type = cursor.getInt(data2Idx),
                                label = cursor.getString(data3Idx)
                            )
                            val alreadyPresent = currentContact.addressEntries.any { it.address == data1 }
                            currentContact.copy(
                                addresses = (currentContact.addresses + data1).distinct(),
                                addressEntries = if (alreadyPresent) currentContact.addressEntries else currentContact.addressEntries + entry
                            )
                        }
                        ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE -> {
                            currentContact.copy(nickname = data1)
                        }
                        ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE -> {
                            if (currentContact.company.isNullOrBlank()) currentContact.copy(company = data1) else currentContact
                        }
                        ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE -> {
                            val type = cursor.getInt(data2Idx)
                            val label = cursor.getString(data3Idx)
                            val event = ContactEvent(type, label, data1)
                            currentContact.copy(events = (currentContact.events + event).distinct())
                        }
                        ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE -> {
                            currentContact.copy(notes = data1)
                        }
                        else -> currentContact
                    }
                }
            }
        } catch (e: SecurityException) {
            Journal.failed(e) { "contacts" }
        }
        return contact
    }

    override fun toggleFavorite(contactId: String, isFavorite: Boolean) {
        if (contactId.startsWith("p")) {
            val id = contactId.substring(1).toLongOrNull() ?: return
            privateContactDao.getById(id)?.let {
                privateContactDao.update(it.copy(isFavorite = isFavorite))
            }
            return
        }
        val contentValue = ContentValues().apply {
            put(ContactsContract.Contacts.STARRED, if (isFavorite) 1 else 0)
        }
        val updateUri = ContactsContract.Contacts.CONTENT_URI.buildUpon()
            .appendPath(contactId)
            .build()
        // The provider can refuse it (contact gone meanwhile, read-only account): the star stays as it was.
        try {
            contentResolver.update(updateUri, contentValue, null, null)
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
        }
    }

    private fun getPhotoBytes(uriString: String): ByteArray? {
        val bitmap = decodeSampledBitmap(contentResolver, Uri.parse(uriString), CONTACT_PHOTO_SIZE) ?: return null
        return try {
            java.io.ByteArrayOutputStream().use { output ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, output)
                output.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }

    /** The contact's entries, oldest first: the first is the one whose account [getAccountInfo] gives. */
    private fun getRawContactIds(contactId: String): List<String> {
        val ids = mutableListOf<String>()
        try {
            contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts._ID),
                "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                arrayOf(contactId),
                "${ContactsContract.RawContacts._ID} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.RawContacts._ID)
                while (cursor.moveToNext()) {
                    ids.add(cursor.getString(idIdx))
                }
            }
        } catch (e: SecurityException) {
            Journal.failed(e) { "contacts" }
        }
        return ids
    }

    private fun getRawContactId(contactId: String): String? {
        return getRawContactIds(contactId).firstOrNull()
    }

    /** The entry the contact's displayed name comes from, among those linked into it. */
    private fun getNameRawContactId(contactId: String): String? {
        return try {
            contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts.NAME_RAW_CONTACT_ID),
                "${ContactsContract.Contacts._ID} = ?",
                arrayOf(contactId),
                null
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        } catch (e: SecurityException) {
            Journal.failed(e) { "contacts" }
            null
        }
    }

    private fun deleteDataRowsOperation(rawContactIds: List<String>, mimeType: String): ContentProviderOperation {
        val placeholders = rawContactIds.joinToString(",") { "?" }
        return ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
            .withSelection(
                "${ContactsContract.Data.RAW_CONTACT_ID} IN ($placeholders) AND ${ContactsContract.Data.MIMETYPE}=?",
                (rawContactIds + mimeType).toTypedArray()
            )
            .build()
    }

    /** A phone number, e-mail or address as edited: phones, e-mails and addresses all keep it in DATA1 to DATA3. */
    private data class TypedValue(val value: String, val type: Int, val label: String?)

    private class DataRow(val id: String, val value: String, val type: Int, val label: String?)

    /**
     * Brings the contact's [mimeType] rows in line with [edited]. A row whose value is still there
     * stays, given the edited type and label, and keeps the rest (an address's street and city, say);
     * a row whose value is gone is deleted; a value no row holds is added to [newRowsRawContactId].
     */
    private fun syncDataRows(
        ops: MutableList<ContentProviderOperation>,
        rawContactIds: List<String>,
        newRowsRawContactId: String,
        mimeType: String,
        edited: List<TypedValue>,
        sameValue: (String, String) -> Boolean
    ) {
        val rows = mutableListOf<DataRow>()
        val placeholders = rawContactIds.joinToString(",") { "?" }
        try {
            contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data._ID, ContactsContract.Data.DATA1, ContactsContract.Data.DATA2, ContactsContract.Data.DATA3),
                "${ContactsContract.Data.RAW_CONTACT_ID} IN ($placeholders) AND ${ContactsContract.Data.MIMETYPE}=?",
                (rawContactIds + mimeType).toTypedArray(),
                "${ContactsContract.Data._ID} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val value = cursor.getString(1) ?: continue
                    rows.add(DataRow(cursor.getString(0), value, cursor.getInt(2), cursor.getString(3)))
                }
            }
        } catch (e: SecurityException) {
            Journal.failed(e) { "contacts" }
            return
        }

        val keptRowIds = mutableSetOf<String>()
        edited.forEach { entry ->
            val matching = rows.filter { sameValue(it.value, entry.value) }
            if (matching.isEmpty()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, newRowsRawContactId)
                        .withValue(ContactsContract.Data.MIMETYPE, mimeType)
                        .withValue(ContactsContract.Data.DATA1, entry.value)
                        .withValue(ContactsContract.Data.DATA2, entry.type)
                        .withValue(ContactsContract.Data.DATA3, entry.label)
                        .build()
                )
                return@forEach
            }
            keptRowIds += matching.map { it.id }
            // Retyped differently (a number's spacing): the row shown, the oldest, takes the new spelling.
            val respelled = matching.none { it.value == entry.value }
            matching.forEachIndexed { index, row ->
                val value = if (respelled && index == 0) entry.value else row.value
                if (value != row.value || row.type != entry.type || row.label != entry.label) {
                    ops.add(
                        ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                            .withSelection("${ContactsContract.Data._ID}=?", arrayOf(row.id))
                            .withValue(ContactsContract.Data.DATA1, value)
                            .withValue(ContactsContract.Data.DATA2, entry.type)
                            .withValue(ContactsContract.Data.DATA3, entry.label)
                            .build()
                    )
                }
            }
        }
        rows.filter { it.id !in keptRowIds }.forEach { row ->
            ops.add(
                ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                    .withSelection("${ContactsContract.Data._ID}=?", arrayOf(row.id))
                    .build()
            )
        }
    }

    /**
     * Writes the edited first and last names into [rawContactId]'s existing name row, so what the
     * form does not show (middle name, prefix, suffix, phonetic names) stays, and the provider
     * rebuilds the display name from all of them. Inserts the row where there is none yet.
     */
    /**
     * Sets the company on a contact being edited. An organization row also holds a job title or a
     * department another app may have filled in: the company is changed on it rather than the row
     * replaced, and a row is only added when there is none.
     */
    private fun companyOperation(rawContactIds: List<String>, primaryRawContactId: String, company: String?): ContentProviderOperation {
        val organization = ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE
        val hasRow = contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data._ID),
            "${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.Data.RAW_CONTACT_ID} IN (${rawContactIds.joinToString(",") { "?" }})",
            arrayOf(organization) + rawContactIds,
            null
        )?.use { it.count > 0 } ?: false
        return if (hasRow) {
            ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                .withSelection(
                    "${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.Data.RAW_CONTACT_ID} IN (${rawContactIds.joinToString(",") { "?" }})",
                    arrayOf(organization) + rawContactIds
                )
                .withValue(ContactsContract.CommonDataKinds.Organization.COMPANY, company)
                .build()
        } else {
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, primaryRawContactId)
                .withValue(ContactsContract.Data.MIMETYPE, organization)
                .withValue(ContactsContract.CommonDataKinds.Organization.COMPANY, company)
                .withValue(ContactsContract.CommonDataKinds.Organization.TYPE, ContactsContract.CommonDataKinds.Organization.TYPE_WORK)
                .build()
        }
    }

    private fun structuredNameOperation(rawContactId: String, contact: Contact): ContentProviderOperation {
        val name = ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
        val selection = "${ContactsContract.Data.RAW_CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?"
        val selectionArgs = arrayOf(rawContactId, name)
        val hasNameRow = try {
            contentResolver.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data._ID), selection, selectionArgs, null)
                ?.use { it.moveToFirst() } == true
        } catch (e: SecurityException) {
            Journal.failed(e) { "contacts" }
            false
        }
        val hasParts = contact.givenName != null || contact.familyName != null
        return if (hasNameRow) {
            ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                .withSelection(selection, selectionArgs)
                .apply {
                    if (hasParts) {
                        withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, contact.givenName)
                        withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, contact.familyName)
                    } else {
                        withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, contact.name)
                    }
                }
                .build()
        } else {
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                .withValue(ContactsContract.Data.MIMETYPE, name)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, contact.name)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, contact.givenName)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, contact.familyName)
                .build()
        }
    }

    /**
     * Each contact's account, as (name, type), for the whole address book in one query: the one of
     * its first entry, as [getAccountInfo] reads it. Device storage has no account and maps to nulls.
     */
    private fun contactAccounts(): Map<String, Pair<String?, String?>> {
        val accounts = mutableMapOf<String, Pair<String?, String?>>()
        try {
            contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.RawContacts.CONTACT_ID,
                    ContactsContract.RawContacts.ACCOUNT_NAME,
                    ContactsContract.RawContacts.ACCOUNT_TYPE
                ),
                "${ContactsContract.RawContacts.DELETED} = 0",
                null,
                "${ContactsContract.RawContacts._ID} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val contactId = cursor.getString(0) ?: continue
                    accounts.getOrPut(contactId) { accountOf(cursor.getString(1), cursor.getString(2)) }
                }
            }
        } catch (e: SecurityException) {
            Journal.failed(e) { "contacts" }
        }
        return accounts
    }

    private fun getAccountInfo(contactId: String): Pair<String?, String?> {
        try {
            contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts.ACCOUNT_NAME, ContactsContract.RawContacts.ACCOUNT_TYPE),
                "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                arrayOf(contactId),
                "${ContactsContract.RawContacts._ID} ASC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
                    val typeIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
                    val name = if (nameIdx != -1) cursor.getString(nameIdx) else null
                    val type = if (typeIdx != -1) cursor.getString(typeIdx) else null
                    return accountOf(name, type)
                }
            }
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
        }
        return Pair(null, null)
    }

    override fun saveContact(contact: Contact): ContactSaveResult {
        val isExisting = contact.id.isNotEmpty() && contact.id != "0"
        val storedPrivately = contact.id.startsWith("p")
        return if (isExisting && storedPrivately != contact.isPrivate) moveContact(contact) else writeContact(contact)
    }

    /**
     * Saves [contact], edits included, into the storage it now asks for, then removes the copy
     * left in the other one. Only once the new copy is seen there: until then the old one is the only one.
     */
    private fun moveContact(contact: Contact): ContactSaveResult {
        val oldId = contact.id
        val newId: String
        if (contact.isPrivate) {
            val home = writableAccountOf(oldId)
            val localId = privateContactDao.insert(
                PrivateContactEntity.fromContact(contact.copy(id = "0", photoUri = keepPrivatePhoto(contact.photoUri)))
                    .copy(homeAccountName = home?.name, homeAccountType = home?.type)
            )
            if (localId <= 0) {
                Journal.note { "contacts: not moved, the private copy was not stored" }
                return ContactSaveResult.FAILED
            }
            newId = "p$localId"
        } else {
            var created: Uri? = null
            val result = writeContact(contact.copy(id = "")) { created = it }
            if (result != ContactSaveResult.SAVED) return result
            val createdId = created?.let(::contactIdOfRawContact)
            if (createdId == null) {
                Journal.note { "contacts: not moved, the new copy is not in the address book" }
                return ContactSaveResult.FAILED
            }
            newId = createdId
        }
        val rule = getIncomingRule(oldId)
        deleteContactInternal(oldId, false)
        CallBackgroundStore.carryBlocking(context, oldId, newId, contact.phoneNumbers)
        preferenceManager.getContactSim(oldId)?.let {
            preferenceManager.setContactSim(newId, it)
            preferenceManager.setContactSim(oldId, null)
        }
        if (rule != IncomingRule.Ring) {
            preferenceManager.setIncomingRule(newId, rule)
            preferenceManager.setIncomingRule(oldId, null)
        }
        return ContactSaveResult.SAVED
    }

    /** The contact the entry at [rawContactUri] belongs to, or null when that entry is not there. */
    private fun contactIdOfRawContact(rawContactUri: Uri): String? = try {
        contentResolver.query(
            rawContactUri,
            arrayOf(ContactsContract.RawContacts.CONTACT_ID),
            "${ContactsContract.RawContacts.DELETED} = 0",
            null,
            null
        )?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: SecurityException) {
        Journal.failed(e) { "contacts" }
        null
    }

    /** The first account holding [contactId] that a contact can be written back into. */
    private fun writableAccountOf(contactId: String): Account? {
        val writable = getWritableAccounts()
        return try {
            contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts.ACCOUNT_NAME, ContactsContract.RawContacts.ACCOUNT_TYPE),
                "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                arrayOf(contactId),
                "${ContactsContract.RawContacts._ID} ASC"
            )?.use { cursor ->
                generateSequence { if (cursor.moveToNext()) cursor.getString(0) to cursor.getString(1) else null }
                    .firstNotNullOfOrNull { (name, type) -> writable.find { it.name == name && it.type == type } }
            }
        } catch (e: SecurityException) {
            Journal.failed(e) { "contacts" }
            null
        }
    }

    /** [onCreated] gets the entry made for a new contact out of the private ones. */
    private fun writeContact(contact: Contact, onCreated: (Uri) -> Unit = {}): ContactSaveResult {
        if (contact.isPrivate) {
            val entity = PrivateContactEntity.fromContact(contact.copy(photoUri = keepPrivatePhoto(contact.photoUri)))
            if (entity.localId == 0L) {
                privateContactDao.insert(entity)
            } else {
                val previous = privateContactDao.getById(entity.localId)
                // What the edit screen knows nothing of stays as it was.
                privateContactDao.update(
                    entity.copy(
                        isHidden = previous?.isHidden ?: false,
                        homeAccountName = previous?.homeAccountName,
                        homeAccountType = previous?.homeAccountType
                    )
                )
                if (previous?.photoUri != entity.photoUri) deletePrivatePhoto(previous?.photoUri)
            }
            return ContactSaveResult.SAVED
        }
        val ops = ArrayList<ContentProviderOperation>()
        val photoBytes = contact.photoUri?.let { getPhotoBytes(it) }

        val effectivePhones = if (contact.phones.isNotEmpty()) {
            contact.phones
        } else {
            contact.phoneNumbers.map { PhoneNumberEntry(it) }
        }
        val effectiveEmails = if (contact.emailEntries.isNotEmpty()) {
            contact.emailEntries
        } else {
            contact.emails.map { EmailEntry(it) }
        }
        val effectiveAddresses = contact.addressEntries.ifEmpty {
            contact.addresses.map { AddressEntry(it) }
        }

        val isNew = contact.id.isEmpty() || contact.id == "0"
        if (isNew) {
            val rawContactIndex = ops.size
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, contact.accountType)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, contact.accountName)
                    .withValue(ContactsContract.RawContacts.STARRED, if (contact.isFavorite) 1 else 0)
                    .withValue(ContactsContract.RawContacts.CUSTOM_RINGTONE, contact.customRingtone)
                    .build()
            )

            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactIndex)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                    )
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, contact.name)
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, contact.givenName)
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, contact.familyName)
                    .build()
            )

            if (photoBytes != null) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactIndex)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Photo.PHOTO, photoBytes)
                        .build()
                )
            }

            if (contact.nickname != null) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactIndex)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Nickname.NAME, contact.nickname)
                        .withValue(ContactsContract.CommonDataKinds.Nickname.TYPE, ContactsContract.CommonDataKinds.Nickname.TYPE_DEFAULT)
                        .build()
                )
            }

            if (contact.company != null) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactIndex)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Organization.COMPANY, contact.company)
                        .withValue(ContactsContract.CommonDataKinds.Organization.TYPE, ContactsContract.CommonDataKinds.Organization.TYPE_WORK)
                        .build()
                )
            }

            if (contact.notes != null) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactIndex)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Note.NOTE, contact.notes)
                        .build()
                )
            }

            effectivePhones.forEach { entry ->
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactIndex)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, entry.number)
                        .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, entry.type)
                        .withValue(ContactsContract.CommonDataKinds.Phone.LABEL, entry.label)
                        .build()
                )
            }

            effectiveEmails.forEach { entry ->
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactIndex)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, entry.address)
                        .withValue(ContactsContract.CommonDataKinds.Email.TYPE, entry.type)
                        .withValue(ContactsContract.CommonDataKinds.Email.LABEL, entry.label)
                        .build()
                )
            }

            effectiveAddresses.forEach { entry ->
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactIndex)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS, entry.address)
                        .withValue(ContactsContract.CommonDataKinds.StructuredPostal.TYPE, entry.type)
                        .withValue(ContactsContract.CommonDataKinds.StructuredPostal.LABEL, entry.label)
                        .build()
                )
            }

            contact.events.forEach { event ->
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactIndex)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Event.START_DATE, event.date)
                        .withValue(ContactsContract.CommonDataKinds.Event.TYPE, event.type)
                        .withValue(ContactsContract.CommonDataKinds.Event.LABEL, event.label)
                        .build()
                )
            }
        } else {
            val rawContactIds = getRawContactIds(contact.id)
            val current = getContactById(contact.id)
            if (rawContactIds.isEmpty() || current == null) {
                Journal.note { "contacts: not written, ${if (current == null) "the contact is gone" else "it has no entry in the address book"}" }
                return ContactSaveResult.FAILED
            }
            // A linked contact gathers several entries (another account, WhatsApp): each keeps its own
            // data, changed only where the user changed it. What is new goes to the first entry, the
            // one whose account the contact shows, and so does a change of account.
            val primaryRawContactId = rawContactIds.first()
            val nameRawContactId = getNameRawContactId(contact.id)?.takeIf { it in rawContactIds } ?: primaryRawContactId

            if (getAccountInfo(contact.id) != (contact.accountName to contact.accountType)) {
                ops.add(changeAccountOperation(primaryRawContactId, contact.accountName, contact.accountType))
            }

            ops.add(structuredNameOperation(nameRawContactId, contact))

            if (contact.photoUri != current.photoUri) {
                val photo = ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE
                if (contact.photoUri == null) {
                    ops.add(deleteDataRowsOperation(rawContactIds, photo))
                } else if (photoBytes != null) {
                    ops.add(deleteDataRowsOperation(listOf(primaryRawContactId), photo))
                    // Super primary, so the contact shows it rather than a linked entry's own photo.
                    ops.add(
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValue(ContactsContract.Data.RAW_CONTACT_ID, primaryRawContactId)
                            .withValue(ContactsContract.Data.MIMETYPE, photo)
                            .withValue(ContactsContract.CommonDataKinds.Photo.PHOTO, photoBytes)
                            .withValue(ContactsContract.Data.IS_PRIMARY, 1)
                            .withValue(ContactsContract.Data.IS_SUPER_PRIMARY, 1)
                            .build()
                    )
                }
            }

            if (contact.nickname != current.nickname) {
                val nickname = ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE
                ops.add(deleteDataRowsOperation(rawContactIds, nickname))
                if (contact.nickname != null) {
                    ops.add(
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValue(ContactsContract.Data.RAW_CONTACT_ID, primaryRawContactId)
                            .withValue(ContactsContract.Data.MIMETYPE, nickname)
                            .withValue(ContactsContract.CommonDataKinds.Nickname.NAME, contact.nickname)
                            .withValue(ContactsContract.CommonDataKinds.Nickname.TYPE, ContactsContract.CommonDataKinds.Nickname.TYPE_DEFAULT)
                            .build()
                    )
                }
            }

            if (contact.company != current.company) {
                ops.add(companyOperation(rawContactIds, primaryRawContactId, contact.company))
            }

            if (contact.notes != current.notes) {
                val note = ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE
                ops.add(deleteDataRowsOperation(rawContactIds, note))
                if (contact.notes != null) {
                    ops.add(
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValue(ContactsContract.Data.RAW_CONTACT_ID, primaryRawContactId)
                            .withValue(ContactsContract.Data.MIMETYPE, note)
                            .withValue(ContactsContract.CommonDataKinds.Note.NOTE, contact.notes)
                            .build()
                    )
                }
            }

            syncDataRows(
                ops, rawContactIds, primaryRawContactId,
                ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                effectivePhones.map { TypedValue(it.number, it.type, it.label) },
                ::areNumbersEqual
            )
            syncDataRows(
                ops, rawContactIds, primaryRawContactId,
                ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
                effectiveEmails.map { TypedValue(it.address, it.type, it.label) }
            ) { a, b -> a == b }
            syncDataRows(
                ops, rawContactIds, primaryRawContactId,
                ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE,
                effectiveAddresses.map { TypedValue(it.address, it.type, it.label) }
            ) { a, b -> a == b }
            // Dates keep the form their app wrote them in unless changed: a day is the same whether
            // stored "03/12/1990" or "1990-03-12".
            syncDataRows(
                ops, rawContactIds, primaryRawContactId,
                ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
                contact.events.map { TypedValue(it.date, it.type, it.label) },
                EventDates::sameDay
            )
        }

        return try {
            val results = contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            Journal.note { "contacts: ${if (isNew) "a new one" else "one"} written ${accountKind(contact.accountType)}, ${ops.size} operations" }
            if (isNew) results.firstOrNull()?.uri?.let(onCreated)
            ContactSaveResult.SAVED
        } catch (e: Exception) {
            Journal.failed(e) { "contacts: writing ${if (isNew) "a new one" else "one"} ${accountKind(contact.accountType)}" }
            // Where the default account for new contacts is a cloud one, the provider rejects
            // a new contact in device storage (no account) with this exception.
            val deviceStorageRefused = e is IllegalArgumentException && isNew &&
                contact.accountType == null && contact.accountName == null
            if (deviceStorageRefused) ContactSaveResult.DEVICE_STORAGE_REFUSED else ContactSaveResult.FAILED
        }
    }

    private fun clearCallBackground(contactId: String) {
        val numbers: List<String> = try {
            getContactById(contactId)?.phoneNumbers ?: emptyList()
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
            emptyList()
        }
        CallBackgroundStore.clearBlocking(context, contactId, numbers)
    }

    private fun deleteContactInternal(contactId: String, clearBackground: Boolean) {
        if (clearBackground) clearCallBackground(contactId)
        if (contactId.startsWith("p")) {
            val id = contactId.substring(1).toLongOrNull() ?: return
            deletePrivateContact(id)
            return
        }
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, contactId)
        contentResolver.delete(uri, null, null)
    }

    private fun deletePrivateContact(localId: Long) {
        val photoUri = privateContactDao.getById(localId)?.photoUri
        privateContactDao.deleteById(localId)
        deletePrivatePhoto(photoUri)
    }

    private val privatePhotosDir: File get() = File(context.filesDir, "private_photos")

    /**
     * A private contact's photo as a copy in the app's own storage: the system contact photo is
     * deleted along with the public contact, and access to a picked gallery image does not last.
     */
    private fun keepPrivatePhoto(photoUri: String?): String? {
        if (photoUri == null || isPrivatePhoto(photoUri)) return photoUri
        val bytes = getPhotoBytes(photoUri) ?: return photoUri
        return try {
            val file = File(privatePhotosDir.apply { mkdirs() }, "${UUID.randomUUID()}.jpg")
            file.writeBytes(bytes)
            Uri.fromFile(file).toString()
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
            photoUri
        }
    }

    private fun isPrivatePhoto(photoUri: String): Boolean {
        val uri = Uri.parse(photoUri)
        return uri.scheme == "file" && uri.path?.let { File(it).parentFile } == privatePhotosDir
    }

    private fun deletePrivatePhoto(photoUri: String?) {
        if (photoUri == null || !isPrivatePhoto(photoUri)) return
        Uri.parse(photoUri).path?.let { File(it).delete() }
    }

    override fun deleteContact(contactId: String) {
        deleteContactInternal(contactId, true)
    }

    override fun deleteContacts(contactIds: List<String>) {
        val ops = ArrayList<ContentProviderOperation>()
        contactIds.forEach { id ->
            clearCallBackground(id)
            if (id.startsWith("p")) {
                val lid = id.substring(1).toLongOrNull()
                if (lid != null) deletePrivateContact(lid)
                return@forEach
            }
            val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id)
            ops.add(ContentProviderOperation.newDelete(uri).build())
        }
        applyInBatches(ops)
    }

    override fun moveContacts(contactIds: List<String>, accountName: String?, accountType: String?): Boolean {
        val ops = ArrayList<ContentProviderOperation>()
        var allMoved = true
        contactIds.forEach { id ->
            // A private contact has no system entry to re-file: it is copied into the account instead.
            if (id.startsWith("p")) {
                val contact = getContactById(id) ?: return@forEach
                val result = moveContact(contact.copy(isPrivate = false, accountName = accountName, accountType = accountType))
                if (result != ContactSaveResult.SAVED) allMoved = false
                return@forEach
            }
            val rawContactId = getRawContactId(id)
            if (rawContactId != null) {
                ops.add(changeAccountOperation(rawContactId, accountName, accountType))
            } else {
                Journal.note { "contacts: one not moved, it has no entry in the address book" }
            }
        }
        applyInBatches(ops)
        return allMoved
    }

    /** Sends [ops] in chunks: the provider refuses a single batch beyond about 500 operations. */
    private fun applyInBatches(ops: List<ContentProviderOperation>) {
        ops.chunked(MAX_BATCH_OPERATIONS).forEach { chunk ->
            try {
                contentResolver.applyBatch(ContactsContract.AUTHORITY, ArrayList(chunk))
            } catch (e: Exception) {
                Journal.failed(e) { "contacts" }
            }
        }
    }

    override fun getCloudDefaultAccount(): Account? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return null
        return try {
            val default = ContactsContract.RawContacts.DefaultAccount.getDefaultAccountForNewContacts(contentResolver)
            val cloud = ContactsContract.RawContacts.DefaultAccount.DefaultAccountAndState.DEFAULT_ACCOUNT_STATE_CLOUD
            if (default.state == cloud) default.account else null
        } catch (e: SecurityException) {
            Journal.failed(e) { "contacts" }
            null
        }
    }

    override fun getAvailableAccounts(): List<Account> {
        return try {
            val allAccounts = AccountManager.get(context).accounts.filter { it.type != deviceStorage?.type }
            val syncAdapters = ContentResolver.getSyncAdapterTypes()
            val contactAccountTypes = syncAdapters
                .filter { it.authority == ContactsContract.AUTHORITY }
                .map { it.accountType }
                .toSet()

            val existingAccountKeys = mutableSetOf<String>()
            try {
                contentResolver.query(
                    ContactsContract.RawContacts.CONTENT_URI,
                    arrayOf(ContactsContract.RawContacts.ACCOUNT_NAME, ContactsContract.RawContacts.ACCOUNT_TYPE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val nameCol = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
                    val typeCol = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
                    while (cursor.moveToNext()) {
                        val name = if (nameCol != -1) cursor.getString(nameCol) else null
                        val type = if (typeCol != -1) cursor.getString(typeCol) else null
                        if (!name.isNullOrBlank() && !type.isNullOrBlank()) {
                            existingAccountKeys.add("$name|$type")
                        }
                    }
                }
            } catch (e: Exception) {
                Journal.failed(e) { "contacts" }
            }

            val filtered = allAccounts.filter { account ->
                val isSyncable = runCatching { ContentResolver.getIsSyncable(account, ContactsContract.AUTHORITY) > 0 }.noted { "contacts" }.getOrDefault(false)
                val matchesType = account.type in contactAccountTypes
                val hasRawContacts = existingAccountKeys.contains("${account.name}|${account.type}")
                (matchesType && isSyncable) || hasRawContacts
            }

            if (filtered.isNotEmpty()) filtered else allAccounts
        } catch (e: SecurityException) {
            Journal.failed(e) { "contacts" }
            emptyList()
        }
    }

    override fun getWritableAccounts(): List<Account> {
        val owners = AccountManager.get(context).authenticatorTypes.associate { it.type to it.packageName }
        return getAvailableAccounts().filter { account ->
            account.type in EditableAccountTypes || owners[account.type]?.let(::takesContacts) ?: true
        }
    }

    /**
     * Whether contacts can be created in the accounts of [packageName], told as Android's own contacts
     * app does: by the edit schema their sync adapter declares. A messaging app's has none: it keeps
     * there only the contacts it finds itself, and removes the others. A phone maker's needs none.
     */
    private fun takesContacts(packageName: String): Boolean {
        val packages = context.packageManager
        if (packages.checkSignatures(packageName, "android") == PackageManager.SIGNATURE_MATCH) return true
        val adapters = Intent("android.content.SyncAdapter").setPackage(packageName)
        return packages.queryIntentServices(adapters, PackageManager.GET_META_DATA).any { adapter ->
            adapter.serviceInfo.loadXmlMetaData(packages, "android.provider.CONTACTS_STRUCTURE")?.use { xml ->
                generateSequence { xml.next().takeIf { it != XmlPullParser.END_DOCUMENT } }
                    .any { it == XmlPullParser.START_TAG && xml.name == "EditSchema" }
            } ?: false
        }
    }

    override fun getContactByNumber(number: String): Contact? {
        if (auk.dialer.vroot.controller.util.isVoicemailNumber(context, number)) {
            return Contact(
                id = "voicemail",
                name = context.getString(R.string.settings_voicemail_title),
                photoUri = "voicemail://icon",
                phoneNumbers = listOf(number)
            )
        }

        getPrivateContactByNumber(number)?.let { contact ->
            // A hidden contact's number is shown as an unknown one, even if the address book
            // also has it.
            if (contact.isHidden) Journal.note { "contacts: a hidden one is taken for an unknown number" }
            return contact.takeUnless { it.isHidden }
        }

        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        val projection = arrayOf(
            ContactsContract.PhoneLookup.CONTACT_ID,
            ContactsContract.PhoneLookup.DISPLAY_NAME,
            ContactsContract.PhoneLookup.PHOTO_URI,
            ContactsContract.PhoneLookup.STARRED,
            ContactsContract.PhoneLookup.CUSTOM_RINGTONE
        )

        try {
            contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.CONTACT_ID)
                    val nameIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                    val photoIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.PHOTO_URI)
                    val starredIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.STARRED)
                    val ringtoneIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.CUSTOM_RINGTONE)

                    val id = if (idIdx != -1) cursor.getString(idIdx).orEmpty() else ""
                    val name = if (nameIdx != -1) cursor.getString(nameIdx) else unknownLabel
                    val photoUri = if (photoIdx != -1) cursor.getString(photoIdx) else null
                    val starred = if (starredIdx != -1) cursor.getInt(starredIdx) == 1 else false
                    val ringtone = if (ringtoneIdx != -1) cursor.getString(ringtoneIdx) else null

                    val numbers = if (id.isNotBlank()) {
                        deduplicateNumbers(listOf(number) + getNumbersForContactId(id))
                    } else {
                        listOf(number)
                    }

                    return Contact(
                        id = id,
                        name = formatName(name ?: unknownLabel),
                        company = if (id.isNotBlank()) getCompanyForContactId(id) else null,
                        photoUri = photoUri,
                        isFavorite = starred,
                        phoneNumbers = numbers,
                        customRingtone = ringtone
                    )
                }
            }
        } catch (e: SecurityException) {
            Journal.failed(e) { "contacts" }
        }
        return null
    }

    private fun getPrivateContactByNumber(number: String): Contact? =
        privateContactDao.getAll().asSequence().map { it.toContact() }.firstOrNull { contact -> contact.phoneNumbers.any { areNumbersEqual(it, number) } }

    override fun isHiddenContact(number: String): Boolean = getPrivateContactByNumber(number)?.isHidden == true

    override fun setCustomRingtone(contactId: String, ringtoneUri: String?) {
        if (contactId.startsWith("p")) {
            val id = contactId.substring(1).toLongOrNull() ?: return
            privateContactDao.getById(id)?.let {
                privateContactDao.update(it.copy(customRingtone = ringtoneUri))
            }
            return
        }
        val contentValue = ContentValues().apply {
            put(ContactsContract.Contacts.CUSTOM_RINGTONE, ringtoneUri)
        }
        val updateUri = ContactsContract.Contacts.CONTENT_URI.buildUpon()
            .appendPath(contactId)
            .build()
        contentResolver.update(updateUri, contentValue, null, null)
    }

    override fun getIncomingRule(contactId: String): IncomingRule =
        preferenceManager.getIncomingRule(contactId)
            ?: if (sendsToVoicemail(contactId)) IncomingRule.Voicemail else IncomingRule.Ring

    override fun setIncomingRule(contactId: String, rule: IncomingRule) {
        // The app turns these calls away itself, private contacts' included. Left to Android, a call
        // goes down as a blocked one.
        if (sendsToVoicemail(contactId)) {
            val values = ContentValues().apply { put(ContactsContract.Contacts.SEND_TO_VOICEMAIL, 0) }
            contentResolver.update(Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, contactId), values, null, null)
        }
        preferenceManager.setIncomingRule(contactId, rule.takeIf { it != IncomingRule.Ring })
    }

    /** Whether another app has had Android send this contact's calls to voicemail. */
    private fun sendsToVoicemail(contactId: String): Boolean {
        if (contactId.toLongOrNull() == null) return false
        return try {
            contentResolver.query(
                Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, contactId),
                arrayOf(ContactsContract.Contacts.SEND_TO_VOICEMAIL), null, null, null
            )?.use { it.moveToFirst() && it.getInt(0) == 1 } == true
        } catch (e: SecurityException) {
            Journal.failed(e) { "contacts" }
            false
        }
    }

    override fun getIncomingRuleOf(number: String): IncomingRule {
        if (number.isEmpty() || !preferenceManager.hasIncomingRules()) return IncomingRule.Ring
        val contactId = getPrivateContactByNumber(number)?.id ?: getContactByNumber(number)?.id ?: return IncomingRule.Ring
        return preferenceManager.getIncomingRule(contactId) ?: IncomingRule.Ring
    }

    override fun formatAllPhoneNumbers(onProgress: ((current: Int, total: Int) -> Unit)?) {
        val allContacts = getContacts(true)
        val ops = ArrayList<ContentProviderOperation>()
        val total = allContacts.size

        allContacts.forEachIndexed { index, contact ->
            onProgress?.invoke(index + 1, total)
            val updatedNumbers = contact.phoneNumbers.map(::withoutSeparators)
            if (updatedNumbers != contact.phoneNumbers) {
                if (contact.isPrivate) {
                    val id = contact.id.substring(1).toLongOrNull()
                    if (id != null) {
                        privateContactDao.getById(id)?.let {
                            val phones = it.toContact().phones.map { entry -> entry.copy(number = withoutSeparators(entry.number)) }
                            privateContactDao.update(it.withPhones(phones))
                        }
                    }
                } else {
                    // Every linked entry of the contact: the number may live in any of them.
                    val rawIds = getRawContactIds(contact.id)
                    contact.phoneNumbers.forEachIndexed { i, oldNum ->
                        val newNum = updatedNumbers[i]
                        if (newNum != oldNum) {
                            rawIds.forEach { rawId ->
                                ops.add(ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                                    .withSelection(
                                        "${ContactsContract.Data.RAW_CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=? AND ${ContactsContract.CommonDataKinds.Phone.NUMBER}=?",
                                        arrayOf(rawId, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE, oldNum)
                                    )
                                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, newNum)
                                    .build())
                            }
                        }
                    }
                }
            }
        }

        applyInBatches(ops)
    }

    override fun setContactsHidden(contactIds: List<String>, hidden: Boolean) {
        val ids = contactIds.mapNotNull { id -> id.takeIf { it.startsWith("p") }?.substring(1)?.toLongOrNull() }
        if (ids.isNotEmpty()) privateContactDao.setHidden(ids, hidden)
    }

    override fun makeContactPrivate(contactId: String) {
        val contact = getContactById(contactId) ?: return
        if (!contact.isPrivate) {
            val result = moveContact(contact.copy(isPrivate = true))
            Journal.note { "contacts: made private, $result" }
        }
    }

    override fun makeContactPublic(contactId: String): Boolean {
        if (!contactId.startsWith("p")) return true
        val account = getHomeAccount(contactId) ?: getCloudDefaultAccount()
        return moveContacts(listOf(contactId), account?.name, account?.type)
    }

    override fun getHomeAccount(contactId: String): Account? {
        if (!contactId.startsWith("p")) return null
        val entity = contactId.substring(1).toLongOrNull()?.let(privateContactDao::getById) ?: return null
        return getWritableAccounts().find { it.name == entity.homeAccountName && it.type == entity.homeAccountType }
    }

    override fun exportPrivateContacts(uri: Uri) {
        val privateContacts = privateContactDao.getAll().map { it.toContact() }
        val vcfContent = VCardWriter.cards(privateContacts)
        try {
            context.contentResolver.openOutputStream(uri, "wt")?.use {
                it.write(vcfContent.toByteArray())
            }
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
        }
    }

    override fun importPrivateContacts(uri: Uri) {
        try {
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return
            val entries = auk.dialer.vroot.controller.util.VCardReader.parse(content)
            Journal.note { "contacts: ${entries.size} found in the file" }
            val existing = privateContactDao.getAll().map { it.toContact() }
            entries.filterNot { it.isAmong(existing) }.forEach { saveContact(it.toContact(isPrivate = true)) }
        } catch (e: Exception) {
            Journal.failed(e) { "contacts" }
        }
    }
}