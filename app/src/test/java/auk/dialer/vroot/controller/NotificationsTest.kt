package auk.dialer.vroot.controller

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.provider.Settings
import auk.dialer.vroot.MainActivity
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.PrivacyMask
import auk.dialer.vroot.controller.vvm.VvmNotifier
import auk.dialer.vroot.testing.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the app tells outside its screens, apart from the call under way. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class NotificationsTest {
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val prefs = PreferenceManager(app)
    private val shown get() = manager.activeNotifications.map { it.notification }
    private val Notification.title get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private val Notification.text get() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    @Before
    fun setUp() {
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "24")
    }

    private fun missed(number: String, caller: String = "Alice", photo: Bitmap? = null, sim: String? = null) =
        MissedCallNotifier.notify(app, number, caller, photo, sim)

    // Missed calls

    @Test
    fun aMissedCallSaysWhoWhenAndOnWhichSim() {
        missed("0612345678")
        shown.single().let {
            assertEquals("Appel manqué", it.title)
            assertTrue(it.text, it.text.matches(Regex("Appel manqué de Alice à \\d\\d:\\d\\d")))
            assertNull(it.getLargeIcon())
            assertTrue("gone once tapped", it.flags and Notification.FLAG_AUTO_CANCEL != 0)
        }
        manager.cancelAll()
        missed("0612345678", photo = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888), sim = "Orange")
        assertTrue(shown.single().text.endsWith(" via Orange"))
        assertNotNull(shown.single().getLargeIcon())
    }

    @Test
    fun itOpensTheCallHistoryCallsBackOrWrites() {
        missed("0612345678")
        val notification = shown.single()
        fun opens(pending: android.app.PendingIntent, name: String): Intent = shadowOf(pending).savedIntent.also {
            assertEquals(name, it.component!!.className)
        }
        assertEquals("auk.dialer.vroot.ACTION_VIEW_RECENTS", opens(notification.contentIntent, MainActivity::class.java.name).action)
        assertEquals(listOf("Rappeler", "Message"), notification.actions.map { it.title.toString() })
        for ((action, expected) in notification.actions.zip(listOf(Intent.ACTION_CALL, MainActivity.ACTION_MESSAGE_CALLER))) {
            val intent = opens(action.actionIntent, MainActivity.OWN_REQUEST)
            assertEquals(expected, intent.action)
            assertEquals("tel:0612345678", intent.dataString)
            assertEquals("it goes away with it", manager.activeNotifications.single().id, intent.getIntExtra(MainActivity.EXTRA_DISMISS_NOTIFICATION, 0))
        }
    }

    @Test
    fun eachCallerHasTheirOwnButtons() {
        missed("111")
        missed("222")
        missed("222")
        val callBack = shown.map { shadowOf(it.actions[0].actionIntent).savedIntent.dataString }
        assertEquals("one per caller, the latest", setOf("tel:111", "tel:222"), callBack.toSet())
        assertEquals(2, callBack.size)
    }

    @Test
    fun aCallerWithoutANumberCannotBeCalledBack() {
        missed("", caller = "Numéro masqué")
        assertTrue(shown.single().actions.isNullOrEmpty())
    }

    @Test
    fun onceTheHistoryIsSeenOnlyTheMissedCallsGo() {
        missed("111")
        missed("222")
        BlockedCallNotifier.notify(app, "333", 1, PrivacyMask.Off)
        MissedCallNotifier.cancelAll(app)
        assertEquals("Appel bloqué", shown.single().title)
    }

    @Test
    fun theyMakeASoundWhileBlockedCallsDoNot() {
        missed("111")
        BlockedCallNotifier.notify(app, "333", 1, PrivacyMask.Off)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, manager.getNotificationChannel("missed_call_channel").importance)
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel("blocked_call_channel").importance)
    }

    @Test
    fun aBlockedCallSaysWhoWasStopped() {
        BlockedCallNotifier.notify(app, "0612345678", 1, PrivacyMask.Off)
        assertEquals("Appel bloqué de 06 12 34 56 78", shown.single().text)
        manager.cancelAll()
        BlockedCallNotifier.notify(app, "", 2, PrivacyMask.Off)
        assertEquals("Appel bloqué de Numéro masqué", shown.single().text)
        manager.cancelAll()
        BlockedCallNotifier.notify(app, "0612345678", 1, PrivacyMask(true, "Contact %d"))
        assertEquals("Appel bloqué de •• •• •• •• 78", shown.single().text)
    }

    // Voicemail

    private val voicemail = VvmNotifier(app)
    private val channel get() = manager.notificationChannels.single { it.id.startsWith("voicemail_channel") }

    @Test
    fun newVoicemailsAreCounted() {
        voicemail.notifyNewVoicemails(0)
        assertTrue(shown.isEmpty())
        voicemail.notifyNewVoicemails(1)
        assertEquals("Vous avez 1 nouveau message vocal", shown.single().text)
        voicemail.notifyNewVoicemails(3)
        assertEquals("Vous avez 3 nouveaux messages vocaux", shown.single().text)
        val opens = shadowOf(shown.single().contentIntent).savedIntent
        assertEquals(VvmNotifier.ACTION_VIEW_VOICEMAIL, opens.action)
        assertEquals(MainActivity::class.java.name, opens.component!!.className)
    }

    @Test
    fun withNotificationsRefusedNothingIsPosted() {
        shadowOf(manager).setNotificationsEnabled(false)
        voicemail.notifyNewVoicemails(1)
        assertTrue(shown.isEmpty())
    }

    @Test
    fun theyRingAndVibrateAsChosen() {
        voicemail.ensureChannel()
        assertEquals("the phone's own sound", Settings.System.DEFAULT_NOTIFICATION_URI, channel.sound)
        assertTrue(channel.shouldVibrate())
        prefs.setString(PreferenceManager.KEY_VOICEMAIL_RINGTONE, "content://media/ringtone/7")
        val chosen = voicemail.ensureChannel()
        assertEquals("the channel before is gone", chosen, channel.id)
        assertEquals(Uri.parse("content://media/ringtone/7"), channel.sound)
        assertEquals(AudioAttributes.USAGE_NOTIFICATION, channel.audioAttributes.usage)
        prefs.setString(PreferenceManager.KEY_VOICEMAIL_RINGTONE, "")
        prefs.setBoolean(PreferenceManager.KEY_VOICEMAIL_VIBRATION, false)
        voicemail.ensureChannel()
        assertNull("silent", channel.sound)
        assertFalse(channel.shouldVibrate())
    }

    @Test
    fun theSameChoicesKeepTheSameChannel() {
        assertEquals(voicemail.ensureChannel(), voicemail.ensureChannel())
        prefs.setString(PreferenceManager.KEY_VOICEMAIL_RINGTONE, "")
        val silent = voicemail.ensureChannel()
        prefs.setBoolean(PreferenceManager.KEY_VOICEMAIL_VIBRATION, false)
        assertFalse(silent == voicemail.ensureChannel())
    }

    /** A notification icon is one colour on a clear background: Android draws anything else as a white square. */
    @Test
    fun everyNotificationIconIsDrawn() {
        missed("111")
        voicemail.notifyNewVoicemails(1)
        BlockedCallNotifier.notify(app, "333", 1, PrivacyMask.Off)
        assertEquals(3, shown.map { it.smallIcon.resId }.distinct().size)
        for (notification in shown) {
            val picture = app.getDrawable(notification.smallIcon.resId)!!
            val drawn = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).also {
                picture.setBounds(0, 0, 48, 48)
                picture.draw(android.graphics.Canvas(it))
            }
            val pixels = IntArray(48 * 48).also { drawn.getPixels(it, 0, 48, 0, 0, 48, 48) }
            assertTrue(notification.title, pixels.any { it ushr 24 > 200 } && pixels.count { it ushr 24 == 0 } > pixels.size / 4)
        }
    }
}
