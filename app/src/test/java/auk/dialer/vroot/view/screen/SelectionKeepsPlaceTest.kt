package auk.dialer.vroot.view.screen

import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeBlockedNumberProvider
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.leaveVoicemail
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.view.screen.settings.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The list stays where it is when one of its lines is selected. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class SelectionKeepsPlaceTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()
    private val prefs get() = auk.get<PreferenceManager>()

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        FakeBlockedNumberProvider.install()
    }

    private fun jump(label: String): Float {
        val before = screen.placeOf(label).y
        screen.hold(label)
        return (screen.placeOf(label).y - before) / 2
    }

    @Test fun recents() { logCall("0476000001", System.currentTimeMillis()); screen.open(); screen.waitUntil("it") { screen.sees("04 76 00 00 01") }; assertEquals(0f, jump("04 76 00 00 01")) }
    @Test fun recentsWithFilters() { prefs.setShowHeaderFilters(true); recents() }
    @Test fun history() {
        repeat(5) { logCall("0476000001", System.currentTimeMillis() - it * 60_000) }; screen.open(); screen.waitUntil("it") { screen.sees("04 76 00 00 01 (5)") }
        screen.tap("04 76 00 00 01 (5)"); screen.waitUntil("page") { screen.sees(R.string.contact_details_info_title) }
        screen.waitUntil("the calls") { runCatching { screen.scrollTo(R.string.contact_show_full_history) }.isSuccess }
        screen.tap(R.string.contact_show_full_history); screen.settle()
        assertEquals(0f, jump(app.getString(R.string.call_type_missed).let { if (screen.sees(it)) it else app.getString(R.string.call_type_incoming) }))
    }
    @Test fun contacts() { auk.save("Alice", "0612345678"); prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_CONTACTS); screen.open(); screen.waitUntil("it") { screen.sees("Alice") }; assertEquals(0f, jump("Alice")) }
    @Test fun contactsWithFilters() { prefs.setShowHeaderFilters(true); contacts() }
    @Test fun voicemail() { leaveVoicemail("0476000001", System.currentTimeMillis(), 20); prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_VOICEMAIL); screen.open(); screen.waitUntil("it") { screen.sees("04 76 00 00 01") }; assertEquals(0f, jump("04 76 00 00 01")) }
    @Test fun privateContacts() {
        auk.get<IContactsRepository>().run { makeContactPrivate(auk.save("Alice", "0612345678")) }
        screen.openSettings(SettingsPage.PrivateContacts); screen.waitUntil("it") { screen.sees("Alice") }; assertEquals(0f, jump("Alice"))
    }
}
