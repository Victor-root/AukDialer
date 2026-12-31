package auk.dialer.vroot.controller

import auk.dialer.vroot.controller.journal.accountKind
import auk.dialer.vroot.controller.journal.Journal
import java.util.concurrent.ConcurrentHashMap
import android.accounts.Account
import android.content.ContentResolver
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import auk.dialer.vroot.controller.util.ContactStorage
import auk.dialer.vroot.controller.util.NewestReading
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.SearchableContact
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactSaveResult
import auk.dialer.vroot.modal.data.IncomingRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import auk.dialer.vroot.controller.util.indexLetter
import auk.dialer.vroot.modal.data.sortingLastName
import auk.dialer.vroot.controller.util.nameCollator
import auk.dialer.vroot.controller.util.PerfLog

class ContactsViewModel(
    private val contactsRepo: IContactsRepository,
    private val preferenceManager: PreferenceManager,
    private val contentResolver: ContentResolver
) : ViewModel() {

    // Contacts added or edited elsewhere (another app, account sync) show up without a manual
    // refresh, and so does an account added to the phone, whose sync brings them. A sync writes
    // in bursts, taken here as one change.
    private val contactsObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            Journal.note { "contacts: the phone says they changed" }
            observerJob?.cancel()
            observerJob = viewModelScope.launch {
                delay(CHANGE_DEBOUNCE_MS)
                fetchContacts()
                fetchAccounts()
            }
        }
    }
    private var observerJob: Job? = null

    /** Every contact but the hidden ones, which only the private contacts page shows. */
    private val _allContacts = MutableStateFlow<List<Contact>>(emptyList())
    val allContacts: StateFlow<List<Contact>> = _allContacts.asStateFlow()

    private val _privateContacts = MutableStateFlow<List<Contact>>(emptyList())
    /** The private contacts, hidden ones included. */
    val privateContacts: StateFlow<List<Contact>> = _privateContacts.asStateFlow()

    // Each contact as last loaded in full or saved, so its page opens on its details at once
    // instead of waiting for the contacts database.
    private val fullContacts = ConcurrentHashMap<String, Contact>()

    /** What is known of [contactId] without a query: its full details if loaded before, else its list entry. */
    fun cachedContact(contactId: String): Contact? =
        fullContacts[contactId] ?: _allContacts.value.find { it.id == contactId }
            ?: _privateContacts.value.find { it.id == contactId }

    /** [contactId] in full as last loaded or saved, without a query, if it was. */
    fun cachedFullContact(contactId: String): Contact? = fullContacts[contactId]

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    /** The numbers of the hidden contacts, once the contacts are loaded. */
    val hiddenNumbers: Flow<Set<String>> = combine(_isLoading, _privateContacts) { loading, contacts ->
        if (loading) null else contacts.filter { it.isHidden }.flatMapTo(HashSet()) { it.phoneNumbers }
    }.filterNotNull().distinctUntilChanged()

    private val _standardizeProgress = MutableStateFlow<Float?>(null)
    val standardizeProgress: StateFlow<Float?> = _standardizeProgress.asStateFlow()

    private val _availableAccounts = MutableStateFlow<List<Account>>(emptyList())
    val availableAccounts = _availableAccounts.asStateFlow()

    private val _writableAccounts = MutableStateFlow<List<Account>>(emptyList())

    /** Those of [availableAccounts] a contact can be put in. */
    val writableAccounts = _writableAccounts.asStateFlow()

    private val _moveFailed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** A private contact could not be moved out, and still is one. */
    val moveFailed = _moveFailed.asSharedFlow()

    private val _selectedAccount = MutableStateFlow<Account?>(null)
    val selectedAccount = _selectedAccount.asStateFlow()

    private val _showPrivateOnly = MutableStateFlow(false)
    val showPrivateOnly = _showPrivateOnly.asStateFlow()

    private val _showLocalOnly = MutableStateFlow(false)
    val showLocalOnly = _showLocalOnly.asStateFlow()

    private val _visibleAccounts = MutableStateFlow<Set<String>?>(preferenceManager.getVisibleAccounts())
    val visibleAccountsFlow = _visibleAccounts.asStateFlow()

    private val _sortOrder = MutableStateFlow(preferenceManager.getInt(PreferenceManager.KEY_CONTACT_SORT_ORDER, 0))
    val sortOrder = _sortOrder.asStateFlow()

    private val _displayOrder = MutableStateFlow(preferenceManager.getInt(PreferenceManager.KEY_CONTACT_DISPLAY_ORDER, 0))
    val displayOrder = _displayOrder.asStateFlow()

    /** The contacts ready to be searched, worked out away from the screen as they load. */
    val searchableContacts: StateFlow<List<SearchableContact>> = _allContacts
        .map { contacts -> contacts.map(::SearchableContact) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Groups the four filter flows so the outer combine stays within the
     * type-safe overloads. Past five flows, combine hands out an Array<Any?>
     * and every value has to be cast back by hand.
     */
    private data class ContactFilters(
        val privateOnly: Boolean,
        val localOnly: Boolean,
        val visibleAccounts: Set<String>?,
        val sortOrder: Int,
    )

    val filteredContacts = combine(
        _allContacts,
        _selectedAccount,
        combine(
            _showPrivateOnly,
            _showLocalOnly,
            _visibleAccounts,
            _sortOrder,
        ) { privateOnly, localOnly, visibleAccounts, sortOrder ->
            ContactFilters(privateOnly, localOnly, visibleAccounts, sortOrder)
        },
    ) { contacts, account, filters ->
        val (privateOnly, localOnly, visibleAccounts, sortOrder) = filters

        val baseFiltered = when {
            privateOnly -> contacts.filter { it.isPrivate }
            // Private contacts have no account either, yet are not in the phone's local memory.
            localOnly -> contacts.filter { !it.isPrivate && it.accountName == null && it.accountType == null }
            account == null -> {
                if (visibleAccounts == null) contacts
                else contacts.filter { contact ->
                    val key = if (contact.accountType == null && contact.accountName == null) "local|local" else "${contact.accountType}|${contact.accountName}"
                    visibleAccounts.contains(key) || contact.isPrivate
                }
            }
            else -> contacts.filter { it.accountName == account.name && it.accountType == account.type }
        }
        if (baseFiltered.size != contacts.size) Journal.note { "contacts: ${baseFiltered.size} of ${contacts.size} shown, the others filtered out" }
        
        val collator = nameCollator()
        if (sortOrder == 1) {
            baseFiltered.sortedWith(compareBy(collator) { it.sortingLastName() })
        } else {
            baseFiltered.sortedWith(compareBy(collator) { it.name })
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val groupedContacts = combine(filteredContacts, _sortOrder) { contacts, sortOrder ->
        val mainGroups = contacts.groupBy {
            val nameToUse = if (sortOrder == 1) {
                it.sortingLastName()
            } else {
                it.name
            }
            indexLetter(nameToUse)
        }.toMutableMap()

        val finalMap = linkedMapOf<Char, List<Contact>>()

        mainGroups.keys.filter { it.isLetter() }.sorted().forEach { char ->
            finalMap[char] = mainGroups[char]!!
        }

        val hashGroup = mainGroups['#']
        if (hashGroup != null) finalMap['#'] = hashGroup

        finalMap
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    init {
        fetchAccounts()
        try {
            contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, contactsObserver)
        } catch (e: SecurityException) {
            Journal.failed(e) { "contacts" }
        }
    }

    override fun onCleared() {
        super.onCleared()
        contentResolver.unregisterContentObserver(contactsObserver)
    }

    private val readings = NewestReading()

    fun fetchContacts() {
        viewModelScope.launch(Dispatchers.IO) {
            val reading = readings.start()
            if (_allContacts.value.isEmpty()) {
                _isLoading.value = true
            }
            val result = PerfLog.timed({ all -> "contacts: ${all.size} read, ${all.count { it.isPrivate }} private, ${all.count { it.isHidden }} hidden," }) { contactsRepo.getContacts() }
            readings.show(reading) {
                _privateContacts.value = result.filter { it.isPrivate }
                _allContacts.value = result.filterNot { it.isHidden }
                _isLoading.value = false
            }
        }
    }

    /**
     * For a tab coming into view. Once there are contacts, [contactsObserver] keeps them current,
     * and reading the whole address book again on every tab change cost frames of its animation.
     * An empty list is read again: it can be a permission granted since.
     */
    fun loadContacts() {
        if (_allContacts.value.isEmpty()) fetchContacts()
    }

    suspend fun getFullContactById(contactId: String): Contact? {
        return withContext(Dispatchers.IO) {
            contactsRepo.getContactById(contactId)?.also { fullContacts[contactId] = it }
        }
    }

    /**
     * Puts [contactId] in full in the cache, unless it is there already, waiting a moment at most: its
     * page then opens on its details rather than on its list entry, which lacks most of them.
     */
    suspend fun prefetchFullContact(contactId: String, waitMs: Long = PREFETCH_WAIT_MS) {
        if (fullContacts.containsKey(contactId)) return
        withTimeoutOrNull(waitMs) { getFullContactById(contactId) }
    }

    suspend fun getFullContactByNumber(number: String): Contact? {
        return withContext(Dispatchers.IO) {
            contactsRepo.getContactByNumber(number)?.also { fullContacts[it.id] = it }
        }
    }

    suspend fun getCloudDefaultAccount(): Account? = withContext(Dispatchers.IO) {
        contactsRepo.getCloudDefaultAccount()
    }

    fun fetchAccounts() {
        viewModelScope.launch(Dispatchers.IO) {
            _availableAccounts.value = contactsRepo.getAvailableAccounts()
            _writableAccounts.value = contactsRepo.getWritableAccounts()
        }
    }

    fun selectAccount(account: Account?) {
        _selectedAccount.value = account
        if (account != null) {
            _showPrivateOnly.value = false
            _showLocalOnly.value = false
        }
    }

    fun setShowPrivateOnly(show: Boolean) {
        _showPrivateOnly.value = show
        if (show) {
            _selectedAccount.value = null
            _showLocalOnly.value = false
        }
    }

    fun setShowLocalOnly(show: Boolean) {
        _showLocalOnly.value = show
        if (show) {
            _selectedAccount.value = null
            _showPrivateOnly.value = false
        }
    }

    fun setVisibleAccounts(accounts: Set<String>?) {
        if (accounts == null) {
            preferenceManager.setString(PreferenceManager.KEY_VISIBLE_ACCOUNTS, null)
        } else {
            preferenceManager.setVisibleAccounts(accounts)
        }
        _visibleAccounts.value = accounts
    }

    fun setSortOrder(order: Int) {
        preferenceManager.setInt(PreferenceManager.KEY_CONTACT_SORT_ORDER, order)
        _sortOrder.value = order
    }

    fun setDisplayOrder(order: Int) {
        preferenceManager.setInt(PreferenceManager.KEY_CONTACT_DISPLAY_ORDER, order)
        _displayOrder.value = order
    }

    fun toggleFavorite(contact: Contact) {
        viewModelScope.launch(Dispatchers.IO) {
            val newFavStatus = !contact.isFavorite
            contactsRepo.toggleFavorite(contact.id, newFavStatus)
            
            val currentOrder = preferenceManager.getFavoritesOrder().toMutableList()
            if (newFavStatus) {
                if (!currentOrder.contains(contact.id)) {
                    currentOrder.add(contact.id)
                    preferenceManager.setFavoritesOrder(currentOrder)
                }
            } else {
                if (currentOrder.contains(contact.id)) {
                    currentOrder.remove(contact.id)
                    preferenceManager.setFavoritesOrder(currentOrder)
                }
            }
            
            fetchContacts()
        }
    }

    suspend fun saveContact(contact: Contact): ContactSaveResult {
        return withContext(Dispatchers.IO) {
            val saved = contactsRepo.saveContact(contact)
            Journal.note { "contacts: saved ${if (contact.isPrivate) "a private one" else "one"}, $saved" }

            if (saved == ContactSaveResult.SAVED) {
                // Back on its page, the contact shows as just saved, before it is read again.
                if (contact.id.isNotEmpty() && contact.id != "0") fullContacts[contact.id] = contact
                // A private contact has no account: it would leave the next new contact on none.
                if (!contact.isPrivate) {
                    preferenceManager.setString(PreferenceManager.KEY_LAST_USED_ACCOUNT_NAME, contact.accountName)
                    preferenceManager.setString(PreferenceManager.KEY_LAST_USED_ACCOUNT_TYPE, contact.accountType)
                }
                fetchContacts()
            }
            saved
        }
    }
    
    /** Whether the settings send new contacts to the app's private storage. */
    val savesNewContactsPrivately: Boolean
        get() = preferenceManager.getString(PreferenceManager.KEY_NEW_CONTACT_STORAGE, null) == ContactStorage.PRIVATE

    /**
     * The one of [accounts] a new contact goes to, null for the phone's own storage: the one chosen in
     * the settings, else the last one used, else the [cloudDefaultAccount] the system wants.
     */
    fun accountForNewContact(accounts: List<Account>, cloudDefaultAccount: Account?): Account? {
        val storage = preferenceManager.getString(PreferenceManager.KEY_NEW_CONTACT_STORAGE, null)
        if (storage == ContactStorage.LOCAL && cloudDefaultAccount == null) return null
        return accounts.find { ContactStorage.of(it) == storage }
            ?: listOfNotNull(getLastUsedAccount(), cloudDefaultAccount).firstOrNull { it in accounts }
    }

    private fun getLastUsedAccount(): Account? {
        val name = preferenceManager.getString(PreferenceManager.KEY_LAST_USED_ACCOUNT_NAME, null)
        val type = preferenceManager.getString(PreferenceManager.KEY_LAST_USED_ACCOUNT_TYPE, null)
        return if (name != null && type != null) {
            Account(name, type)
        } else {
            null
        }
    }

    fun deleteContact(contactId: String) {
        viewModelScope.launch { deleteContactNow(contactId) }
    }

    /** Deletes [contactId] and returns once it is gone, for a screen that has to leave it behind. */
    suspend fun deleteContactNow(contactId: String) {
        withContext(Dispatchers.IO) {
            Journal.note { "contacts: deletes one" }
            contactsRepo.deleteContact(contactId)
            fullContacts.remove(contactId)

            val currentOrder = preferenceManager.getFavoritesOrder().toMutableList()
            if (currentOrder.contains(contactId)) {
                currentOrder.remove(contactId)
                preferenceManager.setFavoritesOrder(currentOrder)
            }

            fetchContacts()
        }
    }

    fun deleteContacts(contactIds: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            Journal.note { "contacts: deletes ${contactIds.size}" }
            contactsRepo.deleteContacts(contactIds)
            contactIds.forEach(fullContacts::remove)
            
            val currentOrder = preferenceManager.getFavoritesOrder().toMutableList()
            var changed = false
            contactIds.forEach { id ->
                if (currentOrder.contains(id)) {
                    currentOrder.remove(id)
                    changed = true
                }
            }
            if (changed) {
                preferenceManager.setFavoritesOrder(currentOrder)
            }
            
            fetchContacts()
        }
    }

    fun moveContacts(contactIds: List<String>, account: Account?) {
        viewModelScope.launch(Dispatchers.IO) {
            val moved = contactsRepo.moveContacts(contactIds, account?.name, account?.type)
            Journal.note { "contacts: ${contactIds.size} moved ${accountKind(account?.type)}, ${if (moved) "done" else "FAILED"}" }
            if (!moved) _moveFailed.emit(Unit)
            fetchContacts()
        }
    }

    /** The account the private contacts [contactIds] all came from, or null. */
    suspend fun getHomeAccount(contactIds: List<String>): Account? = withContext(Dispatchers.IO) {
        contactIds.map(contactsRepo::getHomeAccount).distinct().singleOrNull()
    }

    fun setCustomRingtone(contactId: String, ringtoneUri: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            contactsRepo.setCustomRingtone(contactId, ringtoneUri)
        }
    }

    suspend fun getIncomingRule(contactId: String): IncomingRule = withContext(Dispatchers.IO) {
        contactsRepo.getIncomingRule(contactId)
    }

    fun setIncomingRule(contactId: String, rule: IncomingRule) {
        viewModelScope.launch(Dispatchers.IO) {
            Journal.note { "contacts: the calls of one now ${rule.name}" }
            contactsRepo.setIncomingRule(contactId, rule)
        }
    }

    fun formatAllPhoneNumbers() {
        viewModelScope.launch(Dispatchers.IO) {
            _standardizeProgress.value = 0f
            contactsRepo.formatAllPhoneNumbers { current, total ->
                _standardizeProgress.value = if (total > 0) current.toFloat() / total else 1f
            }
            fetchContacts()
            _standardizeProgress.value = null
        }
    }

    fun makeContactPrivate(contactId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            Journal.note { "contacts: makes one private" }
            contactsRepo.makeContactPrivate(contactId)
            fetchContacts()
        }
    }

    fun setContactsHidden(contactIds: List<String>, hidden: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            Journal.note { "contacts: ${if (hidden) "hides" else "shows again"} ${contactIds.size}" }
            contactsRepo.setContactsHidden(contactIds, hidden)
            contactIds.forEach { fullContacts.remove(it) }
            fetchContacts()
        }
    }

    fun makeContactPublic(contactId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val moved = contactsRepo.makeContactPublic(contactId)
            Journal.note { "contacts: a private one made public, ${if (moved) "done" else "FAILED"}" }
            if (!moved) _moveFailed.emit(Unit)
            fetchContacts()
        }
    }

    fun exportPrivateContacts(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            Journal.note { "contacts: exports the private ones" }
            contactsRepo.exportPrivateContacts(uri)
        }
    }

    fun importPrivateContacts(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            Journal.note { "contacts: imports private ones" }
            contactsRepo.importPrivateContacts(uri)
            fetchContacts()
        }
    }

    private companion object {
        const val CHANGE_DEBOUNCE_MS = 500L
        // A contact loads in a few milliseconds: this only bounds a database slow to answer.
        const val PREFETCH_WAIT_MS = 150L
    }
}

/** The name a contact is filed under when sorting by last name: its family name, else its last word. */
