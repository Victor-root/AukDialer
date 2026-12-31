package auk.dialer.vroot

import android.content.Intent
import android.net.Uri
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.logCall
import auk.dialer.vroot.testing.placedCalls
import auk.dialer.vroot.testing.save
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.testing.shadowApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The dialpad opened by another app, on its own over that app. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class DialpadActivityTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    @Before
    fun setUp() = auk.setUpPhone()

    private fun open(address: Uri?, action: String = Intent.ACTION_DIAL) = screen.open(DialpadActivity::class.java, Intent(action, address))
    private fun tel(number: String) = Uri.fromParts("tel", number, null)
    private fun codesRun() = shadowApp.broadcastIntents.filter { it.data?.scheme == "android_secret_code" }

    @Test
    fun aNumberWaitsThereAndOneBackLeaves() {
        for (leave in listOf({ screen.back() }, { screen.tap(R.string.action_back) })) {
            open(tel("0612345678"))
            assertTrue("${screen.texts()}", screen.sees("0612345678") && screen.sees(R.string.content_desc_backspace))
            assertFalse("the app's own screen is not there", screen.sees(R.string.nav_recents))
            assertEquals(emptyList<Any>(), placedCalls)
            leave()
            assertTrue(screen.activity.isFinishing)
        }
    }

    @Test
    fun aNumberMayBeWrittenAnyWayALinkDoes() {
        for ((link, number) in listOf("tel:06%2012%2034%2056%2078" to "06 12 34 56 78", "tel:%2A%2321%23" to "*#21#")) {
            open(Uri.parse(link), Intent.ACTION_VIEW)
            assertTrue("${screen.texts()}", screen.sees(number))
        }
    }

    @Test
    fun whoseNumberItIsShowsWithItAndTheirPageHasTheirCalls() {
        auk.save("Alice", "0612345678")
        logCall("0612345678", System.currentTimeMillis())
        open(tel("0612345678"))
        assertTrue("${screen.texts()}", screen.sees("Alice"))
        screen.tap("Alice")
        screen.waitUntil("Alice's page") { screen.holds(R.string.contact_recent_activity_title) }
        screen.back()
        screen.waitUntil("the dialpad again") { screen.sees("0612345678") }
        assertFalse(screen.activity.isFinishing)
    }

    @Test
    fun aCodeWaitsForTheCallButton() {
        val code = "*#*#4636#*#*"
        open(tel(code))
        screen.settle()
        assertTrue("${screen.texts()}", screen.sees(code))
        assertEquals(emptyList<Intent>(), codesRun())
        screen.tap(R.string.action_call)
        assertTrue(codesRun().isNotEmpty())
        assertEquals(emptyList<Any>(), placedCalls)
    }

    @Test
    fun itMayBeAskedForEmpty() {
        auk.save("Alice", "0612345678")
        open(null)
        assertTrue("${screen.texts()}", screen.sees(R.string.dialpad_start_dialing))
        screen.tap("0")
        screen.tap("6")
        screen.waitUntil("whom it may be") { screen.sees("Alice") }
        screen.back()
        assertTrue("in one press, the number typed or not", screen.activity.isFinishing)
    }
}
