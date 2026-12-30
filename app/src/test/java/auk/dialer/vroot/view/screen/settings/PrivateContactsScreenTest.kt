package auk.dialer.vroot.view.screen.settings

import android.accounts.Account
import android.app.Activity
import android.content.Intent
import android.net.Uri
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.modal.repository.CallLogRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakePhoneLock
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addAccounts
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.placedCalls
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.view.components.PrivateContactsLock
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi", shadows = [FakePhoneLock::class])
class PrivateContactsScreenTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var contacts: IContactsRepository

    @Before
    fun setUp() {
        auk.setUpPhone()
        PrivateContactsLock.lock()
        contacts = auk.get()
    }

    private fun savePrivate(name: String, number: String = "0612345678", hidden: Boolean = false): String {
        val id = auk.save(Contact(id = "", name = name, phoneNumbers = listOf(number), isPrivate = true))
        if (hidden) contacts.setContactsHidden(listOf(id), true)
        return id
    }

    private fun openPage() = screen.openSettings(SettingsPage.PrivateContacts)
    private fun stored() = contacts.getContacts().associate { it.name to it }
    private fun menuOf(name: String) {
        val line = screen.placeOf(name).y
        val menus = screen.placesOf(app.getString(R.string.playback_more_options))
        screen.touchAt(menus.minBy { abs(it.y - line) })
    }

    @Test
    fun withoutAnyContactsCanBePicked() {
        auk.save("Alice Durand", "0612345678")
        auk.save("Bob Martin", "0476000001")
        auk.save("Chloé Zola", "0476000002")
        openPage()
        assertTrue(screen.sees(R.string.settings_private_empty))
        screen.tap(R.string.private_contacts_pick_button)
        screen.waitUntil("the contacts to pick from") { screen.sees("Alice Durand") }
        screen.tap("Alice Durand")
        screen.tap("Bob Martin")
        screen.tap("Chloé Zola")
        screen.tap("Bob Martin")
        screen.tap(app.getString(R.string.private_contacts_make_private_action) + " (2)")
        screen.waitUntil("they are private") { stored().filterValues { it.isPrivate }.keys == setOf("Alice Durand", "Chloé Zola") }
        screen.waitUntil("they are listed") { screen.sees("Alice Durand") && screen.sees("Chloé Zola") }
        assertFalse(screen.sees("Bob Martin"))
    }

    @Test
    fun oneIsCalledOrOpenedFromThere() {
        savePrivate("Alice Durand")
        openPage()
        screen.tap(app.getString(R.string.content_desc_call_named, "Alice Durand"))
        assertEquals("tel:0612345678", placedCalls.single().first)
        screen.tap("Alice Durand")
        screen.waitUntil("her page") { screen.sees(R.string.action_edit) }
    }

    @Test
    fun theSearchKeepsThoseItFinds() {
        savePrivate("Alice Durand", "0612345678")
        savePrivate("Bob Martin", "0476000001")
        openPage()
        screen.type(R.string.search_contacts_placeholder, "alice")
        assertTrue(screen.sees("Alice Durand"))
        assertFalse(screen.sees("Bob Martin"))
        screen.type("0476")
        assertEquals(listOf(false, true), listOf("Alice Durand", "Bob Martin").map(screen::sees))
        screen.type("zzz")
        assertTrue(screen.sees(R.string.search_no_results_title))
    }

    @Test
    fun oneIsEditedMovedOutOrDeletedFromItsMenu() {
        savePrivate("Alice Durand")
        savePrivate("Bob Martin", "0476000001")
        openPage()
        menuOf("Bob Martin")
        screen.tap(R.string.action_edit)
        screen.waitUntil("his form") { screen.sees(R.string.action_save) && screen.sees("Martin") }
        screen.back()

        menuOf("Bob Martin")
        screen.tap(R.string.contact_move_to_public_storage)
        screen.tap(R.string.label_local_memory)
        screen.waitUntil("he is out") { !stored().getValue("Bob Martin").isPrivate }
        assertTrue(stored().getValue("Alice Durand").isPrivate)
        screen.waitUntil("the list follows") { !screen.sees("Bob Martin") }

        menuOf("Alice Durand")
        screen.tap(R.string.action_delete_permanently)
        screen.tap(R.string.action_cancel)
        assertTrue("Alice Durand" in stored())
        menuOf("Alice Durand")
        screen.tap(R.string.action_delete_permanently)
        screen.tap(R.string.action_delete)
        screen.waitUntil("she is gone") { stored().keys == setOf("Bob Martin") }
    }

    @Test
    fun oneGoesBackToTheAccountChosen() {
        addAccounts(Account("alice@example.org", "com.google"))
        savePrivate("Alice Durand")
        openPage()
        menuOf("Alice Durand")
        screen.tap(R.string.contact_move_to_public_storage)
        screen.tap(screen.texts().first { "alice@example.org" in it })
        screen.waitUntil("she is there") { stored().getValue("Alice Durand").run { !isPrivate && accountName == "alice@example.org" } }
    }

    @Test
    fun selectedTogetherTheyAreHiddenMovedOrDeleted() {
        for ((index, name) in listOf("Alice", "Bob", "Chloé").withIndex()) savePrivate(name, "047600000$index")
        openPage()
        screen.hold("Alice")
        assertEquals("one is selected", true, screen.sees("1"))
        screen.tap("Bob")
        screen.tap("Alice")
        assertTrue(screen.sees("1"))
        screen.back()
        assertTrue("back leaves the selection", screen.sees(R.string.settings_private_title))

        screen.hold("Alice")
        screen.tap(R.string.action_select_all)
        assertTrue(screen.sees("3"))
        screen.tap("Chloé")
        screen.tap(R.string.action_hide)
        screen.waitUntil("two are hidden") { stored().filterValues { it.isHidden }.keys == setOf("Alice", "Bob") }

        screen.hold("Alice")
        screen.tap("Bob")
        assertFalse("both are hidden already", screen.sees(R.string.action_hide))
        screen.tap(R.string.action_unhide)
        screen.waitUntil("none is") { stored().values.none { it.isHidden } }

        screen.hold("Alice")
        screen.tap(R.string.contact_move_to_public_storage)
        screen.tap(R.string.label_local_memory)
        screen.waitUntil("she is out") { stored().filterValues { it.isPrivate }.keys == setOf("Bob", "Chloé") }
        assertFalse(screen.sees(R.string.action_select_all))

        screen.hold("Bob")
        screen.tap(R.string.action_delete_permanently)
        screen.tap(R.string.action_delete)
        screen.waitUntil("he is gone") { stored().keys == setOf("Alice", "Chloé") }
    }

    @Test
    fun theyAreExportedThenImportedElsewhere() {
        savePrivate("Alice Durand")
        openPage()
        val file = Uri.fromFile(File(app.cacheDir, "private.vcf").apply { createNewFile() })
        screen.sent()
        screen.tap(R.string.action_export)
        val request = screen.sent().single()
        assertEquals(Intent.ACTION_CREATE_DOCUMENT to "private_contacts.vcf", request.action to request.getStringExtra(Intent.EXTRA_TITLE))
        screen.answer(request, Activity.RESULT_OK, Intent().setData(file))
        screen.waitUntil("the file is written") { "Alice" in File(file.path!!).readText() }

        stored().values.forEach { contacts.deleteContact(it.id) }
        screen.tap(R.string.action_import)
        screen.answer(screen.sent().single(), Activity.RESULT_OK, Intent().setData(file))
        screen.waitUntil("she is back, private") { stored()["Alice Durand"]?.isPrivate == true }
    }

    // Hidden ones, behind the phone's lock

    @Test
    fun hiddenOnesWaitForThePhonesLockAndLockAgainOnceTheAppIsLeft() {
        savePrivate("Alice Durand", hidden = true)
        FakePhoneLock.install()
        openPage()
        assertEquals("asked at once", 1, FakePhoneLock.asked)
        assertTrue(screen.sees(R.string.private_locked_title))
        assertFalse(screen.tells("Alice"))
        FakePhoneLock.refuse()
        screen.settle()
        assertFalse(screen.tells("Alice"))
        screen.tap(R.string.private_unlock)
        assertEquals(2, FakePhoneLock.asked)
        FakePhoneLock.open()
        screen.settle()
        assertTrue("${screen.texts()}", screen.sees("Alice Durand") && screen.sees(R.string.private_hidden_badge))
        screen.leave()
        screen.comeBack()
        assertTrue(screen.sees(R.string.private_locked_title))
        assertFalse(screen.tells("Alice"))
        assertEquals("asked again", 3, FakePhoneLock.asked)
    }

    @Test
    fun aHiddenOnesPageClosesOnceTheAppIsLeft() {
        savePrivate("Alice Durand", hidden = true)
        FakePhoneLock.install()
        openPage()
        FakePhoneLock.open()
        screen.settle()
        screen.tap("Alice Durand")
        screen.waitUntil("her page") { screen.sees(R.string.action_edit) }
        screen.leave()
        screen.comeBack()
        assertFalse("${screen.texts()}", screen.tells("Alice"))
        assertTrue(screen.sees(R.string.private_locked_title))
    }

    @Test
    fun withoutAnyHiddenOrWithoutALockNothingIsAsked() {
        val alice = savePrivate("Alice Durand")
        FakePhoneLock.install()
        openPage()
        assertTrue(screen.sees("Alice Durand"))
        assertEquals("none is hidden", 0, FakePhoneLock.asked)
        FakePhoneLock.takeOff()
        contacts.setContactsHidden(listOf(alice), true)
        openPage()
        screen.waitUntil("she is shown") { screen.sees("Alice Durand") }
        assertEquals("the phone has no lock", 0, FakePhoneLock.asked)
    }

    @Test
    fun theCallsOfHiddenOnesCanBeKeptOutOfTheHistory() {
        val prefs = auk.get<PreferenceManager>()
        openPage()
        screen.waitUntil("the choice made") { screen.sees(R.string.private_hidden_calls_number_only) }
        screen.tap(R.string.private_hidden_calls)
        screen.tap(R.string.private_hidden_calls_kept_out)
        assertEquals(CallLogRepository.HIDDEN_CALLS_KEPT_OUT, prefs.getInt(PreferenceManager.KEY_HIDDEN_CONTACT_CALLS, 0))
        assertTrue(screen.sees(R.string.private_hidden_calls_kept_out))
    }

    @Test
    fun aNumberTypedOnlyFindsItsContact() {
        auk.save("Alice Durand", "0612345678")
        screen.openSettings(SettingsPage.PrivateContacts)
        screen.tap(R.string.private_contacts_pick_button)
        screen.type(R.string.search_contacts_placeholder, "0612345678")
        assertFalse("nobody's number cannot be made private", screen.sees(app.getString(R.string.contact_selection_use_number, "0612345678")))
        screen.tap("Alice Durand")
        screen.tap(app.getString(R.string.private_contacts_make_private_action) + " (1)")
        screen.waitUntil("she is private") { auk.get<IContactsRepository>().getContacts().single().isPrivate }
    }
}
