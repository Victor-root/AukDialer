package auk.dialer.vroot.view.screen

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.media.ToneGenerator
import android.net.Uri
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.KeyEvent
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.vibrator
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.FakeShizuku
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.addSim
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.copied
import auk.dialer.vroot.testing.lineOf
import auk.dialer.vroot.testing.placedCalls
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
import auk.dialer.vroot.testing.subscription
import auk.dialer.vroot.testing.tieToSim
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
import org.robolectric.shadows.ShadowToneGenerator
import org.robolectric.shadows.ShadowVibrator

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class DialpadScreenTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    private lateinit var prefs: PreferenceManager

    @Before
    fun setUp() {
        auk.setUpPhone()
        prefs = auk.get()
    }

    private fun open() {
        screen.open()
        screen.tap(R.string.content_desc_dialpad)
        assertTrue(screen.sees(R.string.content_desc_backspace))
    }

    /** Dials [keys] one by one on the keypad. */
    private fun dial(keys: String) = keys.forEachIndexed { index, key ->
        // The number typed so far comes first on the screen, and may read as the key.
        screen.tap("$key", if (index == 1 && keys[0] == key) 1 else 0)
    }
    private fun call() = screen.tap(R.string.action_call)
    private fun callsTo() = placedCalls.map { it.first }

    // Dialling

    @Test
    fun theKeysTypeANumberAndTheButtonCallsIt() {
        open()
        dial("0612345678")
        assertTrue(screen.sees("0612345678"))
        call()
        assertEquals(listOf("tel:0612345678"), callsTo())
    }

    @Test
    fun everyKeyTypesItsOwnSign() {
        open()
        dial("147*2580369#")
        assertTrue("${screen.texts()}", screen.sees("147*2580369#"))
    }

    @Test
    fun holdingZeroTypesPlus() {
        open()
        screen.hold("0")
        dial("49")
        assertTrue("${screen.texts()}", screen.sees("+49"))
    }

    @Test
    fun theLastSignCanBeErasedOrTheWholeNumber() {
        open()
        dial("0612")
        screen.tap(R.string.content_desc_backspace)
        assertTrue(screen.sees("061"))
        screen.hold(R.string.content_desc_backspace)
        assertTrue(screen.sees(R.string.dialpad_start_dialing))
        screen.tap(R.string.content_desc_backspace)
        assertTrue("nothing to erase", screen.sees(R.string.dialpad_start_dialing))
    }

    @Test
    fun aKeyboardTypesToo() {
        open()
        for (key in listOf(KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DEL)) screen.key(key)
        assertTrue("${screen.texts()}", screen.sees("06"))
    }

    @Test
    fun anEmptyNumberIsNotCalled() {
        open()
        call()
        assertEquals(emptyList<String>(), callsTo())
    }

    @Test
    fun backErasesFirstThenLeaves() {
        open()
        dial("06")
        screen.back()
        assertTrue(screen.sees(R.string.dialpad_start_dialing))
        screen.back()
        assertTrue(screen.isOn(R.string.nav_recents))
    }

    @Test
    fun openedByAnotherAppOneBackIsEnough() {
        screen.open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:0612345678")))
        assertTrue(screen.sees("0612345678"))
        screen.back()
        assertFalse(screen.sees(R.string.content_desc_backspace))
    }

    @Test
    fun openedByAnotherAppItGoesBackThere() {
        screen.open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:0612345678")))
        shadowOf(screen.activity).setIsTaskRoot(false)
        val shown = screen.activity
        screen.back()
        assertTrue("closed, the other app shows again", shown.isFinishing)
    }

    @Test
    fun openedFromTheAppItStaysInIt() {
        open()
        shadowOf(screen.activity).setIsTaskRoot(false)
        screen.back()
        assertFalse(screen.activity.isFinishing)
    }

    @Test
    fun aKeyTypesWhereTheCursorIs() {
        open()
        dial("0678")
        screen.select("0678", 2, 2)
        screen.tap("1")
        assertTrue("${screen.texts()}", screen.sees("06178"))
        screen.tap(R.string.content_desc_backspace)
        assertTrue("${screen.texts()}", screen.sees("0678"))
        screen.select("0678", 1, 3)
        screen.tap("5")
        assertTrue("${screen.texts()}", screen.sees("058"))
        screen.select("058", 0, 2)
        screen.tap(R.string.content_desc_backspace)
        assertTrue("${screen.texts()}", screen.sees("8"))
        screen.select("8", 0, 0)
        screen.tap(R.string.content_desc_backspace)
        assertFalse("nothing before the cursor", screen.sees(R.string.dialpad_start_dialing))
    }

    // What a key does besides typing

    @Test
    fun aKeySoundsAndVibratesUnlessItIsTurnedOff() {
        val vibrator = shadowOf(app.vibrator)
        open()
        screen.waitUntil("the tones are ready") {
            screen.tap("5")
            ShadowToneGenerator.getPlayedTones().isNotEmpty()
        }
        assertEquals(ToneGenerator.TONE_DTMF_5, ShadowToneGenerator.getPlayedTones().last().type())
        assertNotNull(vibrator.vibrationAttributesFromLastVibration)
        ShadowToneGenerator.reset()
        ShadowVibrator.reset()
        prefs.setBoolean(PreferenceManager.KEY_DTMF_TONE, false)
        prefs.setBoolean(PreferenceManager.KEY_DIALPAD_VIBRATION, false)
        screen.tap("8")
        assertEquals(emptyList<Any>(), ShadowToneGenerator.getPlayedTones())
        assertNull(vibrator.vibrationAttributesFromLastVibration)
    }

    @Test
    fun turningThePhoneKeepsTheNumber() {
        open()
        dial("0612")
        screen.rebuild()
        assertTrue("${screen.texts()}", screen.sees("0612"))
    }

    @Test
    @Config(qualifiers = "fr-rFR-w891dp-h411dp-land-xhdpi")
    fun turnedOnItsSideItStillCalls() {
        open()
        dial("0612345678")
        call()
        assertEquals(listOf("tel:0612345678"), callsTo())
    }

    // Finding someone

    @Test
    fun aContactIsFoundByTheirNumberOrTheLettersOfTheKeys() {
        auk.save("Alice Durand", "0612345678")
        auk.save("Bob", "0476000001")
        open()
        dial("4760")
        screen.waitUntil("Bob") { screen.sees("Bob") }
        assertFalse(screen.sees("Alice Durand"))
        screen.hold(R.string.content_desc_backspace)
        dial("254")
        screen.waitUntil("Alice") { screen.sees("Alice Durand") }
        assertFalse(screen.sees("Bob"))
        prefs.setBoolean(PreferenceManager.KEY_T9_DIALING, false)
        screen.waitUntil("letters no longer count") { !screen.sees("Alice Durand") }
    }

    @Test
    fun aLongNumberIsWrittenSmallerAndMovesNoKey() {
        open()
        dial("1")
        fun written(number: String) = screen.placeOf(number).let { screen.lookOf(it, 780, 90) }.let { look -> (0 until look.width).filter { x -> (0 until look.height).any { y -> look.getPixel(x, y) != look.getPixel(0, 0) } } }
        val key = screen.placeOf("5")
        dial("234567890123456789012")
        assertEquals(key, screen.placesOf("5").maxBy { it.y })
        val drawn = written("1234567890123456789012")
        assertTrue("from ${drawn.first()} to ${drawn.last()}", drawn.first() > 4 && drawn.last() < 775)
    }

    @Test
    @Config(qualifiers = "+w360dp-h640dp")
    fun onASmallPhoneTheFirstContactFoundIsWholeAboveTheKeys() {
        auk.save("Alice Durand", "0612345678")
        open()
        dial("0612")
        screen.waitUntil("her") { screen.sees("Alice Durand") }
        // The panel's top is well above the number typed.
        assertTrue("${screen.placeOf("06 12 34 56 78")} ${screen.placeOf("0612")}", screen.placeOf("0612").y - screen.placeOf("06 12 34 56 78").y > 60 * 2)
    }

    @Test
    fun aContactsSecondNumberTypedIsTheOneCalled() {
        auk.save("Alice Durand", "0612345678", "0476000001")
        open()
        for ((typed, number) in listOf("4760" to "0476000001", "254" to "0612345678")) {
            dial(typed)
            screen.waitUntil("Alice") { screen.sees("Alice Durand") }
            screen.tap(app.getString(R.string.content_desc_call_named, "Alice Durand"))
            assertEquals("tel:$number", callsTo().last())
            screen.hold(R.string.content_desc_backspace)
        }
    }

    @Test
    fun fewSignsAreNotACode() {
        open()
        val phone = shadowOf(app.getSystemService(TelephonyManager::class.java))
        for (short in listOf("*#*##*#*", "####")) {
            dial(short)
            assertTrue("$short stays", screen.sees(short))
            screen.hold(R.string.content_desc_backspace)
        }
        assertEquals(emptyList<String>(), phone.sentDialerSpecialCodes)
        dial("*#*#1#*#*")
        dial("##12##")
        assertEquals(listOf("1", "12"), phone.sentDialerSpecialCodes)
    }

    @Test
    fun oneFoundIsCalledOnTheirButtonAndOpenedOnATap() {
        val alice = auk.save("Alice Durand", "0612345678")
        open()
        dial("0612")
        val button = app.getString(R.string.content_desc_call_named, "Alice Durand")
        screen.tap(button)
        assertEquals(listOf("tel:0612345678"), callsTo())
        assertEquals("0612345678", prefs.getLastUsedNumber(alice))
        screen.tap("Alice Durand")
        screen.waitUntil("her page") { screen.sees(R.string.action_edit) }
    }

    @Test
    fun aNumberCanBeSavedFromThere() {
        open()
        dial("0612345678")
        screen.tap(R.string.action_add_contact)
        assertTrue("${screen.texts()}", screen.sees(R.string.action_save))
        assertTrue("${screen.texts()}", screen.sees("0612345678") || screen.sees("06 12 34 56 78"))
    }

    // Speed dial

    @Test
    fun aHeldKeyCallsItsSpeedDialNumber() {
        prefs.setString("speed_dial_2", "Alice | Bob|0612345678")
        open()
        screen.hold("2")
        assertEquals(listOf("tel:0612345678"), callsTo())
        screen.hold("3")
        assertEquals("nobody on this one", 1, callsTo().size)
        dial("1")
        screen.hold("2")
        assertEquals("a number is being typed", 1, callsTo().size)
        screen.hold(R.string.content_desc_backspace)
        prefs.setBoolean(PreferenceManager.KEY_SPEED_DIAL, false)
        screen.settle()
        screen.hold("2")
        assertEquals(1, callsTo().size)
    }

    // Codes

    @Test
    fun aCodeRunsAsSoonAsItIsWhole() {
        open()
        dial("*#*#4636#*#*")
        assertEquals(listOf("4636"), shadowOf(app.getSystemService(TelephonyManager::class.java)).sentDialerSpecialCodes)
        assertTrue("the number is gone", screen.sees(R.string.dialpad_start_dialing))
        assertEquals(emptyList<String>(), callsTo())
    }

    @Test
    fun theImeiIsOnAndroidsOwnPageWithoutShizuku() {
        open()
        screen.sent()
        dial("*#06#")
        screen.waitUntil("the page") { screen.sent().any { it.action == Settings.ACTION_DEVICE_INFO_SETTINGS } }
        assertTrue(screen.sees(R.string.dialpad_start_dialing))
    }

    @Test
    @Config(shadows = [FakeShizuku::class], instrumentedPackages = ["rikka.shizuku"])
    fun withShizukuEachImeiIsShownAndCopiedOnATap() {
        FakeShizuku.start()
        FakeShizuku.isAllowed = true
        open()
        dial("*#06#")
        screen.waitUntil("the numbers") { screen.sees(R.string.imei_dialog_title) }
        assertTrue("${screen.texts()}", screen.sees(app.getString(R.string.imei_label, 1)) && screen.sees(app.getString(R.string.imei_label, 2)))
        screen.tap(FakeShizuku.service.imeis[1])
        assertEquals(FakeShizuku.service.imeis[1], copied)
        screen.tap(R.string.action_close)
        assertTrue(screen.sees(R.string.dialpad_start_dialing))
        FakeShizuku.forget()
    }

    @Test
    fun aCarriersCodeIsCalled() {
        open()
        dial("##21#")
        call()
        assertEquals(listOf("tel:##21#"), callsTo().map(Uri::decode))
        screen.hold(R.string.content_desc_backspace)
        dial("*21*0612345678#")
        call()
        assertEquals("*21*0612345678#", Uri.decode(callsTo().last()).removePrefix("tel:"))
        assertTrue("it is done, the dialpad is ready for another", screen.sees(R.string.dialpad_start_dialing))
    }

    // Which SIM

    private fun twoSims() {
        lineOf(1); lineOf(2)
        tieToSim(addSim("1", "Orange"), 1)
        tieToSim(addSim("2", "Free"), 2)
        setSubscriptions(subscription(1, 0, "Perso", 0xFF0000FF.toInt()), subscription(2, 1, "Boulot", 0xFFFF0000.toInt()))
    }

    @Test
    fun withTwoSimsEachHalfOfTheButtonCallsOnItsOwn() {
        twoSims()
        open()
        dial("0612345678")
        val second = app.getString(R.string.content_desc_call_with_sim, "Boulot")
        screen.waitUntil("both halves") { screen.sees(second) }
        screen.tap(second)
        screen.tap(app.getString(R.string.content_desc_call_with_sim, "Perso"))
        assertEquals(listOf("tel:0612345678" to "2", "tel:0612345678" to "1"), placedCalls)
    }

    @Test
    fun calledFromAContactTheSimIsAskedUnlessOneIsSet() {
        twoSims()
        val alice = auk.save("Alice Durand", "0612345678")
        open()
        dial("0612")
        val button = app.getString(R.string.content_desc_call_named, "Alice Durand")
        screen.tap(button)
        assertTrue("${screen.texts()}", screen.sees(R.string.sim_picker_title))
        assertEquals(emptyList<Any>(), placedCalls)
        screen.tap("Boulot")
        assertEquals(listOf("tel:0612345678" to "2"), placedCalls)
        prefs.setContactSim(alice, "1")
        screen.tap(button)
        assertEquals("1", placedCalls.last().second)
        prefs.setContactSim(alice, null)
        prefs.setInt("default_sim", 2)
        screen.tap(button)
        assertEquals(3, placedCalls.size)
        assertEquals("2", placedCalls.last().second)
    }

    // Other apps

    @Test
    fun theNumberCanBeWrittenToInAnotherApp() {
        shadowOf(app.getSystemService(TelephonyManager::class.java)).setNetworkCountryIso("fr")
        open()
        assertFalse("nobody to write to yet", screen.sees(R.string.label_social_apps))
        dial("0612345678")
        for ((brand, address) in listOf(
            R.string.brand_whatsapp to "https://api.whatsapp.com/send?phone=33612345678", R.string.brand_telegram to "https://t.me/+33612345678",
            R.string.brand_signal to "https://signal.me/#p/+33612345678"
        )) {
            screen.tap(R.string.label_social_apps)
            screen.sent()
            screen.tap(brand)
            assertEquals(address, screen.sent().single().dataString)
            assertFalse(screen.sees(R.string.dialpad_connect_via_social))
        }
    }

    // Not allowed to call yet

    @Test
    fun withoutTheRightToCallItIsAskedForThenTheCallGoes() {
        shadowApp.denyPermissions(Manifest.permission.CALL_PHONE)
        open()
        dial("0612345678")
        call()
        assertEquals(emptyList<String>(), callsTo())
        val asked = shadowOf(screen.activity).lastRequestedPermission
        assertNotNull(asked)
        assertTrue(Manifest.permission.CALL_PHONE in asked.requestedPermissions)
        shadowApp.grantPermissions(Manifest.permission.CALL_PHONE)
        screen.answerPermissions(granted = true)
        assertEquals(listOf("tel:0612345678"), callsTo())
    }

    @Test
    fun itsCallButtonIsGreenOrInTheColourPicked() {
        fun hue(): Float {
            val place = screen.placeOf(R.string.action_call)
            val besideItsIcon = screen.picture().getPixel((place.x - 24 * app.resources.displayMetrics.density).toInt(), place.y.toInt())
            return FloatArray(3).also { Color.colorToHSV(besideItsIcon, it) }[0]
        }
        fun open() {
            screen.open()
            screen.tap(R.string.content_desc_dialpad)
        }
        open()
        assertTrue("${hue()}", hue() in 80f..170f)
        prefs.setInt(PreferenceManager.KEY_CALL_BUTTON_COLOR, Color.BLUE)
        open()
        assertTrue("${hue()}", hue() in 210f..270f)
    }
}
