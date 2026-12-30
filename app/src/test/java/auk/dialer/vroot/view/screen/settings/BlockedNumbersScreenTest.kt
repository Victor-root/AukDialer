package auk.dialer.vroot.view.screen.settings

import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.BlockedNumbersManager
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeBlockedNumberProvider
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setUpPhone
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
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class BlockedNumbersScreenTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var phone: FakeBlockedNumberProvider

    @Before
    fun setUp() {
        auk.setUpPhone()
        phone = FakeBlockedNumberProvider.install()
    }

    private fun openPage() = screen.openSettings(SettingsPage.Blocked)
    private fun blocked() = BlockedNumbersManager.getAll(app).map { it.originalNumber }
    private fun confirm(count: Int) = screen.tap(app.getString(R.string.action_block) + " ($count)")
    private fun pick() {
        screen.tap(R.string.blocked_select_or_enter_button)
        screen.waitUntil("the contacts to pick from") { screen.sees(R.string.blocked_select_title) }
    }

    @Test
    fun theyAreListedByTheirNameWhenKnownAndFreedOnceConfirmed() {
        auk.save("Alice Durand", "0612345678")
        phone.block("0612345678")
        phone.block("0476000001")
        openPage()
        screen.waitUntil("both") { screen.sees("Alice Durand") && screen.sees("04 76 00 00 01") }
        screen.tap(R.string.action_unblock)
        assertTrue("${screen.texts()}", screen.tells("06 12 34 56 78"))
        screen.tap(R.string.action_cancel)
        assertEquals(2, blocked().size)
        screen.tap(R.string.action_unblock)
        // The button of the dialog, under its title.
        screen.tap(R.string.action_unblock, 1)
        screen.waitUntil("one is free") { blocked() == listOf("0476000001") }
        screen.waitUntil("the list follows") { !screen.sees("Alice Durand") }
        assertTrue(screen.sees("04 76 00 00 01"))
    }

    @Test
    fun theSearchFindsOneHoweverItIsWritten() {
        phone.block("0612345678")
        phone.block("0476000001")
        openPage()
        fun found(query: String): List<Boolean> {
            screen.type(query)
            return listOf("06 12 34 56 78", "04 76 00 00 01").map(screen::sees)
        }
        screen.tap(R.string.blocked_search_list_placeholder)
        assertEquals(listOf(true, false), found("0612"))
        assertEquals(listOf(false, true), found("04 76"))
        assertEquals(listOf(false, false), found("99"))
        assertTrue(screen.sees(R.string.blocked_list_no_match))
        assertEquals(listOf(true, true), found(""))
    }

    @Test
    fun contactsCanBePickedAndBlocked() {
        auk.save("Alice Durand", "0612345678")
        auk.save("Bob Martin", "0476000001")
        auk.save("Chloé Zola", "0476000002")
        openPage()
        assertTrue(screen.sees(R.string.blocked_list_empty))
        pick()
        assertFalse("nobody is added to be blocked", screen.sees(R.string.contact_create_title))
        listOf("Alice Durand", "Bob Martin", "Chloé Zola", "Alice Durand").forEach(screen::tap)
        assertTrue(screen.sees(app.resources.getQuantityString(R.plurals.selection_count_selected, 2, 2)))
        confirm(2)
        screen.waitUntil("they are blocked") { blocked().toSet() == setOf("0476000001", "0476000002") }
        screen.waitUntil("they are listed") { screen.sees("Bob Martin") && screen.sees("Chloé Zola") }
    }

    @Test
    fun theSelectionCanBeGivenUp() {
        auk.save("Alice Durand", "0612345678")
        openPage()
        pick()
        screen.tap("Alice Durand")
        screen.tap(R.string.action_cancel)
        assertTrue("nothing is selected any more", screen.sees(R.string.blocked_select_title))
        screen.tap("Alice Durand")
        screen.back()
        screen.waitUntil("back on the page") { screen.sees(R.string.blocked_select_or_enter_button) }
        assertEquals(emptyList<String>(), blocked())
    }

    @Test
    fun aNumberNobodyHasCanBeTyped() {
        openPage()
        pick()
        screen.type(R.string.blocked_search_hint, "0899000001")
        screen.tap(app.getString(R.string.contact_selection_use_number, "0899000001"))
        confirm(1)
        screen.waitUntil("it is blocked") { blocked() == listOf("0899000001") }
    }

    @Test
    fun theBoxesDoAsTheirRows() {
        auk.save("Alice Durand", "0612345678")
        auk.save("Bob Martin", "0476000001")
        openPage()
        pick()
        fun tick(label: String) = screen.touchAt(screen.placeOf(label).copy(x = 90f))
        tick("Alice Durand")
        tick("Bob Martin")
        assertTrue(screen.isOn("Alice Durand") && screen.isOn("Bob Martin"))
        tick("Bob Martin")
        assertFalse(screen.isOn("Bob Martin"))
        screen.type(R.string.blocked_search_hint, "0899000001")
        val typed = app.getString(R.string.contact_selection_use_number, "0899000001")
        for (press in listOf<(String) -> Unit>(::tick, { screen.tap(it) })) {
            press(typed)
            assertTrue(screen.isOn(typed))
            press(typed)
            assertFalse(screen.isOn(typed))
        }
        tick(typed)
        confirm(2)
        screen.waitUntil("they are blocked") { blocked().toSet() == setOf("0612345678", "0899000001") }
    }

    @Test
    fun thePickerFindsAndSorts() {
        val contacts = auk.get<IContactsRepository>()
        auk.save("Alice Durand", "0612345678").let { contacts.toggleFavorite(it, true) }
        auk.save("Bob Martin", "0476000001").let(contacts::makeContactPrivate)
        openPage()
        pick()
        fun shown() = listOf("Alice Durand", "Bob Martin").filter(screen::sees)
        assertEquals(listOf("Alice Durand", "Bob Martin"), shown())
        screen.tap(R.string.nav_favorites)
        assertEquals(listOf("Alice Durand"), shown())
        screen.tap(R.string.contact_filter_private)
        assertEquals(listOf("Bob Martin"), shown())
        screen.tap(app.getString(R.string.contact_selection_filter_all, 2))
        screen.type(R.string.blocked_search_hint, "durand")
        assertEquals(listOf("Alice Durand"), shown())
        screen.type("zzz")
        assertTrue(screen.sees(R.string.search_no_results_title))
    }

    @Test
    fun aContactIsBlockedWithAllItsNumbers() {
        auk.save("Alice Durand", "0612345678", "0476000001,,12")
        openPage()
        pick()
        screen.tap("Alice Durand")
        confirm(1)
        screen.waitUntil("blocked, the extension left out") { blocked().toSet() == setOf("0612345678", "0476000001") }
        assertTrue(BlockedNumbersManager.isBlocked(app, "0476000001,,12"))
        BlockedNumbersManager.unblock(app, "0476000001,,12")
        assertEquals(listOf("0612345678"), blocked())
    }

    @Test
    fun anAccentedNameIsUnderItsLetter() {
        auk.save("Émile Zola", "0612345678")
        auk.save("Zoé", "0612345679")
        openPage()
        pick()
        assertTrue(screen.sees("E") && screen.sees("Z"))
        assertFalse(screen.sees("#"))
    }
}
