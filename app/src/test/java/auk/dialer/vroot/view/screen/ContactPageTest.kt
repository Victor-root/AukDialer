package auk.dialer.vroot.view.screen

import auk.dialer.vroot.modal.data.IncomingRule
import android.provider.ContactsContract
import android.content.ContentValues
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.media.RingtoneManager
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Phone
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.BlockedNumbersManager
import auk.dialer.vroot.controller.util.CallBackgroundStore
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.AddressEntry
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.data.ContactEvent
import auk.dialer.vroot.modal.data.EmailEntry
import auk.dialer.vroot.modal.data.PhoneNumberEntry
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeBlockedNumberProvider
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addSim
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.contact
import auk.dialer.vroot.testing.copied
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.openContact
import auk.dialer.vroot.testing.picture
import auk.dialer.vroot.testing.placedCalls
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setAndroidClockToNow
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTelephony
import org.robolectric.shadows.ShadowToast
import java.time.LocalDate

/** The page of a contact: what it tells of them and all that can be done from it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class ContactPageTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private val now = System.currentTimeMillis()

    @Before
    fun setUp() {
        setAndroidClockToNow()
        auk.setUpPhone()
        FakeBlockedNumberProvider.install()
        prefs = auk.get()
    }

    private fun openOn(contact: Contact): String = auk.save(contact).also(screen::openContact)
    private fun openAlice(vararg numbers: String = arrayOf("0612345678")) = openOn(Contact(id = "", name = "Alice Durand", phoneNumbers = numbers.toList()))
    private fun sentIntent(): Intent = screen.sent().single()
    private fun chosen(intent: Intent): Intent = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
    private fun string(id: Int) = app.getString(id)
    private fun isBlocked(number: String) = BlockedNumbersManager.isBlocked(app, number)

    // What it tells

    @Test
    fun allThatIsKnownOfThemIsThere() {
        val years = 34
        openOn(
            Contact(
                id = "", name = "Alice Durand", givenName = "Alice", familyName = "Durand", nickname = "Lili", company = "Acme", notes = "Sonner deux fois",
                phones = listOf(PhoneNumberEntry("0612345678", Phone.TYPE_MOBILE), PhoneNumberEntry("0476000001", Phone.TYPE_CUSTOM, "Chalet")),
                emailEntries = listOf(EmailEntry("alice@example.org", Email.TYPE_WORK)), addressEntries = listOf(AddressEntry("1 rue de l'Exemple")),
                events = listOf(ContactEvent(Event.TYPE_BIRTHDAY, null, LocalDate.now().minusYears(years.toLong()).toString()))
            )
        )
        for (text in listOf("Alice Durand", "Lili", "Acme", "06 12 34 56 78", "Mobile", "04 76 00 00 01", "Chalet", "alice@example.org", "1 rue de l'Exemple", "Sonner deux fois")) {
            screen.scrollTo(text)
        }
        assertTrue("${screen.texts()}", screen.tells(app.resources.getQuantityString(R.plurals.contact_age, years, years)))
    }

    @Test
    fun aSectionWithNothingInItIsLeftOut() {
        openAlice()
        auk.rest()
        assertTrue(screen.holds(R.string.contact_details_info_title))
        for (title in listOf(R.string.contact_details_addresses_title, R.string.contact_details_dates_title, R.string.label_notes, R.string.contact_recent_activity_title, R.string.contact_call_sim)) {
            assertFalse(string(title), screen.holds(title))
        }
    }

    // Numbers

    @Test
    fun aNumberIsCalledByATouch() {
        openAlice("0612345678", "0476000001")
        screen.tap("04 76 00 00 01")
        assertEquals(listOf("tel:0476000001"), placedCalls.map { it.first })
    }

    @Test
    fun theCallButtonAsksWhichNumberUnlessOneIsTheFavorite() {
        openAlice("0612345678", "0476000001")
        screen.tap(R.string.contact_details_call)
        assertEquals("asks first", 0, placedCalls.size)
        screen.tap("06 12 34 56 78")
        assertEquals(listOf("tel:0612345678"), placedCalls.map { it.first })

        screen.hold("04 76 00 00 01")
        screen.tap(R.string.contact_set_as_favorite)
        assertTrue("${screen.texts()}", screen.tells(string(R.string.contact_bullet_favorite)))
        screen.tap(R.string.contact_details_call)
        assertEquals("tel:0476000001", placedCalls.last().first)
    }

    @Test
    fun theFavoriteNumberCanBeUnset() {
        val id = openAlice("0612345678", "0476000001")
        prefs.setFavoriteNumber(id, "0476000001")
        screen.openContact(id)
        screen.hold("04 76 00 00 01")
        screen.tap(R.string.contact_clear_favorite)
        assertFalse(screen.tells(string(R.string.contact_bullet_favorite)))
        assertNull(prefs.getFavoriteNumber(id))
    }

    @Test
    fun theLastNumberUsedIsTold() {
        val id = openAlice("0612345678", "0476000001")
        prefs.setLastUsedNumber(id, "0476000001")
        screen.openContact(id)
        assertEquals(1, screen.texts().count { string(R.string.contact_bullet_recent) in it })
        assertTrue(screen.texts().let { it.indexOfFirst { text -> string(R.string.contact_bullet_recent) in text } > it.indexOf("04 76 00 00 01") })
    }

    @Test
    fun aNumberCanBeCopiedOrBlockedAlone() {
        openAlice("0612345678", "0476000001")
        screen.hold("04 76 00 00 01")
        screen.tap(R.string.contact_copy_to_clipboard)
        assertEquals("0476000001", copied)
        screen.hold("04 76 00 00 01")
        screen.tap(R.string.action_block_number)
        assertEquals(listOf(false, true), listOf("0612345678", "0476000001").map(::isBlocked))
        screen.waitUntil("the menu to know") { screen.hold("04 76 00 00 01"); screen.sees(R.string.action_unblock_number).also { if (!it) screen.back() } }
        screen.tap(R.string.action_unblock_number)
        assertFalse(isBlocked("0476000001"))
    }

    // Messages, e-mails and other apps

    @Test
    fun aMessageGoesToTheOnlyNumber() {
        openAlice()
        screen.tap(R.string.action_message)
        assertEquals("smsto:0612345678", sentIntent().dataString)
    }

    @Test
    fun aMessageOpensTheSmsAppChosenInAndroidWhateverOthersThereAre() {
        ShadowTelephony.ShadowSms.setDefaultSmsPackage("org.example.sms")
        openAlice()
        screen.tap(R.string.action_message)
        assertEquals("org.example.sms", sentIntent().`package`)
        shadowApp.checkActivities(true)
        screen.tap(R.string.action_message)
        assertEquals("it cannot: Android looks for another, then says there is none", app.getString(R.string.no_app_for_it), ShadowToast.getTextOfLatestToast())
        shadowApp.checkActivities(false)
        ShadowTelephony.ShadowSms.setDefaultSmsPackage(null)
    }

    @Test
    fun aMessageAsksWhichNumberUnlessOneIsTheFavorite() {
        val id = openAlice("0612345678", "0476000001")
        screen.tap(R.string.action_message)
        assertEquals(emptyList<Intent>(), screen.sent())
        assertTrue(screen.sees(R.string.select_number_title))
        screen.tap("04 76 00 00 01")
        assertEquals("smsto:0476000001", sentIntent().dataString)
        prefs.setFavoriteNumber(id, "0612345678")
        screen.tap(R.string.action_message)
        assertEquals("smsto:0612345678", sentIntent().dataString)
    }

    @Test
    fun anEmailAsksWhichAddressUnlessOneIsTheDefault() {
        val id = openOn(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678"), emails = listOf("a@example.org", "b@example.org")))
        screen.tap(R.string.label_email)
        assertTrue(screen.sees(R.string.select_email_title))
        screen.tap("b@example.org")
        assertEquals("mailto:b@example.org", sentIntent().dataString)

        screen.hold("a@example.org")
        screen.tap(R.string.contact_set_as_default)
        assertEquals("a@example.org", prefs.getFavoriteEmail(id))
        screen.tap(R.string.label_email)
        assertEquals("mailto:a@example.org", sentIntent().dataString)

        screen.hold("a@example.org")
        screen.tap(R.string.contact_clear_default)
        assertNull(prefs.getFavoriteEmail(id))
        screen.hold("b@example.org")
        screen.tap(R.string.contact_copy_to_clipboard)
        assertEquals("b@example.org", copied)
        screen.tap("b@example.org")
        assertEquals("mailto:b@example.org", sentIntent().dataString)
    }

    @Test
    fun theOtherAppsGetTheNumberTheyKnow() {
        openAlice()
        for ((app, link) in mapOf(R.string.brand_whatsapp to "https://api.whatsapp.com/send?phone=33612345678", R.string.brand_telegram to "https://t.me/+33612345678", R.string.brand_signal to "https://signal.me/#p/+33612345678")) {
            screen.tap(app)
            assertEquals(link, sentIntent().dataString)
        }
    }

    @Test
    fun anotherAppAsksWhichNumberOfSeveral() {
        openAlice("0612345678", "0698765432")
        screen.tap(R.string.brand_signal)
        assertEquals(emptyList<Intent>(), screen.sent())
        screen.tap("06 98 76 54 32")
        assertEquals("https://signal.me/#p/+33698765432", sentIntent().dataString)
    }

    private fun installApp(packageName: String) {
        val main = android.content.ComponentName(packageName, "$packageName.Main")
        val packages = shadowOf(app.packageManager)
        packages.installPackage(android.content.pm.PackageInfo().apply { this.packageName = packageName })
        packages.addActivityIfNotPresent(main)
        packages.addIntentFilterForActivity(main, android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    @Test
    fun aVideoCallIsOfferedToTheAppsThere() {
        openAlice()
        screen.tap(R.string.contact_details_video)
        val request = sentIntent()
        assertEquals("without any, Android's own list", Intent.ACTION_CHOOSER, request.action)
        assertEquals("tel:0612345678", chosen(request).dataString)

        installApp("com.whatsapp")
        screen.tap(R.string.contact_details_video)
        assertTrue(screen.sees(R.string.video_call_system))
        assertFalse("not there", screen.sees(R.string.brand_zoom))
        screen.tap(R.string.brand_whatsapp)
        assertEquals("https://api.whatsapp.com/send?phone=33612345678", sentIntent().dataString)
        for ((name, packageName, address) in listOf(
            Triple(R.string.brand_signal, "org.thoughtcrime.securesms", "https://signal.me/#p/+33612345678"),
            Triple(R.string.brand_telegram, "org.telegram.messenger", "https://t.me/+33612345678"),
            Triple(R.string.brand_google_meet, "com.google.android.apps.meetings", "https://meet.google.com/"),
            Triple(R.string.brand_zoom, "us.zoom.videomeetings", "tel:0612345678")
        )) {
            installApp(packageName)
            screen.tap(R.string.contact_details_video)
            screen.tap(name)
            assertEquals(address, sentIntent().dataString)
        }
        screen.tap(R.string.contact_details_video)
        screen.tap(R.string.video_call_system)
        assertEquals("tel:0612345678", chosen(sentIntent()).dataString)
    }

    @Test
    fun whatNoAppOnThePhoneOpensIsSaidTo() {
        openOn(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678"), emails = listOf("a@example.org"), addressEntries = listOf(AddressEntry("1 rue de l'Exemple"))))
        shadowApp.checkActivities(true)
        for (place in listOf(app.getString(R.string.action_message), "a@example.org", "1 rue de l'Exemple", app.getString(R.string.brand_whatsapp))) {
            ShadowToast.reset()
            screen.tap(place)
            assertEquals(place, app.getString(R.string.no_app_for_it), ShadowToast.getTextOfLatestToast())
        }
        assertTrue("its page stays open", screen.sees("Alice"))
    }

    @Test
    fun anAddressOpensOnTheMapAndTheRestIsCopied() {
        openOn(
            Contact(
                id = "", name = "Alice", phoneNumbers = listOf("0612345678"), addressEntries = listOf(AddressEntry("1 rue de l'Exemple")), notes = "Sonner deux fois",
                events = listOf(ContactEvent(Event.TYPE_ANNIVERSARY, null, "2015-06-20"))
            )
        )
        screen.tap("1 rue de l'Exemple")
        assertEquals("geo:0,0?q=1%20rue%20de%20l'Exemple", sentIntent().dataString)
        screen.tap("20 juin 2015")
        assertEquals("20 juin 2015", copied)
        screen.tap("Sonner deux fois")
        screen.tap(R.string.contact_copy_to_clipboard)
        assertEquals("Sonner deux fois", copied)
    }

    @Test
    fun theContactIsSharedAsText() {
        openAlice()
        screen.tap(R.string.contact_share)
        val shared = chosen(sentIntent())
        assertEquals(app.getString(R.string.contact_share_text, "Alice Durand", "0612345678"), shared.getStringExtra(Intent.EXTRA_TEXT))
    }

    /** What a phone that scans the screen reads. */
    private fun scanned(): String {
        var read = ""
        screen.waitUntil("a code that reads") {
            val picture = screen.picture()
            val pixels = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
            runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(picture.width, picture.height, pixels)))).text }.onSuccess { read = it }.isSuccess
        }
        return read
    }

    @Test
    fun theCodeShownIsReadBackByAnotherPhone() {
        openOn(Contact(id = "", name = "Alice Durand", phoneNumbers = listOf("0612345678"), emails = listOf("a@example.org")))
        screen.tap(R.string.contact_qr_code)
        val read = scanned()
        assertTrue(read, "FN:Alice Durand" in read && "0612345678" in read && "a@example.org" in read)
        screen.tap(R.string.action_close)
        assertTrue(screen.sees(R.string.contact_share))
    }

    @Test
    fun onAScreenshotTheCodeGivesNothingAway() {
        prefs.setBoolean(PreferenceManager.KEY_SCREENSHOT_MODE, true)
        openOn(Contact(id = "", name = "Alice Durand", phoneNumbers = listOf("0612345678"), emails = listOf("a@example.org")))
        screen.tap(R.string.contact_qr_code)
        val read = scanned()
        assertTrue(read, "FN:" in read)
        for (secret in listOf("Alice", "Durand", "12345678", "a@example.org")) assertFalse("$secret in $read", secret in read)
    }

    // Changing them

    @Test
    fun theStarMakesAFavorite() {
        val id = openAlice()
        screen.tap(R.string.content_desc_favorite)
        screen.waitUntil("a favorite") { auk.contact(id)!!.isFavorite }
        screen.tap(R.string.content_desc_favorite)
        screen.waitUntil("one no more") { !auk.contact(id)!!.isFavorite }
    }

    @Test
    fun theyCanBeEditedAndThePageFollows() {
        openAlice()
        screen.tap(R.string.action_edit)
        screen.waitUntil("the form") { screen.sees(R.string.contact_edit_first_name) }
        screen.type(R.string.contact_edit_company, "Acme")
        screen.tap(R.string.action_save)
        screen.waitUntil("the page with the change") { screen.sees("Acme") && screen.sees(R.string.contact_details_call) }
    }

    @Test
    fun theyAreDeletedOnceConfirmed() {
        val id = openAlice()
        screen.tap(R.string.action_delete)
        screen.tap(R.string.action_cancel)
        assertEquals("Alice Durand", auk.contact(id)?.name)
        screen.tap(R.string.action_delete)
        screen.tap(R.string.action_delete)
        screen.waitUntil("she is gone") { auk.get<IContactsRepository>().getContacts().isEmpty() }
        assertFalse(screen.sees(R.string.contact_details_call))
    }

    @Test
    fun deletedElsewhereTheirPageCloses() {
        val id = openAlice()
        screen.leave()
        auk.get<IContactsRepository>().deleteContact(id)
        screen.comeBack()
        screen.waitUntil("the page closes") { !screen.sees(R.string.contact_details_call) }
    }

    @Test
    fun theyCanBeMadePrivateAndBack() {
        openAlice()
        screen.tap(R.string.private_contacts_make_private_action)
        screen.waitUntil("private") { auk.get<IContactsRepository>().getContacts().single().isPrivate }
        assertFalse("the page closes", screen.sees(R.string.contact_details_call))
        assertEquals(emptyList<List<String?>>(), auk.contacts.rows("SELECT _id FROM raw_contacts WHERE deleted = 0"))

        screen.tap(R.string.nav_contacts)
        screen.tap("Alice Durand")
        screen.tap(R.string.contact_move_to_public_storage)
        screen.waitUntil("public again") { !auk.get<IContactsRepository>().getContacts().single().isPrivate }
    }

    @Test
    fun allTheirNumbersAreBlockedAtOnce() {
        openAlice("0612345678", "0476000001")
        screen.tap(R.string.contact_block)
        assertTrue(isBlocked("0612345678") && isBlocked("0476000001"))
        screen.waitUntil("the row to turn") { screen.sees(R.string.contact_unblock) }
        screen.tap(R.string.contact_unblock)
        assertFalse(isBlocked("0612345678") || isBlocked("0476000001"))
    }

    // Their calls

    @Test
    fun theirRingtoneIsPickedAmongThePhones() {
        val id = openAlice()
        fun pick(uri: Uri?): Intent {
            screen.tap(R.string.contact_custom_ringtone)
            val request = sentIntent()
            screen.answer(request, Activity.RESULT_OK, Intent().putExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, uri))
            return request
        }
        assertTrue(screen.sees(R.string.ringtone_default))
        val existing = pick(Uri.parse("content://media/internal/audio/media/12"))
        assertTrue("the one in use comes first", RingtoneManager.isDefault(existing.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri::class.java)))
        screen.waitUntil("the ringtone") { auk.contact(id)!!.customRingtone == "content://media/internal/audio/media/12" }
        val next = pick(null)
        assertEquals("content://media/internal/audio/media/12", next.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri::class.java).toString())
        screen.waitUntil("silence") { auk.contact(id)!!.customRingtone == "" }
        assertTrue(screen.sees(R.string.ringtone_none))
        pick(android.provider.Settings.System.DEFAULT_RINGTONE_URI)
        screen.waitUntil("the phone's own") { auk.contact(id)!!.customRingtone == null }
        assertTrue(screen.sees(R.string.ringtone_default))
        screen.tap(R.string.contact_custom_ringtone)
        screen.answer(sentIntent(), Activity.RESULT_CANCELED)
        assertTrue("leaving the list changes nothing", screen.sees(R.string.ringtone_default))
    }

    @Test
    fun theirCallBackgroundIsPickedChangedThenRemoved() {
        val id = openAlice()
        fun current() = CallBackgroundStore.peek(app, id, listOf("0612345678"))
        assertTrue(screen.holds(R.string.contact_call_background_none))
        screen.tap(R.string.contact_call_background)
        screen.answer(sentIntent(), Activity.RESULT_OK, Intent().setData(picture(Color.RED)))
        screen.waitUntil("the picture is kept") { screen.sees(R.string.contact_call_background_set) }
        val first = current()

        screen.tap(R.string.contact_call_background)
        screen.tap(R.string.contact_call_background_change)
        screen.answer(sentIntent(), Activity.RESULT_OK, Intent().setData(picture(Color.BLUE)))
        screen.waitUntil("the other one") { current() != null && current() != first }

        screen.tap(R.string.contact_call_background)
        screen.tap(R.string.contact_call_background_remove)
        screen.waitUntil("none") { screen.sees(R.string.contact_call_background_none) }
        assertNull(current())
    }

    @Test
    fun aPictureThatCannotBeReadIsSaid() {
        openAlice()
        screen.tap(R.string.contact_call_background)
        screen.answer(sentIntent(), Activity.RESULT_OK, Intent().setData(Uri.parse("content://nowhere/1")))
        screen.waitUntil("it says so") { screen.sees(R.string.contact_call_background_error) }
        screen.scrollTo(R.string.contact_call_background_none)
    }

    @Test
    fun theirSimIsChosenAmongTwo() {
        addSim("sim1", "Perso")
        addSim("sim2", "Travail")
        val id = openAlice()
        screen.tap(R.string.contact_call_sim)
        assertTrue(screen.sees(R.string.sim_ask_every_time))
        screen.tap("Travail")
        assertEquals("sim2", prefs.getContactSim(id))
        screen.tap("06 12 34 56 78")
        assertEquals(listOf("tel:0612345678" to "sim2"), placedCalls)
        screen.tap(R.string.contact_call_sim)
        screen.tap(R.string.settings_call_default_sim)
        assertNull(prefs.getContactSim(id))
    }

    @Test
    fun whatBecomesOfTheirCallsIsChosen() {
        val id = openAlice()
        val repository = auk.get<IContactsRepository>()
        screen.tap(R.string.contact_incoming)
        screen.tap(R.string.contact_incoming_hang_up)
        assertTrue("${screen.texts()}", screen.holds(R.string.contact_incoming_hang_up))
        assertEquals(IncomingRule.HangUp, repository.getIncomingRule(id))
        screen.tap(R.string.contact_incoming)
        screen.tap(R.string.contact_incoming_ring)
        assertFalse(prefs.hasIncomingRules())
    }

    @Test
    fun aContactAnotherAppSendsToVoicemailIsShownSoAndCanRingAgain() {
        val id = auk.save("Alice Durand", "0612345678")
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id)
        app.contentResolver.update(uri, ContentValues().apply { put(ContactsContract.Contacts.SEND_TO_VOICEMAIL, 1) }, null, null)
        screen.openContact(id)
        assertTrue("${screen.texts()}", screen.holds(R.string.contact_incoming_voicemail))
        screen.tap(R.string.contact_incoming)
        screen.tap(R.string.contact_incoming_ring)
        assertEquals(IncomingRule.Ring, auk.get<IContactsRepository>().getIncomingRule(id))
    }

    @Test
    fun theirLastThreeCallsAreThereAndTheRestAStepAway() {
        for (i in 1..5) logCall("0612345678", now - i * 60_000L, if (i == 5) Calls.OUTGOING_TYPE else Calls.INCOMING_TYPE, duration = 60L * i)
        logCall("0476000001", now)
        openAlice()
        screen.waitUntil("the calls") { screen.holds(R.string.contact_show_full_history) }
        screen.tap(R.string.contact_show_full_history)
        screen.waitUntil("their whole history") { screen.sees(app.getString(R.string.call_history_with_contact, "Alice Durand")) }
    }

    @Test
    fun threeCallsAreShownWithoutMore() {
        for (i in 1..3) logCall("0612345678", now - i * 60_000L)
        openAlice()
        screen.waitUntil("the calls") { screen.holds(R.string.contact_recent_activity_title) }
        assertFalse(screen.holds(R.string.contact_show_full_history))
    }
}
