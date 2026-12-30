package auk.dialer.vroot.controller.util

import android.Manifest
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import auk.dialer.vroot.modal.data.Contact
import auk.dialer.vroot.modal.`interface`.IContactsRepository
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.isOf
import auk.dialer.vroot.testing.picture
import auk.dialer.vroot.testing.read
import auk.dialer.vroot.testing.shadowApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class CallBackgroundStoreTest {
    @get:Rule
    val auk = AppRule()

    private lateinit var prefs: PreferenceManager
    private val store = CallBackgroundStore
    private val files get() = File(app.createDeviceProtectedStorageContext().filesDir, "call_backgrounds").listFiles().orEmpty().toList()

    @Before
    fun setUp() {
        prefs = PreferenceManager(app)
        grant(Manifest.permission.READ_CONTACTS)
    }

    private fun save(contactId: String?, vararg numbers: String, color: Int = Color.RED) =
        runBlocking { store.save(app, contactId, numbers.toList(), picture(color)) }

    private fun resolve(number: String?, contactId: String? = null) = runBlocking { store.resolveResult(app, number, contactId) }

    private fun addContact(name: String, vararg numbers: String): String {
        val contacts = auk.get<IContactsRepository>()
        contacts.saveContact(Contact(id = "", name = name, phoneNumbers = numbers.toList()))
        return contacts.getContacts().single { it.name == name }.id
    }

    private fun colorOf(uri: String?) = read(Uri.parse(uri)).let { picture -> listOf(Color.RED, Color.BLUE, Color.GREEN).single(picture::isOf) }

    @Test
    fun theKeyOfANumberIsItsLastNineDigits() {
        assertEquals("612345678", store.numberKey("+33 6 12 34 56 78"))
        assertEquals("612345678", store.numberKey("0612345678"))
        assertEquals("123456789", store.numberKey("123456789"))
        assertEquals("3179", store.numberKey("3179"))
        for (none in listOf(null, "", "  ", "abc-".filter { it == '-' })) assertNull(store.numberKey(none))
        assertEquals(listOf("612345678", "3179"), store.numberKeys(listOf("0612345678", "", "+33612345678", "3179")))
    }

    @Test
    fun aPictureIsCopiedForTheContactAndEachOfItsNumbers() {
        assertTrue(save("7", "0612345678", "0476000001"))
        assertEquals(1, files.size)
        val shown = store.peek(app, "7", emptyList())
        assertEquals(Color.RED, colorOf(shown))
        assertEquals(shown, store.peek(app, null, listOf("+33612345678")))
        assertEquals(shown, store.peek(app, "x", listOf("0476000001")))
        assertEquals(files.single().path, store.peekStored(app, "7", emptyList()))
        assertEquals(shown, runBlocking { store.peekAsync(app, "7", emptyList()) })
        assertNull(store.peek(app, "8", listOf("0611111111")))
        assertNull(runBlocking { store.peekAsync(app, "8", emptyList()) })
    }

    @Test
    fun aPictureNeedsSomeoneToBelongTo() {
        assertFalse(save(null))
        assertFalse(save(" ", ""))
        assertTrue(files.isEmpty())
        assertTrue(save(null, "0612345678"))
    }

    @Test
    fun aNewPictureReplacesTheOldFile() {
        save("7", "0612345678")
        save("7", "0612345678", color = Color.BLUE)
        assertEquals(1, files.size)
        assertEquals(Color.BLUE, colorOf(store.peek(app, "7", emptyList())))
    }

    @Test
    fun whatCannotBeReadIsNotSaved() {
        assertFalse(runBlocking { store.save(app, "7", emptyList(), Uri.parse("file:///nowhere.png")) })
        assertNull(store.peek(app, "7", emptyList()))
    }

    // During a call

    @Test
    fun aCallShowsThePictureOfItsNumber() {
        save(null, "0612345678")
        assertEquals(Color.RED, colorOf(resolve("+33612345678").uri))
        assertEquals(store.peek(app, null, listOf("0612345678")), runBlocking { store.resolve(app, "0612345678", null) })
        assertEquals(CallBackgroundStore.BackgroundResult(null, false), resolve("0700000000"))
    }

    @Test
    fun aCallFromAnyNumberOfAContactShowsItsPicture() {
        val id = addContact("Alice", "0612345678", "0476000001")
        save(id)
        assertEquals(Color.RED, colorOf(resolve("0476000001").uri))
        assertEquals("then known by the number itself", files.single().path, prefs.getContactBackgroundForNumber("476000001"))
    }

    @Test
    fun aPictureSetOnOneNumberServesTheContactsOthers() {
        val id = addContact("Alice", "0612345678", "0476000001")
        save(null, "0612345678")
        assertEquals(Color.RED, colorOf(resolve("0476000001", id).uri))
        assertEquals(files.single().path, prefs.getContactBackground(id))
    }

    /** An id can be given to another contact after a reset or a sync: its picture must not follow. */
    @Test
    fun thePictureOfAContactWhoDoesNotHaveTheNumberIsNotShown() {
        val alice = addContact("Alice", "0612345678")
        save(alice)
        assertNull(resolve("0700000000", alice).uri)
    }

    @Test
    fun withoutANumberTheContactAloneDecides() {
        save("7")
        assertEquals(Color.RED, colorOf(resolve(null, "7").uri))
        assertNull(resolve(null, "8").uri)
        assertNull(resolve("", null).uri)
    }

    @Test
    fun aNumberWithMoreDigitsFindsThePictureOfItsEnd() {
        prefs.setContactBackgroundForNumber("0612345678", picturePath())
        assertEquals(Color.GREEN, colorOf(resolve("+330612345678").uri))
        assertNull("too short to be sure", resolve("345678").uri)
    }

    private fun picturePath(): String = Uri.parse(picture(Color.GREEN).toString()).path!!

    @Test
    fun withoutAccessToTheContactsTheAnswerMayComeLater() {
        shadowApp.denyPermissions(Manifest.permission.READ_CONTACTS)
        assertEquals(CallBackgroundStore.BackgroundResult(null, true), resolve("0612345678"))
        save(null, "0612345678")
        assertFalse(resolve("0612345678").failed)
    }

    @Test
    fun aMissingFileEndsUpForgotten() {
        save(null, "0612345678")
        files.single().delete()
        repeat(2) { assertNull(resolve("0612345678").uri) }
        assertTrue(prefs.getContactBackgroundEntries().isEmpty())
    }

    @Test
    fun aMissingFileIsNoticedAfterItsFirstLook() {
        val gone = File(app.cacheDir, "gone.png").path
        prefs.setContactBackground("7", gone)
        assertEquals("reading the files would hold up the screen", Uri.fromFile(File(gone)).toString(), store.peek(app, "7", emptyList()))
        auk.waitUntil("the file looked for") { store.peek(app, "7", emptyList()) == null }
    }

    @Test
    fun aPictureKeptByItsAddressInAnOldVersionIsCopied() {
        val old = picture(Color.BLUE).toString()
        prefs.setContactBackground("7", old)
        prefs.setContactBackgroundForNumber("612345678", old)
        assertEquals(old, store.peek(app, "7", emptyList()))
        assertEquals(Color.BLUE, colorOf(resolve("0612345678").uri))
        assertEquals(files.single().path, prefs.getContactBackground("7"))
        assertNotEquals(old, prefs.getContactBackgroundForNumber("612345678"))
    }

    // Changes

    @Test
    fun aPictureTakenOffIsErasedOnceNoOneUsesIt() {
        save("7", "0612345678")
        save("8", color = Color.BLUE)
        runBlocking { store.clear(app, "7", listOf("0612345678")) }
        assertNull(store.peek(app, "7", listOf("0612345678")))
        auk.waitUntil("the file to go") { files.size == 1 }
        assertEquals(Color.BLUE, colorOf(store.peek(app, "8", emptyList())))
    }

    @Test
    fun aPictureFollowsAContactGivenAnotherId() {
        save("7", "0612345678")
        store.carryBlocking(app, "7", "p1", listOf("0612345678", "0476000001"))
        assertNull(prefs.getContactBackground("7"))
        assertEquals(Color.RED, colorOf(store.peek(app, "p1", emptyList())))
        assertEquals(Color.RED, colorOf(store.peek(app, null, listOf("0476000001"))))
        store.carryBlocking(app, "p1", "p1", emptyList())
        assertEquals("the same contact keeps it", Color.RED, colorOf(store.peek(app, "p1", emptyList())))
        store.carryBlocking(app, null, "9", listOf("0799999999"))
        assertNull(store.peek(app, "9", emptyList()))
        save("8", color = Color.BLUE)
        store.carryBlocking(app, "8", "p1", emptyList())
        assertEquals("it takes the place of the other's", Color.BLUE, colorOf(store.peek(app, "p1", emptyList())))
        store.carryBlocking(app, "p1", "9", listOf("0612345678", "0476000001"))
        auk.waitUntil("the picture no one has any more to go") { files.size == 1 }
    }

    @Test
    fun theDefaultPictureStandsForEveryoneElse() {
        assertFalse(store.hasDefault(app))
        assertNull(store.defaultModel(app))
        assertNull(runBlocking { store.defaultModelAsync(app) })
        assertTrue(runBlocking { store.saveDefault(app, picture(Color.GREEN)) })
        assertTrue(store.hasDefault(app))
        assertEquals(Color.GREEN, colorOf(store.defaultModel(app)))
        assertEquals(store.defaultModel(app), runBlocking { store.defaultModelAsync(app) })
        assertFalse(runBlocking { store.saveDefault(app, Uri.parse("file:///nowhere.png")) })
        assertTrue(runBlocking { store.saveDefault(app, picture(Color.BLUE)) })
        assertEquals(Color.BLUE, colorOf(store.defaultModel(app)))
        assertEquals("the old one is erased", 1, files.size)
        store.clearDefault(app)
        assertFalse(store.hasDefault(app))
        auk.waitUntil("the file to go") { files.isEmpty() }
    }

    @Test
    fun picturesOfContactsDeletedElsewhereAreSweptAway() {
        val id = addContact("Alice", "0612345678")
        save(id, "0612345678")
        prefs.setContactBackground("999", files.single().path)
        prefs.setContactBackground("p5", files.single().path)
        resolve("0612345678")
        auk.waitUntil("the sweep") { prefs.getContactBackground("999") == null }
        assertEquals(setOf("contact_background_$id", "contact_background_p5", "contact_background_num_612345678"), prefs.getContactBackgroundEntries().keys)

        fun leaveOne() = prefs.setContactBackground("998", files.single().path)
        leaveOne()
        ShadowSystemClock.advanceBy(14, TimeUnit.MINUTES)
        resolve("0612345678")
        Thread.sleep(300)
        assertNotNull("not at every call", prefs.getContactBackground("998"))
        ShadowSystemClock.advanceBy(2, TimeUnit.MINUTES)
        resolve("0612345678")
        auk.waitUntil("the next sweep") { prefs.getContactBackground("998") == null }
    }

    @Test
    @Config(sdk = [29])
    fun itAllWorksOnAndroid10() {
        save("7", "0612345678")
        assertEquals(Color.RED, colorOf(resolve("0612345678").uri))
    }

    @Test
    fun aHugePictureIsBroughtDownToTheScreen() {
        val metrics = app.resources.displayMetrics
        val screen = maxOf(metrics.widthPixels, metrics.heightPixels)
        runBlocking { store.save(app, "7", emptyList(), picture(Color.RED, 3000, 1500)) }
        read(Uri.parse(store.peek(app, "7", emptyList()))).let { assertEquals(screen to screen / 2, it.width to it.height) }
    }

    @Test
    fun aPictureTakenOnItsSideIsTurnedUpright() {
        fun saved(orientation: Int): Pair<Int, Int> {
            val file = File(app.cacheDir, "side-$orientation.jpg")
            file.outputStream().use { read(picture(Color.RED, 60, 30)).compress(android.graphics.Bitmap.CompressFormat.JPEG, 100, it) }
            ExifInterface(file.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, "$orientation"); saveAttributes() }
            runBlocking { store.save(app, "7", emptyList(), Uri.fromFile(file)) }
            return read(Uri.parse(store.peek(app, "7", emptyList()))).let { it.width to it.height }
        }
        assertEquals(60 to 30, saved(ExifInterface.ORIENTATION_NORMAL))
        assertEquals(30 to 60, saved(ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(60 to 30, saved(ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(30 to 60, saved(ExifInterface.ORIENTATION_ROTATE_270))
        assertEquals(60 to 30, saved(ExifInterface.ORIENTATION_FLIP_HORIZONTAL))
    }
}
