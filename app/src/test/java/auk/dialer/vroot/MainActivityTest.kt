package auk.dialer.vroot

import android.app.Activity
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import auk.dialer.vroot.controller.MissedCallNotifier
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.vvm.VvmNotifier
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.placedCalls
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setDefaultDialer
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
import auk.dialer.vroot.view.screen.settings.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The ways into the app: its icon, its notifications, and what other apps ask of a phone app. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class MainActivityTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager

    @Before
    fun setUp() {
        auk.setUpPhone()
        prefs = auk.get()
    }

    private fun tel(action: String, number: String) = Intent(action, Uri.fromParts("tel", number, null))

    /** Asked by the app itself, through the entry other apps cannot reach. */
    private fun Intent.byTheApp() = setClassName(app, MainActivity.OWN_REQUEST)

    // Its icon

    @Test
    fun itOpensOnTheTabChosen() {
        screen.open()
        screen.waitUntil("the calls") { screen.sees(R.string.recents_empty_call_log) }
        assertTrue(screen.isOn(R.string.nav_recents))
    }

    @Test
    fun anotherTabMayBeTheFirst() {
        prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_CONTACTS)
        auk.save("Alice", "0612345678")
        screen.open()
        screen.waitUntil("the contacts") { screen.sees("Alice") }
        assertTrue(screen.isOn(R.string.nav_contacts))
    }

    @Test
    fun aSecondCopyOpenedByTheIconGivesWayToTheOneOpen() {
        // Android asks an activity whether it is the first of its task.
        val copy = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
        shadowOf(copy.get()).setIsTaskRoot(false)
        copy.create()
        assertTrue(copy.get().isFinishing)
        val called = Robolectric.buildActivity(MainActivity::class.java, tel(Intent.ACTION_DIAL, "0612345678"))
        shadowOf(called.get()).setIsTaskRoot(false)
        called.create()
        assertFalse("opened for a number, it stays", called.get().isFinishing)
        called.destroy()
    }

    // For another app

    @Test
    fun aNumberFromAnotherAppWaitsInTheDialpad() {
        screen.open(tel(Intent.ACTION_DIAL, "0612345678"))
        assertTrue("${screen.texts()}", screen.sees("0612345678"))
        assertTrue(screen.sees(R.string.content_desc_backspace))
        assertEquals(emptyList<Any>(), placedCalls)
    }

    @Test
    fun aNumberMayBeWrittenAnyWayALinkDoes() {
        screen.open(Intent(Intent.ACTION_VIEW, Uri.parse("tel:06%2012%2034%2056%2078")))
        assertTrue("${screen.texts()}", screen.sees("06 12 34 56 78"))
        for (flags in listOf(0, Intent.FLAG_ACTIVITY_SINGLE_TOP)) {
            screen.reopen(Intent(Intent.ACTION_DIAL, Uri.parse("tel:%2A%2321%23")).addFlags(flags))
            assertTrue("${screen.texts()}", screen.sees("*#21#"))
        }
    }

    @Test
    fun askedToCallByItselfItCalls() {
        screen.open(tel(Intent.ACTION_CALL, "0612345678").byTheApp())
        assertEquals(listOf("tel:0612345678" to null), placedCalls)
        assertFalse(screen.sees(R.string.content_desc_backspace))
    }

    @Test
    fun anotherAppCannotHaveItCall() {
        val launchers = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS)
            .activities!!.filter { it.exported && (it.targetActivity ?: it.name) == MainActivity::class.java.name }.map { it.name }
        assertTrue("$launchers", launchers.size > 20 && MainActivity.OWN_REQUEST !in launchers)
        for (name in listOf(MainActivity::class.java.name, launchers.last())) {
            screen.open(tel(Intent.ACTION_CALL, "0612345678").setClassName(app, name))
            assertEquals(name, emptyList<Any>(), placedCalls)
            assertTrue("it waits in the dialpad: ${screen.texts()}", screen.sees("0612345678"))
        }
    }

    @Test
    fun anotherAppCannotHaveItWriteNorTakeANotificationAway() {
        // Seeing the call history takes them away too.
        prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_CONTACTS)
        MissedCallNotifier.notify(app, "0612345678", "Alice", null, null)
        val manager = app.getSystemService(NotificationManager::class.java)
        screen.open(tel(MainActivity.ACTION_MESSAGE_CALLER, "0612345678").putExtra(MainActivity.EXTRA_DISMISS_NOTIFICATION, manager.activeNotifications.single().id))
        assertEquals(emptyList<Intent>(), screen.sent().filter { it.action == Intent.ACTION_SENDTO })
        assertEquals(1, manager.activeNotifications.size)
    }

    @Test
    fun aCodeIsNeverDialledByItself() {
        for (code in listOf("*#06#", "*#*#4636#*#*", "##002#", "*# 21 #")) {
            screen.open(tel(Intent.ACTION_CALL, code).byTheApp())
            assertEquals(code, emptyList<Any>(), placedCalls)
            assertTrue("${screen.texts()}", screen.sees(R.string.content_desc_backspace))
        }
    }

    @Test
    fun aCodeFromAnotherAppWaitsForTheCallButton() {
        val code = "*#*#4636#*#*"
        screen.open(tel(Intent.ACTION_DIAL, code))
        screen.settle()
        assertTrue("${screen.texts()}", screen.sees(code))
        assertEquals(emptyList<Intent>(), codesRun())
        screen.tap(R.string.action_call)
        assertTrue(codesRun().isNotEmpty())
        assertEquals(emptyList<Any>(), placedCalls)
    }

    private fun codesRun() = shadowApp.broadcastIntents.filter { it.data?.scheme == "android_secret_code" }

    @Test
    fun beforeItIsThePhoneAppNothingIsCalled() {
        setDefaultDialer(false)
        screen.open(tel(Intent.ACTION_CALL, "0612345678").byTheApp())
        assertEquals(emptyList<Any>(), placedCalls)
    }

    @Test
    fun theDialerMayBeAskedForEmpty() {
        screen.open(Intent(Intent.ACTION_DIAL))
        assertTrue("${screen.texts()}", screen.sees(R.string.content_desc_backspace))
        assertFalse(screen.tells("06"))
    }

    @Test
    fun aLinkToAContactOpensItsPage() {
        auk.save("Bob", "0711111111")
        val alice = auk.save("Alice", "0612345678")
        screen.open(Intent(Intent.ACTION_VIEW, Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, alice)))
        screen.waitUntil("Alice's page") { screen.sees("06 12 34 56 78") && screen.sees(R.string.action_edit) }
        assertFalse(screen.sees("Bob"))
    }

    @Test
    fun aLinkToOneOfItsNumbersOpensTheContactNotTheOneOfThatId() {
        auk.save("Bob", "0711111111")
        val alice = auk.save("Alice", "0612345678")
        repeat(4) { auk.save("Autre $it", "047600000$it") }
        val row = auk.contacts.rows("SELECT data._id FROM data JOIN raw_contacts ON raw_contact_id = raw_contacts._id WHERE data1 = '0612345678'").single().single()!!
        assertFalse("the test needs two different ids", row == alice)
        val number = Uri.withAppendedPath(ContactsContract.Data.CONTENT_URI, row)
        screen.open(Intent(Intent.ACTION_VIEW, number))
        screen.waitUntil("Alice's page") { screen.sees("06 12 34 56 78") }
        screen.open(Intent(Intent.ACTION_EDIT, number))
        screen.waitUntil("Alice's form") { screen.sees("Alice") && screen.sees(R.string.action_save) }
    }

    @Test
    fun aNewContactStartsWithWhatTheOtherAppKnows() {
        screen.open(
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
    fun aContactThatIsNoMoreIsNotEdited() {
        screen.open(Intent(Intent.ACTION_EDIT, Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, "9999")))
        screen.waitUntil("the calls again") { screen.sees(R.string.recents_empty_call_log) && !screen.sees(R.string.contact_edit_title) }
    }

    @Test
    fun aContactMayBeOpenedToBeEdited() {
        val alice = auk.save("Alice", "0612345678")
        screen.open(Intent(Intent.ACTION_EDIT, Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, alice)))
        screen.waitUntil("the form") { screen.sees("Alice") && screen.sees(R.string.action_save) }
    }

    // Its notifications

    /** What the only notification shown opens. */
    private fun tapped(): Intent = shadowOf(app.getSystemService(NotificationManager::class.java).activeNotifications.single().notification.contentIntent).savedIntent

    @Test
    fun aMissedCallOpensTheRecentsWhereverTheAppWas() {
        prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_FAVORITES)
        MissedCallNotifier.notify(app, "0612345678", "Alice", null, null)
        val missed = tapped()
        screen.open(missed)
        assertTrue(screen.isOn(R.string.nav_recents))
        screen.tap(R.string.nav_contacts)
        screen.reopen(missed)
        assertTrue("from another tab", screen.isOn(R.string.nav_recents))
        screen.openSettings(SettingsPage.Sound)
        screen.reopen(missed)
        assertTrue("from the settings", screen.isOn(R.string.nav_recents))
    }

    @Test
    fun aTabTakenOffTheBarOpensOnItsOwn() {
        prefs.setHiddenBottomNavTabs(setOf(PreferenceManager.TAB_VOICEMAIL))
        screen.open()
        assertFalse(screen.sees(R.string.nav_voicemail))
        screen.reopen(Intent(VvmNotifier.ACTION_VIEW_VOICEMAIL))
        assertTrue("${screen.texts()}", screen.sees(R.string.nav_voicemail))
        screen.back()
        assertTrue(screen.isOn(R.string.nav_recents))
    }

    @Test
    fun aNewVoicemailOpensTheVoicemail() {
        screen.open(Intent(VvmNotifier.ACTION_VIEW_VOICEMAIL))
        assertTrue(screen.isOn(R.string.nav_voicemail))
    }

    @Test
    fun theButtonsOfAMissedCallCallBackOrWriteAndTakeItAway() {
        val manager = app.getSystemService(NotificationManager::class.java)
        screen.open()
        for ((index, expected) in listOf(Intent.ACTION_CALL, MainActivity.ACTION_MESSAGE_CALLER).withIndex()) {
            MissedCallNotifier.notify(app, "0612345678", "Alice", null, null)
            val button = shadowOf(manager.activeNotifications.single().notification.actions[index].actionIntent).savedIntent
            assertEquals(expected, button.action)
            screen.reopen(button)
            assertEquals(0, manager.activeNotifications.size)
        }
        assertEquals(listOf("tel:0612345678" to null), placedCalls)
        assertEquals(listOf("smsto:0612345678"), screen.sent().filter { it.action == Intent.ACTION_SENDTO }.map { it.dataString })
    }

    // Once each

    @Test
    fun turningThePhoneDoesNotAskAgain() {
        screen.open(Intent(Intent.ACTION_DIAL))
        screen.back()
        assertTrue(screen.isOn(R.string.nav_recents))
        screen.rebuild()
        assertTrue("${screen.texts()}", screen.isOn(R.string.nav_recents))
    }

    @Test
    fun openedAgainFromTheAppsUsedLatelyItDoesNotAskAgain() {
        screen.open(tel(Intent.ACTION_CALL, "0612345678").byTheApp().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        assertEquals(emptyList<Any>(), placedCalls)
    }

    // Before it is the phone app

    @Test
    fun itAsksToBeThePhoneAppAndOpensOnceItIs() {
        setDefaultDialer(false)
        shadowOf(app.getSystemService(RoleManager::class.java)).addAvailableRole(RoleManager.ROLE_DIALER)
        screen.open()
        assertTrue("${screen.texts()}", screen.sees(R.string.default_dialer_headline))
        assertFalse(screen.sees(R.string.nav_recents))
        screen.sent()
        screen.tap(R.string.default_dialer_set_as_default)
        val request = screen.sent().single()
        screen.answer(request, Activity.RESULT_CANCELED)
        assertTrue(screen.sees(R.string.default_dialer_denied_message))
        screen.tap(R.string.default_dialer_set_as_default)
        setDefaultDialer()
        screen.answer(screen.sent().single(), Activity.RESULT_OK)
        assertTrue("${screen.texts()}", screen.isOn(R.string.nav_recents))
    }
}
