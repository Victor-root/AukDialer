package auk.dialer.vroot.controller.util

import android.accounts.Account
import android.provider.CallLog.Calls
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import auk.dialer.vroot.testing.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class PeopleShownTest {
    private val google = Account("alice@example.org", "com.google")
    private val mask = PrivacyMask(enabled = true, contactPattern = "Contact %d")

    @Test
    fun screenshotModeOffShowsEverything() {
        val off = PrivacyMask.Off
        assertEquals("Alice Durand", off.name("Alice Durand"))
        assertEquals("Durand, Alice", off.name("Alice Durand", shown = "Durand, Alice"))
        assertEquals("06 12 34 56 78", off.number("0612345678"))
        assertEquals("Acme 42", off.text("Acme 42"))
        assertEquals("content://photo", off.photo("content://photo"))
    }

    @Test
    fun screenshotModeGivesEachPersonOneName() {
        val alice = mask.name("Masked Alice")
        val bob = mask.name("Masked Bob")
        assertEquals(true, Regex("Contact \\d+").matches(alice))
        assertNotEquals(alice, bob)
        assertEquals("the same on another screen", alice, PrivacyMask(true, "Contact %d").name("Masked Alice", shown = "Alice, Masked"))
        assertEquals("a name already masked stays", alice, mask.name(alice))
        assertEquals("", mask.name(""))
    }

    @Test
    fun screenshotModeKeepsOnlyTheEndsOfANumber() {
        assertEquals("•• •• •• •• 78", mask.number("0612345678"))
        assertEquals("+49 •••• •••••78", mask.number("+4915112345678"))
        assertEquals("a number shown for a name", "•• •• •• •• 78", mask.name("06 12 34 56 78"))
        assertEquals("••31", mask.number("3131"))
        assertEquals("12", mask.number("12"))
    }

    @Test
    fun screenshotModeTurnsAnyOtherTextToDots() {
        assertEquals("•••••@•••••••.•••", mask.text("alice@example.org"))
        assertEquals("• ••• •• •'•••••••", mask.text("1 rue de l'Exemple"))
        assertNull(mask.photo("content://photo"))
    }

    @Test
    fun screenshotModeFollowsTheSettings() {
        val prefs = PreferenceManager(app)
        assertEquals("Alice", PrivacyMask.of(app, prefs).name("Alice"))
        prefs.setBoolean(PreferenceManager.KEY_SCREENSHOT_MODE, true)
        assertEquals(true, PrivacyMask.of(app, prefs).name("Alice").startsWith("Contact "))
    }

    @Test
    fun aCallerWhoWithheldTheirNumberIsNamedForWhatTheyAre() {
        assertEquals("Numéro masqué", hiddenCallerLabel(app, "", Calls.PRESENTATION_RESTRICTED))
        assertEquals("Numéro masqué", hiddenCallerLabel(app, "-2", Calls.PRESENTATION_ALLOWED))
        assertEquals("Cabine téléphonique", hiddenCallerLabel(app, null, Calls.PRESENTATION_PAYPHONE))
        assertEquals("Cabine téléphonique", hiddenCallerLabel(app, "-3", Calls.PRESENTATION_ALLOWED))
        for (number in listOf(null, "", " ", "-1")) assertEquals("$number", "Numéro inconnu", hiddenCallerLabel(app, number, Calls.PRESENTATION_ALLOWED))
        assertEquals("Numéro inconnu", hiddenCallerLabel(app, "0612345678", Calls.PRESENTATION_UNKNOWN))
        assertNull(hiddenCallerLabel(app, "0612345678", Calls.PRESENTATION_ALLOWED))
    }

    @Test
    fun anAccountIsCalledByWhatPeopleKnowItAs() {
        fun name(type: String) = ContactUtils.getFriendlyAccountName(app, Account("compte", type))
        assertEquals("alice@example.org", ContactUtils.getFriendlyAccountName(app, google))
        assertEquals("WhatsApp", name("com.whatsapp"))
        assertEquals("Telegram", name("org.Telegram.messenger"))
        assertEquals("Compte Mi", name("com.xiaomi"))
        assertEquals("Carte SIM", name("com.android.contacts.SIM"))
        assertEquals("compte", name("org.example"))
    }

    @Test
    fun anAccountsNameIsMaskedInScreenshotMode() {
        assertEquals("•••••@•••••••.•••", ContactUtils.getFriendlyAccountName(app, google, mask))
        assertEquals("••••••", ContactUtils.getFriendlyAccountName(app, Account("compte", "org.example"), mask))
        assertEquals("•••••@•••••••.•••", ContactUtils.getAccountSubtitle(app, google, mask))
    }

    @Test
    fun anAccountsTitleIsItsServiceAndItsSubtitleItsAddress() {
        assertEquals("Google", ContactUtils.getAccountTitle(app, google))
        assertEquals("alice@example.org", ContactUtils.getAccountSubtitle(app, google))
        val other = Account("compte", "org.example")
        assertEquals("compte", ContactUtils.getAccountTitle(app, other))
        assertNull("the title already says it", ContactUtils.getAccountSubtitle(app, other))
    }

    @Test
    fun accountsShowTheirOwnIcon() {
        val icons = listOf(google, Account("a", "vnd.sec.contact.sim"), Account("a", "org.example")).map { ContactUtils.getAccountIcon(it).name }
        assertEquals(listOf("Filled.Email", "Filled.SimCard", "Filled.AccountCircle"), icons)
    }

    @Test
    fun aNameIsWrittenLastNameFirstWhenAsked() {
        assertEquals("Alice Marie Durand", ContactUtils.formatContactName("Alice Marie Durand", 0))
        assertEquals("Durand, Alice Marie", ContactUtils.formatContactName(" Alice  Marie Durand ", 1))
        assertEquals("Alice", ContactUtils.formatContactName("Alice", 1))
    }

    @Test
    fun aStoragePlaceIsToldApartByTypeAndName() {
        assertEquals("com.google|alice@example.org", ContactStorage.of(google))
    }

    @Test
    fun theKindOfADateIsNamedInTheAppsWords() {
        fun label(type: Int, label: String? = null) = ContactTypeLabels.eventTypeLabel(app, type, label)
        assertEquals("Anniversaire", label(Event.TYPE_BIRTHDAY))
        assertEquals("Fête", label(Event.TYPE_CUSTOM, "Fête"))
        assertEquals(4, listOf(label(Event.TYPE_BIRTHDAY), label(Event.TYPE_ANNIVERSARY), label(Event.TYPE_CUSTOM, " "), label(Event.TYPE_OTHER)).distinct().size)
        assertEquals(label(Event.TYPE_CUSTOM, null), label(Event.TYPE_CUSTOM, " "))
    }

    @Test
    fun numbersEmailsAndAddressesCarryTheirKind() {
        assertEquals("Domicile", ContactTypeLabels.phoneTypeLabel(app, Phone.TYPE_HOME, null))
        assertEquals("Chalet", ContactTypeLabels.phoneTypeLabel(app, Phone.TYPE_CUSTOM, "Chalet"))
        assertEquals("Chalet", ContactTypeLabels.emailTypeLabel(app, Email.TYPE_CUSTOM, "Chalet"))
        assertEquals("Chalet", ContactTypeLabels.addressTypeLabel(app, StructuredPostal.TYPE_CUSTOM, "Chalet"))
        assertNotEquals("", ContactTypeLabels.emailTypeLabel(app, Email.TYPE_WORK, null))
        assertNotEquals("", ContactTypeLabels.addressTypeLabel(app, StructuredPostal.TYPE_WORK, null))
    }

    @Test
    fun everyKindOfferedHasItsOwnIcon() {
        fun check(count: Int, options: List<Int>, icon: (Int) -> String) = assertEquals(count, options.map(icon).distinct().size)
        check(5, ContactTypeLabels.phoneTypeOptions) { ContactTypeLabels.phoneTypeIcon(it).name }
        check(3, ContactTypeLabels.emailTypeOptions) { ContactTypeLabels.emailTypeIcon(it).name }
        check(3, ContactTypeLabels.addressTypeOptions) { ContactTypeLabels.addressTypeIcon(it).name }
        check(3, ContactTypeLabels.eventTypeOptions) { ContactTypeLabels.eventTypeIcon(it).name }
    }
}
