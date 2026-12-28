package auk.dialer.vroot.controller.util

import android.app.AlarmManager
import android.content.Intent
import android.os.Vibrator
import android.provider.MediaStore
import android.telecom.Call
import android.telephony.TelephonyManager
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/** What Android has done in several ways over the years, on each side of the changes. */
@RunWith(RobolectricTestRunner::class)
class OlderAndroidTest {
    @get:Rule val auk = AppRule()

    @Test
    @Config(sdk = [29, 30, 31, 36])
    fun aCallTellsItsStateAndIsDeclined() {
        val call = auk.phone.rings("0476000001")
        assertEquals(Call.STATE_RINGING, call.currentState)
        call.decline()
        auk.phone.idle()
        assertTrue("${auk.phone.asked}", auk.phone.asked.single().startsWith("rejectCall"))
        auk.phone.move(call, Call.STATE_DISCONNECTED)
        assertEquals(Call.STATE_DISCONNECTED, call.currentState)
    }

    @Test
    @Config(sdk = [30, 31])
    fun thePhoneVibrates() {
        app.vibrator.vibrate(50)
        assertTrue(shadowOf(app.getSystemService(Vibrator::class.java)).isVibrating)
    }

    @Test
    @Config(sdk = [31])
    fun android12LetsTheUserRefuseExactAlarms() {
        val alarms = app.getSystemService(AlarmManager::class.java)
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        assertFalse(alarms.mayBeExact())
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        assertTrue(alarms.mayBeExact())
    }

    @Test
    @Config(sdk = [30, 34])
    fun theOthersDoNot() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        assertTrue(app.getSystemService(AlarmManager::class.java).mayBeExact())
    }

    @Test
    @Config(sdk = [29, 30])
    fun theSimsAPhoneCanUseAtOnceAreCounted() {
        val telephony = app.getSystemService(TelephonyManager::class.java)
        shadowOf(telephony).setPhoneCount(2)
        shadowOf(telephony).setActiveModemCount(2)
        assertEquals(2, telephony.simPlaces)
    }

    private fun asked() = PickPhoto().createIntent(app, PickVisualMediaRequest(ImageOnly))

    @Test
    @Config(sdk = [29])
    fun android10ChoosesAPhotoAmongTheFiles() = asked().run {
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, action)
        assertEquals(listOf("image/*"), getStringArrayExtra(Intent.EXTRA_MIME_TYPES)!!.toList())
    }

    @Test
    @Config(sdk = [34])
    fun laterOnesHaveAPageForPhotos() = assertEquals(MediaStore.ACTION_PICK_IMAGES, asked().action)
}
