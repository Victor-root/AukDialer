package auk.dialer.vroot.controller.util

import auk.dialer.vroot.modal.data.EmailEntry
import auk.dialer.vroot.modal.data.PhoneNumberEntry
import android.app.Activity
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.provider.Settings
import android.telephony.TelephonyManager
import auk.dialer.vroot.controller.util.AukHaptics.Vibration
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.shadowApp
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToneGenerator
import org.robolectric.shadows.ShadowVibrator
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
class PhoneFeedbackTest {
    private val prefs = PreferenceManager(app)
    private val screen by lazy { Robolectric.buildActivity(Activity::class.java).create().get() }
    private val vibrator: ShadowVibrator get() = shadowOf(app.vibrator)

    // Vibration

    // What the simulated vibrator keeps of an effect is only readable on Android 11 and before.
    @Test
    @Config(sdk = [30])
    fun atFullStrengthThePhonesOwnVibrationsPlay() {
        val expected = mapOf(
            Vibration.Dialpad to VibrationEffect.EFFECT_CLICK, Vibration.Answer to VibrationEffect.EFFECT_HEAVY_CLICK,
            Vibration.Hangup to VibrationEffect.EFFECT_DOUBLE_CLICK, Vibration.Scroll to VibrationEffect.EFFECT_TICK
        )
        for ((vibration, effect) in expected) {
            AukHaptics.play(app, vibration, prefs)
            assertEquals("$vibration", effect, vibrator.effectId)
        }
        assertEquals(Vibration.entries.toSet(), expected.keys)
    }

    @Test
    fun eachVibrationHasItsOwnStrength() {
        prefs.setInt(PreferenceManager.KEY_VIBRATION_INTENSITY_ANSWER, 30)
        assertEquals(listOf(100, 30, 100, 100), Vibration.entries.map { AukHaptics.intensityOf(prefs, it) })
    }

    @Test
    @Config(sdk = [30])
    fun aWeakerVibrationIsScaledByThePhonesMotorWhenItCan() {
        vibrator.setSupportedPrimitives(listOf(VibrationEffect.Composition.PRIMITIVE_CLICK))
        AukHaptics.play(app, Vibration.Hangup, 50)
        val primitives = vibrator.primitiveEffects!!
        assertEquals("a double click", 2, primitives.size)
        assertTrue(primitives.all { it.scale == 0.5f && it.id == VibrationEffect.Composition.PRIMITIVE_CLICK })
        assertEquals(listOf(0, 100), primitives.map { it.delay })
    }

    /** The strength of each part of the last vibration, from 0 to 1. */
    private fun strengths(): List<Float> = ReflectionHelpers.getStaticField<List<Any>>(ShadowVibrator::class.java, "vibrationEffectSegments")
        .map { Math.round(ReflectionHelpers.callInstanceMethod<Float>(it, "getAmplitude") * 100) / 100f }

    @Test
    fun withoutThatAPulseOfTheRightStrengthStandsIn() {
        vibrator.setSupportedPrimitives(emptyList())
        vibrator.setHasAmplitudeControl(true)
        AukHaptics.play(app, Vibration.Dialpad, 50)
        assertEquals(20, vibrator.milliseconds)
        AukHaptics.play(app, Vibration.Hangup, 50)
        assertEquals("two pulses", listOf(0L, 20L, 100L, 20L), vibrator.pattern.toList())
        assertEquals("played once", -1, vibrator.repeat)
        assertEquals(listOf(0f, 0.5f, 0f, 0.5f), strengths())
    }

    @Test
    @Config(sdk = [30])
    fun aMotorThatCannotBeScaledPlaysThePhonesOwn() {
        vibrator.setSupportedPrimitives(emptyList())
        vibrator.setHasAmplitudeControl(false)
        AukHaptics.play(app, Vibration.Answer, 40)
        assertEquals(VibrationEffect.EFFECT_HEAVY_CLICK, vibrator.effectId)
    }

    @Test
    @Config(sdk = [30])
    fun theStrengthIsOnlySetWhereItCanBe() {
        vibrator.setSupportedPrimitives(emptyList())
        vibrator.setHasAmplitudeControl(false)
        assertFalse(AukHaptics.canVaryStrength(app))
        vibrator.setHasAmplitudeControl(true)
        assertTrue(AukHaptics.canVaryStrength(app))
        vibrator.setHasAmplitudeControl(false)
        vibrator.setSupportedPrimitives(listOf(VibrationEffect.Composition.PRIMITIVE_TICK))
        assertTrue(AukHaptics.canVaryStrength(app))
    }

    @Test
    fun onRecentAndroidTheyFollowThePhonesTouchVibration() {
        AukHaptics.play(app, Vibration.Answer, 100)
        assertTrue(vibrator.isVibrating)
        assertEquals(VibrationAttributes.USAGE_TOUCH, (vibrator.vibrationAttributesFromLastVibration as VibrationAttributes).usage)
    }

    @Test
    fun aPhoneWithoutAMotorStaysStill() {
        vibrator.setHasVibrator(false)
        AukHaptics.play(app, Vibration.Dialpad, 100)
        assertFalse(vibrator.isVibrating)
    }

    @Test
    @Config(sdk = [29])
    fun onAndroid10TheSameVibrationsPlay() {
        AukHaptics.play(app, Vibration.Dialpad, 100)
        assertEquals(VibrationEffect.EFFECT_CLICK, vibrator.effectId)
        vibrator.setHasAmplitudeControl(true)
        AukHaptics.play(app, Vibration.Answer, 1)
        assertEquals(35, vibrator.milliseconds)
    }

    // Dial pad tones

