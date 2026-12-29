package auk.dialer.vroot.controller.util

import android.Manifest
import android.telecom.PhoneAccount
import android.telecom.TelecomManager
import auk.dialer.vroot.testing.addSim
import auk.dialer.vroot.testing.app
import auk.dialer.vroot.testing.grant
import auk.dialer.vroot.testing.setSubscriptions
import auk.dialer.vroot.testing.shadowApp
import auk.dialer.vroot.testing.subscription
import auk.dialer.vroot.testing.telecom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR")
class SimsTest {
    private val prefs = PreferenceManager(app)
    private val orange = subscription(id = 3, slot = 1, name = " Orange ", color = 0xFFFF9800.toInt())
    private val free = subscription(id = 5, slot = 0, name = "", color = 0xFFD32F2F.toInt())

    @Before
    fun setUp() = grant(Manifest.permission.READ_PHONE_STATE)

    @Test
    fun eachSimHasItsNumberColourAndName() {
        setSubscriptions(orange, free)
        val (first, second) = SimBadges.all(app, prefs)
        assertEquals(listOf(2, 0xFFFF9800.toInt(), "Orange"), listOf(first.number, first.color, first.name))
        assertEquals(1, second.number)
        assertNull(second.name)
        assertEquals("Orange", SimBadges.label(app, first))
        assertEquals("SIM 1", SimBadges.label(app, second))
    }

    @Test
    fun aSimGoesByTheNameGivenToIt() {
        setSubscriptions(orange, free)
        prefs.setString(PreferenceManager.simNameKey("3"), " Travail ")
        prefs.setString(PreferenceManager.simNameKey("5"), " ")
        val (first, second) = SimBadges.all(app, prefs)
        assertEquals("Travail" to "Orange", first.name to first.systemName)
        assertNull(second.name)
    }

    @Test
    fun aSimTakesTheColourGivenToIt() {
        setSubscriptions(orange, free)
        prefs.setInt(PreferenceManager.simColorKey("3"), SimBadges.Colors.first())
        val (first, second) = SimBadges.all(app, prefs)
        assertEquals(SimBadges.Colors.first() to 0xFFFF9800.toInt(), first.color to first.systemColor)
        assertEquals("the other keeps its own", second.systemColor, second.color)
    }

    @Test
    fun anESimWithoutASlotIsNumberedByItsPlace() {
        setSubscriptions(free, subscription(id = 9, slot = -1, name = "eSIM", color = 0))
        assertEquals(listOf(1, 2), SimBadges.all(app, prefs).map { it.number })
    }

    @Test
    fun aSingleSimNeedsNoBadge() {
        setSubscriptions(orange)
        assertTrue(SimBadges.byAccountId(app, prefs).isEmpty())
    }

    @Test
    fun aCallsLineIsFoundByEitherOfItsIds() {
        setSubscriptions(orange, free)
        val badges = SimBadges.byAccountId(app, prefs)
        assertEquals(setOf("icc3", "3", "icc5", "5"), badges.keys)
        assertEquals("Orange", badges["icc3"]?.name)
        assertEquals(badges["icc3"], badges["3"])
    }

    @Test
    fun withoutThePhonePermissionNoSimIsRead() {
        setSubscriptions(orange, free)
        shadowApp.denyPermissions(Manifest.permission.READ_PHONE_STATE)
        assertTrue(activeSims(app).isEmpty())
        assertTrue(SimBadges.byAccountId(app, prefs).isEmpty())
        assertTrue(SimBadges.callLines(app, prefs).isEmpty())
    }

    @Test
    fun linesThatCannotBeTiedToASimGoByTheirOwnLabel() {
        val first = addSim("one", " Boulot ")
        addSim("two", "")
        val lines = SimBadges.callLines(app, prefs)
        assertEquals(listOf("one", "two"), lines.map { it.sim.key })
        assertEquals(first, lines[0].account)
        assertEquals(listOf(1, 2), lines.map { it.sim.number })
        assertEquals(listOf("Boulot", null), lines.map { it.sim.name })
    }

    @Test
    fun aLineKeepsTheColourItIsGiven() {
        val line = addSim("one")
        val red = 0xFFD32F2F.toInt()
        assertTrue(SimBadges.callLines(app, prefs).single().sim.color != red)
        val account = PhoneAccount.builder(line, "one").setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER).setHighlightColor(red).build()
        org.robolectric.util.ReflectionHelpers.callInstanceMethod<Unit>(
            account, "setIsEnabled", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, true)
        )
        app.getSystemService(TelecomManager::class.java).registerPhoneAccount(account)
        assertEquals(red, SimBadges.callLines(app, prefs).single().sim.color)
        assertEquals(1, telecom.callCapablePhoneAccounts.size)
    }

    @Test
    fun theSimulatedCallsHaveTheirOwnSims() {
        val (first, second) = SimBadges.all(app, prefs)
        assertTrue(SimBadges.isTestSim(first) && SimBadges.isTestSim(second))
        assertEquals(SimBadges.debugLineId(1), first.key)
        assertEquals(listOf(1, 2), listOf(first.number, second.number))
        assertEquals(3, listOf(0, 1, 2).map(SimBadges::debugLineId).distinct().size)
        assertEquals(SimBadges.debugLineId(0), SimBadges.debugLineId(3))
        setSubscriptions(orange, free)
        assertFalse(SimBadges.all(app, prefs).any(SimBadges::isTestSim))
    }

    // Permissions

    @Test
    fun theAppNeedsAllItsEssentialPermissions() {
        assertFalse(hasEssentialPermissions(app))
        grant(*ESSENTIAL_PERMISSIONS)
        assertTrue(hasEssentialPermissions(app))
        for (permission in ESSENTIAL_PERMISSIONS) {
            shadowApp.denyPermissions(permission)
            assertFalse(permission, hasEssentialPermissions(app))
            grant(permission)
        }
        assertTrue(Manifest.permission.POST_NOTIFICATIONS in ESSENTIAL_PERMISSIONS)
    }

    @Test
    fun everyPermissionAskedForIsDeclared() {
        val declared = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions!!.toSet()
        assertEquals(emptySet<String>(), ESSENTIAL_PERMISSIONS.toSet() - declared)
    }
}
