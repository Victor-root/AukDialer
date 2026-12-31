package auk.dialer.vroot

import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.content.pm.PackageManager.GET_ACTIVITIES
import android.content.pm.PackageManager.GET_PROVIDERS
import android.content.pm.PackageManager.GET_RECEIVERS
import android.content.pm.PackageManager.GET_SERVICES
import android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS
import android.content.pm.ProviderInfo
import android.content.pm.ServiceInfo
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.testing.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser

/** What the app declares to the phone. */
@RunWith(RobolectricTestRunner::class)
class AppDeclarationTest {
    private val declared: List<ComponentInfo> = app.packageManager
        .getPackageInfo(app.packageName, GET_ACTIVITIES or GET_SERVICES or GET_RECEIVERS or GET_PROVIDERS or MATCH_DISABLED_COMPONENTS)
        .run { listOf(activities, services, receivers, providers).flatMap { it.orEmpty().toList() } }
    private val own = declared.filter { it.name.startsWith(ROOT) }
    private fun ComponentInfo.guard() = when (this) {
        is ActivityInfo -> permission
        is ServiceInfo -> permission
        is ProviderInfo -> readPermission
        else -> null
    }
    private fun ComponentInfo.shortName() = name.removePrefix(ROOT)

    /** One more, and any app could reach it: to be added only on purpose. */
    @Test
    fun onlyWhatOtherAppsMayAskForIsOpenToThem() {
        val open = own.filter { it.exported && it.guard() == null }.map { it.shortName() }.filterNot { it.startsWith("LauncherAlias_") }
        // Android sends the last itself, and lets no app send the same.
        assertEquals(setOf("MainActivity", "ContactActivity", "DialpadActivity", "controller.MissedCallsNotificationReceiver"), open.toSet())
    }

    @Test
    fun whatServesThePhoneOpensToThePhoneAlone() {
        val served = own.filter { it.exported && it.guard() != null }.associate { it.shortName() to it.guard()!!.removePrefix("android.permission.") }
        assertEquals(
            mapOf(
                "controller.CallScreener" to "BIND_SCREENING_SERVICE",
                "controller.CallService" to "BIND_INCALL_SERVICE",
                "controller.DebugCallConnectionService" to "BIND_TELECOM_CONNECTION_SERVICE",
                "controller.fakecall.FakeCallConnectionService" to "BIND_TELECOM_CONNECTION_SERVICE",
                "controller.fakecall.FakeCallTileService" to "BIND_QUICK_SETTINGS_TILE",
                "controller.fakecall.VolumeButtonsService" to "BIND_ACCESSIBILITY_SERVICE",
                "controller.vvm.AukVisualVoicemailService" to "BIND_VISUAL_VOICEMAIL_SERVICE"
            ),
            served
        )
    }

    @Test
    fun allThatIsDeclaredExists() {
        for (component in own) Class.forName((component as? ActivityInfo)?.targetActivity ?: component.name)
    }

    @Test
    fun eachColourHasItsIconAndOneIsShown() {
        for (kind in listOf("LauncherAlias_", "controller.CallAlias_")) {
            val aliases = own.filter { it.shortName().startsWith(kind) }
            assertEquals(LauncherIconManager.SELECTABLE_ICONS.map { it.suffix }.toSet(), aliases.map { it.shortName().removePrefix(kind) }.toSet())
            assertEquals("its own", aliases.size, aliases.map { it.icon }.toSet().size)
            if (kind == "LauncherAlias_") assertEquals(listOf("LauncherAlias_Violet"), aliases.filter { it.enabled }.map { it.shortName() })
        }
    }

    @Test
    fun nothingLeavesInABackupNorToAnotherPhone() {
        assertEquals(0, app.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
        val kept = mutableMapOf<String, MutableSet<String>>()
        app.resources.getXml(R.xml.data_extraction_rules).use { rules ->
            var way = ""
            while (rules.next() != XmlPullParser.END_DOCUMENT) if (rules.eventType == XmlPullParser.START_TAG) when (rules.name) {
                "cloud-backup", "device-transfer" -> way = rules.name
                "exclude" -> { assertEquals(".", rules.getAttributeValue(null, "path")); kept.getOrPut(way) { mutableSetOf() } += rules.getAttributeValue(null, "domain") }
                "include" -> throw AssertionError("$way includes ${rules.getAttributeValue(null, "domain")}")
            }
        }
        val all = setOf("root", "file", "database", "sharedpref", "external", "device_root", "device_file", "device_database", "device_sharedpref")
        assertEquals(mapOf("cloud-backup" to all, "device-transfer" to all), kept.toMap())
        assertTrue(own.isNotEmpty())
    }

    private companion object {
        const val ROOT = "auk.dialer.vroot."
    }
}
