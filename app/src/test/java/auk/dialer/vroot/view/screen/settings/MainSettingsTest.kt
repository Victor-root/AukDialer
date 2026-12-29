package auk.dialer.vroot.view.screen.settings

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.content.Intent
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addAccounts
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.setDefaultDialer
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.telecom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The first page of the settings. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class MainSettingsTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()
    private val account = Account("alice@example.org", "com.google")
    private val storage get() = auk.get<PreferenceManager>().getString(PreferenceManager.KEY_NEW_CONTACT_STORAGE, null)

    @Before
    fun setUp() = auk.setUpPhone()

    @Test
    fun withoutTheRoleOfPhoneAppItOffersToTakeIt() {
        screen.openSettings()
        assertFalse(screen.sees(R.string.settings_default_dialer_headline))

        setDefaultDialer(false)
        // Refused, the row stays; taken, it goes.
        openPageItself()
        fun ask() {
            screen.sent()
            screen.tap(R.string.settings_default_dialer_headline)
        }
        ask()
        val request = shadowOf(screen.activity).nextStartedActivityForResult.intent
        assertEquals("android.app.role.action.REQUEST_ROLE", request.action)
        screen.answer(request, Activity.RESULT_CANCELED)
        assertTrue(screen.sees(R.string.settings_default_dialer_headline))
        ask()
        setDefaultDialer(true)
        screen.answer(request, Activity.RESULT_OK)
        assertFalse(screen.sees(R.string.settings_default_dialer_headline))
    }

    // The settings can only be reached with the role, which another app may take while they are open.
    private fun openPageItself() {
        screen.tap(R.string.settings_call_settings_headline)
        screen.back()
    }

    /** Picks what says [choice], after which the row says [shown]. */
    private fun choose(choice: String, shown: String = choice) {
        screen.openSettings()
        screen.tap(R.string.settings_new_contact_storage)
        screen.tap(choice)
        assertFalse(screen.sees(R.string.settings_new_contact_storage_choose))
        screen.scrollTo(shown)
    }

    @Test
    fun newContactsGoWhereItIsSaid() {
        addAccounts(account)
        choose(app.getString(R.string.contact_edit_private_storage))
        saveNew("Alice")
        assertTrue(auk.get<IContactsRepository>().getContacts().single { it.name == "Alice" }.isPrivate)

        choose(account.name, shown = "Google")
        saveNew("Bob")
        assertEquals(account.name, auk.get<IContactsRepository>().getContacts().single { it.name == "Bob" }.accountName)

        choose(app.getString(R.string.settings_new_contact_storage_last_used))
        assertEquals("nothing kept", null, storage)
    }

    private fun saveNew(name: String) {
        screen.open()
        screen.tap(R.string.nav_contacts)
        screen.tap(R.string.action_add_contact)
        screen.waitUntil("the form") { screen.sees(R.string.contact_edit_first_name) }
        screen.type(R.string.contact_edit_first_name, name)
        screen.type(R.string.contact_edit_phone_field_label, "0612345678")
        screen.tap(R.string.action_save)
        screen.waitUntil("$name is saved") { auk.get<IContactsRepository>().getContacts().any { it.name == name } }
    }

    @Test
    fun anAccountGoneFromThePhoneIsForgotten() {
        addAccounts(account)
        choose(account.name, shown = "Google")
        shadowOf(AccountManager.get(app)).removeAllAccounts()
        screen.openSettings()
        screen.scrollTo(R.string.settings_new_contact_storage_last_used)
        assertFalse(screen.sees("Google"))
    }

    @Test
    fun thePhonesOwnListOfBlockedNumbersIsATapAway() {
        screen.openSettings(SettingsPage.Blocked)
        val list = Intent("android.telecom.action.MANAGE_BLOCKED_NUMBERS")
        shadowOf(telecom).setManageBlockNumbersIntent(list)
        screen.sent()
        screen.tap(R.string.settings_blocked_system_button)
        assertEquals(list.action, screen.sent().single().action)
    }
}
