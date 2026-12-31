package auk.dialer.vroot

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setDefaultDialer
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
import auk.dialer.vroot.view.components.PrivateContactsLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A contact opened by another app, on its own over that app. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class ContactActivityTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var alice: String

    @Before
    fun setUp() {
        auk.setUpPhone()
        auk.save("Bob", "0711111111")
        alice = auk.save("Alice", "0612345678")
    }

    private fun contact(id: String) = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id)
    private fun open(action: String, address: Uri) = open(Intent(action, address))
    private fun open(intent: Intent) = screen.open(ContactActivity::class.java, intent)

    @Test
    fun itsPageComesWithItsCallsAndBackLeavesIt() {
        logCall("0612345678", System.currentTimeMillis())
        for (leave in listOf({ screen.back() }, { screen.tap(R.string.action_back) })) {
            open(Intent.ACTION_VIEW, contact(alice))
            screen.waitUntil("Alice's page") { screen.sees("06 12 34 56 78") && screen.sees(R.string.action_edit) }
            assertTrue(screen.holds(R.string.contact_recent_activity_title))
            assertFalse("the app's own screen is not there", screen.sees(R.string.nav_recents) || screen.sees("Bob"))
            leave()
            assertTrue(screen.activity.isFinishing)
        }
    }

    @Test
    fun fromItsFormBackReturnsToThePage() {
        open(Intent.ACTION_VIEW, contact(alice))
        screen.waitUntil("Alice's page") { screen.sees(R.string.action_edit) }
        screen.tap(R.string.action_edit)
        screen.waitUntil("the form") { screen.sees(R.string.action_save) }
        screen.back()
        screen.waitUntil("the page again") { screen.sees(R.string.action_edit) }
        assertFalse(screen.activity.isFinishing)
    }

    @Test
    fun aLinkToOneOfItsNumbersOpensTheContactNotTheOneOfThatId() {
        repeat(4) { auk.save("Autre $it", "047600000$it") }
        val row = auk.contacts.rows("SELECT data._id FROM data JOIN raw_contacts ON raw_contact_id = raw_contacts._id WHERE data1 = '0612345678'").single().single()!!
        assertFalse("the test needs two different ids", row == alice)
        val number = Uri.withAppendedPath(ContactsContract.Data.CONTENT_URI, row)
        open(Intent.ACTION_VIEW, number)
        screen.waitUntil("Alice's page") { screen.sees("06 12 34 56 78") }
        open(Intent.ACTION_EDIT, number)
        screen.waitUntil("Alice's form") { screen.sees("Alice") && screen.sees(R.string.action_save) }
        screen.back()
        assertTrue(screen.activity.isFinishing)
    }

    @Test
    fun aNewContactStartsWithWhatTheOtherAppKnows() {
        open(
            Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
                .putExtra(ContactsContract.Intents.Insert.NAME, "Alice Durand").putExtra(ContactsContract.Intents.Insert.PHONE, "0612345678")
                .putExtra(ContactsContract.Intents.Insert.EMAIL, "alice@example.org")
        )
        val told = screen.texts()
        assertTrue("$told", "0612345678" in told || "06 12 34 56 78" in told)
        assertTrue("$told", told.any { "Alice" in it })
        screen.scrollTo("alice@example.org")
    }

    @Test
    fun aContactThatIsNoMoreLeavesTheOtherAppAsItWas() {
        for (action in listOf(Intent.ACTION_VIEW, Intent.ACTION_EDIT)) {
            open(action, contact("9999"))
            screen.waitUntil("it to close") { screen.activity.isFinishing }
        }
    }

    @Test
    fun turningThePhoneKeepsTheScreenReached() {
        open(Intent.ACTION_VIEW, contact(alice))
        screen.waitUntil("Alice's page") { screen.sees(R.string.action_edit) }
        screen.tap(R.string.action_edit)
        screen.waitUntil("the form") { screen.sees(R.string.action_save) }
        screen.rebuild()
        screen.waitUntil("the form still") { screen.sees(R.string.action_save) }
        screen.back()
        screen.waitUntil("the page under it") { screen.sees(R.string.action_edit) }
        screen.back()
        assertTrue(screen.activity.isFinishing)
    }

    @Test
    fun leavingItLocksThePrivateContacts() {
        open(Intent.ACTION_VIEW, contact(alice))
        PrivateContactsLock.unlock(screen.activity)
        assertTrue("the test needs it unlocked", PrivateContactsLock.isUnlocked)
        screen.leave()
        assertFalse(PrivateContactsLock.isUnlocked)
    }

    @Test
    fun beforeTheAppIsSetUpItsOwnScreenTakesOver() {
        val steps = listOf({ setDefaultDialer(false) }, { setDefaultDialer(true); auk.get<PreferenceManager>().setBoolean(PreferenceManager.KEY_ONBOARDING_SHOWN, false) })
        for (step in steps) {
            step()
            open(Intent.ACTION_VIEW, contact(alice))
            assertTrue(screen.activity.isFinishing)
            shadowApp.nextStartedActivity.run {
                assertEquals(MainActivity::class.java.name, component!!.className)
                assertEquals(Intent.ACTION_VIEW, action)
                assertEquals(contact(alice), data)
            }
            assertNull(shadowApp.nextStartedActivity)
        }
    }
}
