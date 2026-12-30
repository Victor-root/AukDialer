package auk.dialer.vroot.view.screen.settings

import auk.dialer.vroot.R
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsIndexTest {
    private val sources = File("src/main/java/auk/dialer/vroot/view/screen/settings")

    // Rows of the pages the search leads to as a whole, which it finds by their keywords.
    private val foundByKeyword = setOf(
        "about_follow_github", "about_source_code", "about_check_updates", "label_local_memory", "settings_speed_dial_enable"
    )
    private val notSettings = setOf(
        // Debug builds only.
        "settings_debug_simulate_call_headline", "settings_debug_call_presentation", "settings_debug_call_sim",
        "settings_debug_call_forwarding", "settings_debug_call_delay", "settings_debug_call_hang_up", "settings_debug_call_second", "settings_debug_journal", "settings_debug_notifications",
        // Not a setting: a button of the fake call's own dialog, and a step that goes once done.
        "fake_call_choose_contact", "fake_call_turn_on"
    )

    private fun idOf(name: String): Int = R.string::class.java.getField(name).getInt(null)

    @Test
    fun everySettingsRowIsInTheIndex() {
        val headline = Regex("""headline = stringResource\(R\.string\.(\w+)\)""")
        val rows = sources.listFiles().orEmpty().flatMap { file -> headline.findAll(file.readText()).map { it.groupValues[1] } }.toSet()
        assertTrue("no row found, has the folder moved?", rows.size > 40)
        val titles = SettingsIndex.map { it.title }.toSet()
        val keywords = SettingsIndex.flatMap { it.keywords }.toSet()
        val missing = rows - notSettings
        assertEquals(
            emptyList<String>(),
            missing.filter { idOf(it) !in if (it in foundByKeyword) keywords else titles }
        )
    }

    @Test
    fun styleChoicesLeadToTheirOwnRowsEvenWithTheSideMenu() {
        val styles = SettingsIndex.filter { it.page == SettingsPage.NavigationStyles }
        assertEquals(SettingsPage.Interface, SettingsPage.NavigationStyles.parent)
        assertEquals(R.string.settings_navigation_styles, styles.single { it.isPage }.title)
        val header = styles.single { it.title == R.string.settings_top_bar_style }
        val bottom = styles.single { it.title == R.string.onboarding_ready_bottom_bar }
        assertTrue(R.string.settings_top_bar_style_minimal in header.keywords)
        assertTrue(R.string.settings_top_bar_style_floating in header.keywords)
        assertTrue(R.string.settings_bottom_nav_style_floating in bottom.keywords)
        assertTrue(R.string.content_desc_dialpad in bottom.keywords)
        assertTrue(R.string.dialpad_title in bottom.keywords)
        assertTrue(bottom.requires == null && bottom.shownBy == null)
    }

    @Test
    fun noSettingIsListedTwice() {
        assertEquals(emptyList<Int>(), SettingsIndex.groupBy { it.title to it.isPage }.filterValues { it.size > 1 }.keys.map { it.first })
    }
}