    @Test
    fun everyKeySoundsItsOwnTone() {
        val generator = DialpadTones.generator(DialpadTones.volume(prefs))
        "1234567890*#".forEach { DialpadTones.play(generator, "$it") }
        assertEquals(
            listOf(
                ToneGenerator.TONE_DTMF_1, ToneGenerator.TONE_DTMF_2, ToneGenerator.TONE_DTMF_3, ToneGenerator.TONE_DTMF_4, ToneGenerator.TONE_DTMF_5,
                ToneGenerator.TONE_DTMF_6, ToneGenerator.TONE_DTMF_7, ToneGenerator.TONE_DTMF_8, ToneGenerator.TONE_DTMF_9, ToneGenerator.TONE_DTMF_0,
                ToneGenerator.TONE_DTMF_S, ToneGenerator.TONE_DTMF_P
            ),
            ShadowToneGenerator.getPlayedTones().map { it.type() }
        )
        DialpadTones.play(generator, "+")
        DialpadTones.play(null, "1")
        assertEquals(12, ShadowToneGenerator.getPlayedTones().size)
    }

    @Test
    fun theKeysStaySilentWhenThePhoneIsOrTheSettingSaysSo() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        assertTrue(DialpadTones.shouldPlay(app, prefs))
        for (mode in listOf(AudioManager.RINGER_MODE_VIBRATE, AudioManager.RINGER_MODE_SILENT)) {
            audio.ringerMode = mode
            assertFalse(DialpadTones.shouldPlay(app, prefs))
        }
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        prefs.setBoolean(PreferenceManager.KEY_DTMF_TONE, false)
        assertFalse(DialpadTones.shouldPlay(app, prefs))
        assertEquals(80, DialpadTones.volume(prefs))
        prefs.setInt(PreferenceManager.KEY_DTMF_TONE_VOLUME, 30)
        assertEquals(30, DialpadTones.volume(prefs))
    }

    // QR code

    @Test
    fun theQrCodeOfAContactScansBackToTheContact() {
        val card = QrCodeUtils.generateVCard("Hélène Durand", "+33612345678", "h@example.org")
        val picture = QrCodeUtils.generateQrCode(card, 400)!!
        assertEquals(400 to 400, picture.width to picture.height)
        val pixels = IntArray(400 * 400).also { picture.getPixels(it, 0, 400, 0, 0, 400, 400) }
        val scanned = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(400, 400, pixels)))).text
        val contact = VCardReader.parse(scanned).single()
        assertEquals(VCardEntry("Hélène Durand", listOf(PhoneNumberEntry("+33612345678")), listOf(EmailEntry("h@example.org"))), contact)
    }

    @Test
    fun aContactWithoutNumberOrEmailHasAQrCodeToo() {
        assertEquals(VCardEntry("Alice", emptyList(), emptyList()), VCardReader.parse(QrCodeUtils.generateVCard("Alice", null, null)).single())
        assertNull("nothing to encode", QrCodeUtils.generateQrCode("", 400))
        assertNull("too much to hold", QrCodeUtils.generateQrCode("x".repeat(5000), 400))
    }

    // Other apps

    private fun opened(open: () -> Unit): String {
        open()
        return shadowApp.nextStartedActivity.also { assertEquals(Intent.ACTION_VIEW, it.action) }.dataString!!
    }

    @Test
    fun messagingAppsAreGivenTheInternationalNumber() {
        shadowOf(app.getSystemService(TelephonyManager::class.java)).setNetworkCountryIso("fr")
        for (written in listOf("06 12 34 56 78", "+33612345678")) {
            assertEquals("https://api.whatsapp.com/send?phone=33612345678", opened { SocialUtils.openWhatsApp(screen, written) })
            assertEquals("https://t.me/+33612345678", opened { SocialUtils.openTelegram(screen, written) })
            assertEquals("https://signal.me/#p/+33612345678", opened { SocialUtils.openSignal(screen, written) })
        }
    }

    @Test
    fun theCountryIsThatOfTheNetworkElseOfTheSimElseOfTheLanguage() {
        val telephony = shadowOf(app.getSystemService(TelephonyManager::class.java))
        telephony.setNetworkCountryIso("")
        telephony.setSimCountryIso("de")
        assertEquals("https://t.me/+4915112345678", opened { SocialUtils.openTelegram(screen, "0151 12345678") })
        telephony.setNetworkCountryIso("fr")
        assertEquals("https://t.me/+33612345678", opened { SocialUtils.openTelegram(screen, "0612345678") })
        telephony.setNetworkCountryIso("")
        telephony.setSimCountryIso("")
        assertEquals("https://t.me/+12025550143", opened { SocialUtils.openTelegram(screen, "202-555-0143") })
    }

    @Test
    fun aNumberOfNoCountryIsGivenByItsDigits() {
        assertEquals("https://signal.me/#p/12", opened { SocialUtils.openSignal(screen, "1+2") })
    }

    @Test
    fun withoutAnAppToOpenItNothingHappens() {
        shadowApp.checkActivities(true)
        SocialUtils.openSignal(screen, "12")
        assertNull(shadowApp.nextStartedActivity)
    }

    // Battery

    @Test
    fun theAppAsksToRunInTheBackgroundInThePhonesOwnWindow() {
        assertFalse(isUnrestrictedInBackground(app))
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        assertTrue(isUnrestrictedInBackground(app))
        requestUnrestrictedInBackground(screen)
        shadowApp.nextStartedActivity.let {
            assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, it.action)
            assertEquals("package:${app.packageName}", it.dataString)
        }
        assertFalse(hasOplusBatteryPage(app))
        openOplusBatteryRow(screen)
        shadowApp.nextStartedActivity.let {
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, it.action)
            assertEquals("battery", it.getStringExtra(":settings:fragment_args_key"))
        }
    }
}
