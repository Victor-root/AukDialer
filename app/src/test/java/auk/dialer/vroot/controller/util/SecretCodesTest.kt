package auk.dialer.vroot.controller.util

import android.telephony.TelephonyManager
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.shadowApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SecretCodesTest {
    private val sent get() = shadowOf(app.getSystemService(TelephonyManager::class.java)).sentDialerSpecialCodes

    @Test
    fun everyWayOfTypingACodeReachesThePhone() {
        for (typed in listOf("*#*#4636#*#*", "*#*# 4636 #*#*", "##4636#", "*#4636#")) {
            assertTrue(typed, processSecretCode(app, typed))
            assertEquals(typed, "4636", sent.last())
        }
    }

    @Test
    fun aCodeIsAlsoAnnouncedToTheAppsThatListen() {
        processSecretCode(app, "*#*#123#*#*")
        val announced = shadowApp.broadcastIntents
        assertEquals(listOf("android.telephony.action.SECRET_CODE", "android.provider.Telephony.SECRET_CODE"), announced.map { it.action })
        assertTrue(announced.all { it.dataString == "android_secret_code://123" })
    }

    @Test
    fun anOrdinaryNumberIsNoCode() {
        for (typed in listOf("", "0612345678", "#31#0612345678", "*#*##*#*", "*#*#4636", "##", "###", "*#", "*##", "4636#", "*4636#")) {
            assertFalse(typed, processSecretCode(app, typed))
        }
        assertTrue(sent.isEmpty())
        assertTrue(shadowApp.broadcastIntents.isEmpty())
    }

    @Test
    fun theShortestCodesAreTaken() {
        assertTrue(processSecretCode(app, "##1#"))
        assertTrue(processSecretCode(app, "*#1#"))
        assertTrue(processSecretCode(app, "*#*#1#*#*"))
        assertEquals(listOf("1", "1", "1"), sent)
    }

    @Test
    fun aMakersCodeOpensItsMenu() {
        val menus = mapOf(
            "4636" to "com.android.settings.Settings\$TestingSettingsActivity",
            "0" to "com.sec.android.app.hwmoduletest.HwModuleTest",
            "0*" to "com.sec.android.app.hwmoduletest.HwModuleTest",
            "0228" to "com.sec.android.app.servicemodeapp.BatteryStatus",
            "9900" to "com.sec.android.SysDump.SysDump",
            "1234" to "com.sec.android.app.servicemodeapp.VersionInfo",
            "0808" to "com.sec.android.app.parser.UsbSettings",
            "800" to "com.oplus.logkit.LogKitMainActivity",
            "808" to "com.oplus.logkit.LogKitMainActivity",
            "888" to "com.oplus.logkit.LogKitMainActivity",
            "899" to "com.oplus.logkit.LogKitMainActivity",
            "6776" to "com.oplus.logkit.LogKitMainActivity",
            "2846579" to "com.huawei.projectmenu.ProjectMenu",
            "0000" to "com.huawei.projectmenu.ProjectMenu",
            "2486" to "com.motorola.cqatest.CQATest",
            "7378423" to "com.sonyericsson.android.servicemenu.ServiceMenu",
            "3646633" to "com.mediatek.engineermode.EngineerMode",
            "6484" to "com.miui.cit.CitLauncherActivity",
            "64663" to "com.miui.cit.CitLauncherActivity",
            "225" to "com.android.providers.calendar.CalendarDebugActivity",
            "426" to "com.google.android.gms.gcm.GcmDiagnostics",
            "759" to "com.google.android.apps.rlz.DebugActivity",
        )
        for ((code, menu) in menus) {
            processSecretCode(app, "*#*#$code#*#*")
            assertEquals(code, menu, shadowApp.nextStartedActivity?.component?.className)
            assertNull("$code opens one menu", shadowApp.nextStartedActivity)
        }
        processSecretCode(app, "*#07#")
        assertEquals("android.settings.REGULATORY_INFO", shadowApp.nextStartedActivity.action)
        processSecretCode(app, "*#*#5555#*#*")
        assertNull("a code of no maker known here", shadowApp.nextStartedActivity)
    }

    @Test
    fun aMenuThisPhoneLacksDoesNotCrash() {
        shadowApp.checkActivities(true)
        assertTrue(processSecretCode(app, "*#*#4636#*#*"))
        assertNull(shadowApp.nextStartedActivity)
    }
}
