package auk.dialer.vroot.view.screen.settings

import android.Manifest
import android.accounts.Account
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.CallLog.Calls
import auk.dialer.vroot.GITHUB_URL
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.RecordingLocation
import auk.dialer.vroot.controller.RecordingStorage
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeFolderProvider
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addAccounts
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
import java.io.File
import auk.dialer.vroot.view.screen.CallButton
import auk.dialer.vroot.view.screen.getCallButtonOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

/** The pages of the settings with a few rows each. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class OtherSettingsTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager
    private lateinit var contacts: IContactsRepository

    @Before
    fun setUp() {
        auk.setUpPhone()
        prefs = auk.get()
        contacts = auk.get()
    }

    private fun file(name: String) = File(app.cacheDir, name).apply { createNewFile() }
    /** Taps [label], and hands the page Android opens for it [file]. */
    private fun pick(label: Int, file: File): Intent {
        screen.sent()
        screen.tap(label)
        val request = screen.sent().single()
        screen.answer(request, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
        return request
    }

    // Backup

    @Test
    fun contactsAreSavedInAFileAndTakenFromIt() {
        auk.save("Alice Durand", "0612345678")
        val file = file("contacts.vcf")
        screen.openSettings(SettingsPage.Backup)
        assertEquals("contacts_backup.vcf", pick(R.string.settings_backup_export_contacts, file).getStringExtra(Intent.EXTRA_TITLE))
        screen.waitUntil("the file") { "Durand" in file.readText() }
        screen.waitUntil("the page says so") { screen.sees(R.string.backup_contacts_export_success) }
        contacts.deleteContact(contacts.getContacts().single().id)
        pick(R.string.settings_backup_import_contacts, file)
        screen.waitUntil("she is back") { contacts.getContacts().map { it.name to it.phoneNumbers } == listOf("Alice Durand" to listOf("0612345678")) }
    }

    @Test
    fun theHistoryIsSavedInAFileAndTakenFromIt() {
        logCall("0476000001", 1_700_000_000_000, Calls.MISSED_TYPE)
        val file = file("calls.json")
        screen.openSettings(SettingsPage.Backup)
        assertEquals("call_logs_backup.json", pick(R.string.settings_backup_export_logs, file).getStringExtra(Intent.EXTRA_TITLE))
        screen.waitUntil("the file") { "0476000001" in file.readText() }
        app.contentResolver.delete(Calls.CONTENT_URI, null, null)
        pick(R.string.settings_backup_import_logs, file)
        screen.waitUntil("it is back") {
            auk.calls.rows("SELECT number, date, type FROM calls") == listOf(listOf("0476000001", "1700000000000", "${Calls.MISSED_TYPE}"))
        }
    }

    @Test
    fun numbersAreWrittenAllAlikeOnceConfirmed() {
        auk.save("Alice Durand", "06 12 34 56 78")
        screen.openSettings(SettingsPage.Backup)
        screen.tap(R.string.settings_manage_standardize_numbers)
        screen.tap(R.string.action_cancel)
        screen.settle()
        assertEquals(listOf("06 12 34 56 78"), contacts.getContacts().single().phoneNumbers)
        screen.tap(R.string.settings_manage_standardize_numbers)
        screen.tap(R.string.action_confirm)
        screen.waitUntil("the spaces are gone") { contacts.getContacts().single().phoneNumbers == listOf("0612345678") }
    }

    // Whose contacts are shown

    @Test
    fun theContactsOfAnAccountCanBeLeftOut() {
        addAccounts(Account("alice@example.org", "com.google"))
        auk.save(Contact(id = "", name = "Alice", phoneNumbers = listOf("0612345678"), accountName = "alice@example.org", accountType = "com.google"))
        auk.save("Bob", "0476000001")
        prefs.setInt(PreferenceManager.KEY_DEFAULT_BOTTOM_NAV, PreferenceManager.TAB_CONTACTS)
        screen.openSettings(SettingsPage.Visibility)
        val account = screen.texts().first { "alice@example.org" in it }
        assertTrue(screen.isOn(account))
        assertTrue(screen.isOn(R.string.label_local_memory))
        screen.tap(account)
        assertFalse(screen.isOn(account))
        assertTrue("the other stays", screen.isOn(R.string.label_local_memory))
        while (!screen.sees(R.string.nav_contacts)) screen.back()
        screen.waitUntil("Bob alone") { screen.sees("Bob") && !screen.sees("Alice") }
        screen.openSettings(SettingsPage.Visibility)
        assertFalse("found as it was left", screen.isOn(account))
        screen.tap(R.string.settings_visibility_reset_all)
        assertTrue(screen.isOn(account))
        while (!screen.sees(R.string.nav_contacts)) screen.back()
        screen.waitUntil("both") { screen.sees("Bob") && screen.sees("Alice") }
    }

    // The buttons of a call

    @Test
    fun theButtonsOfACallAreCarriedToAnotherPlace() {
        screen.openSettings(SettingsPage.CallButtons)
        val first = CallButton.entries.toList()
        assertEquals(first, prefs.getCallButtonOrder())
        screen.carry(screen.placeOf(R.string.action_add_call), screen.placeOf(R.string.action_keypad))
        assertEquals(
            listOf(CallButton.MessageOrRecord, CallButton.Hold, CallButton.Mute, CallButton.Keypad, CallButton.AddCall, CallButton.Audio), prefs.getCallButtonOrder()
        )
        screen.tap(R.string.settings_bottom_nav_reset)
        assertEquals(first, prefs.getCallButtonOrder())
        screen.perform(app.getString(R.string.settings_call_buttons_move_later))
        assertEquals(listOf(first[1], first[0]) + first.drop(2), prefs.getCallButtonOrder())
        screen.perform(app.getString(R.string.settings_call_buttons_move_earlier))
        assertEquals(first, prefs.getCallButtonOrder())
    }

    // Recording calls

    @Test
    fun recordingAsksForTheMicrophoneAndTakesTheAutomaticOneOffWithIt() {
        shadowApp.denyPermissions(Manifest.permission.RECORD_AUDIO)
        screen.openSettings(SettingsPage.Recording)
        val auto = app.getString(R.string.settings_call_recording_auto)
        assertFalse(screen.sees(auto))
        screen.tap(R.string.settings_call_recording)
        assertTrue(Manifest.permission.RECORD_AUDIO in shadowOf(screen.activity).lastRequestedPermission.requestedPermissions)
        shadowApp.grantPermissions(Manifest.permission.RECORD_AUDIO)
        screen.answerPermissions(granted = true)
        screen.tap(auto)
        assertTrue(prefs.getBoolean(PreferenceManager.KEY_CALL_RECORDING_AUTO, false))
        screen.tap(R.string.settings_call_recording)
        assertFalse(prefs.getBoolean(PreferenceManager.KEY_CALL_RECORDING, true))
        assertFalse(prefs.getBoolean(PreferenceManager.KEY_CALL_RECORDING_AUTO, true))
        assertFalse(screen.sees(auto))
    }

    @Test
    fun recordingsAreKeptWhereChosen() {
        screen.openSettings(SettingsPage.Recording)
        val place = R.string.settings_call_recording_location
        screen.tap(place)
        screen.tap(R.string.settings_call_recording_location_private)
        assertTrue(screen.sees(R.string.settings_call_recording_location_private_supporting))
        val private = prefs.getInt(PreferenceManager.KEY_RECORDING_LOCATION, -1)
        screen.tap(place)
        screen.sent()
        screen.tap(R.string.settings_call_recording_location_custom)
        val request = screen.sent().single()
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, request.action)
        screen.answer(request, Activity.RESULT_CANCELED)
        assertEquals("no folder picked, it stays", private, prefs.getInt(PreferenceManager.KEY_RECORDING_LOCATION, -1))
        val folder = FakeFolderProvider.install().address
        screen.tap(place)
        screen.tap(R.string.settings_call_recording_location_custom)
        screen.answer(screen.sent().single(), Activity.RESULT_OK, Intent().setData(folder))
        assertEquals(folder, RecordingStorage.customFolder(app, prefs))
        assertEquals(RecordingLocation.Custom, RecordingStorage.location(prefs))
    }

    @Test
    fun recordingLeadsToShizukuAndToTheRecordings() {
        prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING, true)
        screen.openSettings(SettingsPage.Recording)
        assertTrue(screen.sees(R.string.settings_call_recording_shizuku_unavailable))
        screen.sent()
        screen.tap(R.string.settings_call_recording_shizuku)
        assertEquals("where to get it", "shizuku.rikka.app", screen.sent().single().data!!.host)
        screen.tap(R.string.call_recordings_title)
        screen.waitUntil("the recordings") { screen.sees(R.string.call_recordings_empty) }
        screen.back()
        assertTrue(screen.sees(R.string.settings_call_recording_shizuku))
    }

    @Test
    fun recordingOfItsOwnAsksForTheMicrophone() {
        prefs.setBoolean(PreferenceManager.KEY_CALL_RECORDING, true)
        shadowApp.denyPermissions(Manifest.permission.RECORD_AUDIO)
        screen.openSettings(SettingsPage.Recording)
        screen.tap(R.string.settings_call_recording_auto)
        assertTrue(Manifest.permission.RECORD_AUDIO in shadowOf(screen.activity).lastRequestedPermission.requestedPermissions)
    }

    @Test
    fun theRecordingsOfAnEarlierInstallNeedLeave() {
        screen.openSettings(SettingsPage.Recording)
        screen.tap(R.string.settings_call_recording_previous)
        assertEquals(listOf(RecordingStorage.sharedAccessPermission), shadowOf(screen.activity).lastRequestedPermission.requestedPermissions.toList())
        shadowApp.grantPermissions(RecordingStorage.sharedAccessPermission)
        screen.answerPermissions(granted = true)
        assertFalse(screen.sees(R.string.settings_call_recording_previous))
    }

    @Test
    fun aFolderNoLongerThereIsSaid() {
        prefs.setInt(PreferenceManager.KEY_RECORDING_LOCATION, RecordingLocation.Custom.value)
        screen.openSettings(SettingsPage.Recording)
        assertTrue(screen.sees(R.string.settings_call_recording_location_custom_missing))
    }

    // About

    @Test
    fun theAppsPagesAreOpenedInABrowser() {
        screen.openSettings(SettingsPage.About)
        screen.sent()
        for ((label, address) in listOf(R.string.about_source_code to GITHUB_URL, R.string.about_check_updates to "$GITHUB_URL/releases")) {
            screen.tap(label)
            val opened = screen.sent().single()
            assertEquals(address, opened.dataString ?: opened.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.dataString)
        }
    }
}
