package auk.dialer.vroot.view.screen

import android.telecom.Call
import android.telecom.CallAudioState
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallActivity
import auk.dialer.vroot.testing.*
import auk.dialer.vroot.view.screen.settings.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a screen reader can only call "button": a tour of the app, listing them by screen and place. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class NamedButtonsTest {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()
    private val found = sortedMapOf<String, MutableSet<String>>()

    private fun look(place: String) = screen.eachScreenful {
        for (node in screen.unnamed()) found.getOrPut(place) { sortedSetOf() } += "${node.boundsInRoot.center.x.toInt()},${node.boundsInRoot.center.y.toInt()} ${node.size.width}x${node.size.height}"
    }

    @Test
    fun everyButtonHasAName() {
        auk.setUpPhone(); setAndroidClockToNow()
        val id = auk.save("Alice Durand", "0612345678", "0476000001")
        for (n in 0..3) logCall("061234567${8 - n}", System.currentTimeMillis() - n * 60_000)
        leaveVoicemail("0612345678", System.currentTimeMillis())
        screen.open()
        screen.waitUntil("calls") { screen.sees("Alice Durand") }
        for (tab in listOf(R.string.nav_contacts, R.string.nav_favorites, R.string.nav_voicemail, R.string.nav_recordings, R.string.nav_recents)) { screen.tap(tab); look("tab ${screen.texts().first()}") }
        screen.hold("Alice Durand"); look("recents, picking"); screen.back()
        screen.tap(R.string.top_bar_search_placeholder); screen.type("ali"); screen.settle(); look("search"); screen.back()
        screen.tap(R.string.content_desc_dialpad); listOf("0", "6").forEach(screen::tap); look("dialpad")
        screen.openContact(id); look("contact"); screen.openContact(id); screen.tap(R.string.action_edit); look("form")
        for (page in SettingsPage.entries) { screen.openSettings(page); look("settings $page") }
        val call = auk.phone.rings("0476000009"); screen.open(CallActivity::class.java); look("ringing")
        auk.phone.move(call, Call.STATE_ACTIVE); auk.phone.hear(CallAudioState.ROUTE_EARPIECE); screen.settle(); look("call")
        assertEquals("", found.entries.joinToString("\n") { "${it.key}: ${it.value}" })
    }
}
