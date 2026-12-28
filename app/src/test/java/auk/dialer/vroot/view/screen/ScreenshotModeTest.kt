package auk.dialer.vroot.view.screen

import android.accounts.Account
import android.provider.ContactsContract.CommonDataKinds.Event
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallActivity
import auk.dialer.vroot.controller.util.NumberTagStore
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.PrivacyMask
import auk.dialer.vroot.modal.data.AddressEntry
import auk.dialer.vroot.controller.RecordingLocation
import auk.dialer.vroot.controller.RecordingStorage
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactEvent
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeBlockedNumberProvider
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addAccounts
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.leaveVoicemail
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.openContact
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.view.screen.settings.SettingsPage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Each screen opened twice: as usual, where it does tell who people are, then in screenshot mode, where nothing may. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class ScreenshotModeTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private lateinit var alice: String
    private val now = System.currentTimeMillis()
    private val words = listOf(
        "alice", "durand", "lili", "acme", "example", "rue", "1990", "deux fois", "bob", "martin", "chloé", "zola", "plombier", "bureau"
    )
    private val numbers = listOf("0612345678", "0622222201", "0633333302", "0644444403", "0476000001", "0476000002")

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        prefs = auk.get()
        val contacts = auk.get<IContactsRepository>()
        addAccounts(Account("alice@example.org", "com.google"))
        alice = auk.save(
            Contact(
                id = "", name = "Alice Durand", givenName = "Alice", familyName = "Durand", nickname = "Lili", company = "Acme", notes = "Sonner deux fois",
                phoneNumbers = listOf("0612345678", "0622222201"), emails = listOf("alice@example.org"), addressEntries = listOf(AddressEntry("1 rue de l'Exemple")),
                events = listOf(ContactEvent(Event.TYPE_BIRTHDAY, null, "1990-03-14"))
            )
        )
        contacts.toggleFavorite(alice, true)
        auk.save("Bob Martin", "0633333302")
        auk.save(Contact(id = "", name = "Chloé Zola", phoneNumbers = listOf("0644444403"), isPrivate = true))
        auk.get<NumberTagStore>().set("0476000001", "Plombier", null, null)
        repeat(4) { logCall("0476000001", now - it) }
        logCall("0612345678", now - 1000)
        leaveVoicemail("0476000001", now)
        leaveVoicemail("0633333302", now - 1000)
        FakeBlockedNumberProvider.install().run { listOf("0476000002", "0633333302").forEach(::block) }
        prefs.setInt(PreferenceManager.KEY_RECORDING_LOCATION, RecordingLocation.Private.value)
        for (caller in listOf("0476000001", "Bob_Martin")) File(RecordingStorage.workingDirectory(app), "${caller}_20260102_030405.m4a").writeText("call")
        prefs.setString("speed_dial_2", "Alice Durand|0612345678")
        prefs.setString(PreferenceManager.KEY_FAKE_CALL_NAME, "Le bureau")
        prefs.setString(PreferenceManager.KEY_FAKE_CALL_NUMBER, "0476000001")
    }

    private fun told(): List<String> = screen.written().filter { text ->
        val digits = text.filter(Char::isDigit)
        words.any { it in text.lowercase() } || numbers.any { it.drop(1).dropLast(2) in digits }
    }

    /** How the screens write them, in the mode they are in. */
    private val shown get() = PrivacyMask.of(app, prefs)
    private fun see(name: String) = shown.name(name).let { name -> screen.waitUntil(name) { screen.sees(name) } }
    private fun openName(name: String) { see(name); screen.tap(shown.name(name)) }

    private fun check(vararg places: Pair<String, () -> Unit>) {
        val told = mutableListOf<String>()
        for ((place, open) in places) {
            prefs.setBoolean(PreferenceManager.KEY_SCREENSHOT_MODE, false)
            open()
            assertTrue("nothing to hide at: $place, ${screen.texts()}", told().isNotEmpty())
            prefs.setBoolean(PreferenceManager.KEY_SCREENSHOT_MODE, true)
            open()
            screen.eachScreenful { told += told().map { "$place: $it" } }
        }
        assertEquals(emptyList<String>(), told.distinct())
    }

    private fun openTab(tab: Int, first: String) {
        prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, tab)
        screen.open()
        see(first)
    }

    @Test
    fun theTabsNameNobody() = check(
        "recents" to { openTab(PreferenceManager.TAB_RECENTS, "Alice Durand") },
        "contacts" to { openTab(PreferenceManager.TAB_CONTACTS, "Bob Martin") },
        "contacts by last name" to {
            prefs.setInt(PreferenceManager.KEY_CONTACT_DISPLAY_ORDER, 1)
            prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_CONTACTS)
            screen.open()
            shown.name("Bob Martin", "Martin, Bob").let { name -> screen.waitUntil(name) { screen.sees(name) } }
            prefs.setInt(PreferenceManager.KEY_CONTACT_DISPLAY_ORDER, 0)
        },
        "favourites" to { openTab(PreferenceManager.TAB_FAVORITES, "Alice Durand") },
        "voicemail" to { openTab(PreferenceManager.TAB_VOICEMAIL, "Bob Martin") },
        "recordings" to { openTab(PreferenceManager.TAB_RECORDINGS, "Bob Martin") }
    )

    private fun search(text: String) {
        openTab(PreferenceManager.TAB_CONTACTS, "Bob Martin")
        screen.tap(R.string.top_bar_search_placeholder)
        screen.type(text)
        screen.waitUntil("what is found") { screen.sees(R.string.search_results_header) || screen.sees(shown.number("0476000001")) }
    }

    @Test
    fun theSearchAndTheDialpadNameNobody() = check(
        "search" to { search("li") },
        "search of a tag" to { search("pl") },
        "dialpad" to {
            openTab(PreferenceManager.TAB_RECENTS, "Alice Durand")
            screen.tap(R.string.content_desc_dialpad)
            listOf("2", "5", "4").forEach(screen::tap)
            see("Alice Durand")
        }
    )

    @Test
    fun thePagesOfPeopleNameNobody() = check(
        "contact" to { screen.openContact(alice) },
        "numbers to choose from" to {
            screen.openContact(alice)
            screen.tap(R.string.contact_details_call)
            shown.number("0622222201").let { number -> screen.waitUntil(number) { screen.sees(number) } }
        },
        "contact form" to {
            screen.openContact(alice)
            screen.tap(R.string.action_edit)
            screen.waitUntil("the form") { screen.sees(R.string.contact_edit_first_name) }
        },
        "unknown number" to {
            openTab(PreferenceManager.TAB_RECENTS, "Alice Durand")
            screen.tap(screen.texts().first { it.startsWith(shown.number("0476000001")) })
            screen.waitUntil("its page") { screen.sees(R.string.contact_details_info_title) }
        },
        "history" to {
            openTab(PreferenceManager.TAB_RECENTS, "Alice Durand")
            screen.tap(screen.texts().first { it.startsWith(shown.number("0476000001")) })
            screen.waitUntil("the calls") { runCatching { screen.scrollTo(R.string.contact_show_full_history) }.isSuccess }
            screen.tap(R.string.contact_show_full_history)
        }
    )

    @Test
    fun theSettingsNameNobody() = check(
        "speed dial" to { screen.openSettings(SettingsPage.SpeedDial) },
        "speed dial, contacts to pick" to {
            screen.openSettings(SettingsPage.SpeedDial)
            screen.tap(R.string.settings_speed_dial_not_assigned)
            see("Bob Martin")
        },
        "blocked" to { screen.openSettings(SettingsPage.Blocked); see("Bob Martin") },
        "unblock" to {
            screen.openSettings(SettingsPage.Blocked)
            see("Bob Martin")
            screen.tap(R.string.action_unblock)
        },
        "contacts to block" to {
            screen.openSettings(SettingsPage.Blocked)
            screen.tap(R.string.blocked_select_or_enter_button)
            see("Alice Durand")
        },
        "private contacts" to { screen.openSettings(SettingsPage.PrivateContacts); see("Chloé Zola") },
        "visibility" to { screen.openSettings(SettingsPage.Visibility) },
        "fake call" to { screen.openSettings(SettingsPage.FakeCall) }
    )

    @Test
    fun aCallNamesNobody() {
        val phone = auk.phone
        val call = phone.rings("0612345678")
        check("ringing" to { screen.open(CallActivity::class.java); see("Alice Durand") })
        phone.end(call)
        phone.remove(call)
        phone.talksTo("0633333302")
        phone.rings("0476000001")
        check("second call" to { screen.open(CallActivity::class.java); see("Bob Martin") })
    }
}
