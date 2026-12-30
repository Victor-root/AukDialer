package auk.dialer.vroot.view.screen.onboarding

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Going on to the next page at any moment. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class OnboardingPagesTest {
    // The test's own bare screen, which the app does not declare.
    @get:Rule(order = 0) val host = object : org.junit.rules.ExternalResource() {
        override fun before() {
            val app = org.robolectric.RuntimeEnvironment.getApplication()
            org.robolectric.Shadows.shadowOf(app.packageManager)
                .addActivityIfNotPresent(android.content.ComponentName(app, androidx.activity.ComponentActivity::class.java))
        }
    }
    @get:Rule(order = 1) val compose = createComposeRule()

    @Test
    fun aPageMayBeLeftAtAnyMomentAfterAChangeOfColour() {
        val crashes = mutableListOf<String>()
        var page by mutableIntStateOf(0)
        var colour by mutableIntStateOf(1)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f + colour / 1000f)) {
                OnboardingPages(current = page, count = 8) { index: Int, _: ScrollState -> Text("page $index") }
            }
        }
        compose.mainClock.advanceTimeBy(3000)
        for (wait in 0L..900L step 16L) {
            page = if (page == 3) 4 else 3; Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(3000)
            colour++; Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(wait)
            page = if (page == 3) 4 else 3; Snapshot.sendApplyNotifications()
            try { compose.mainClock.advanceTimeBy(2000) } catch (e: ConcurrentModificationException) { crashes += "$wait ms"; break }
        }
        check(crashes.isEmpty()) { "it crashed when leaving $crashes after the change" }
    }

    @Test
    fun aPageIsWholeWheneverTheUserGoesOnToIt() {
        var page by mutableIntStateOf(0)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            OnboardingPages(current = page, count = 100) { index: Int, _: ScrollState ->
                Column { Piece { Text("page $index") }; repeat(5) { Piece(detail = true) { Text("swatch $index") } } }
            }
        }
        compose.mainClock.advanceTimeBy(5000)
        fun go(to: Int) { page = to; Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeByFrame() }
        fun seen() = listOf("page", "swatch").map { compose.onAllNodesWithText("$it $page").fetchSemanticsNodes().size }
        repeat(3) { go(page + 1); compose.mainClock.advanceTimeBy(5000) }
        go(0); compose.mainClock.advanceTimeBy(5000)
        val bare = mutableListOf<Long>()
        for (wait in 100L..1500L step 50L) {
            go(page + 1)
            compose.mainClock.advanceTimeBy(wait)
            go(page + 1)
            compose.mainClock.advanceTimeBy(5000)
            if (seen()[1] < 5) bare += wait
            go(page + 1)
            compose.mainClock.advanceTimeBy(5000)
        }
        assertEquals("gone on after so many ms, the page came bare", emptyList<Long>(), bare)
    }
}
