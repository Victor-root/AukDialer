package auk.dialer.vroot.view.screen

import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.ScreenRule
import auk.dialer.vroot.testing.openSettings
import auk.dialer.vroot.testing.setUpPhone
import auk.dialer.vroot.view.screen.settings.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The texts of each language on a narrow phone. */
@RunWith(ParameterizedRobolectricTestRunner::class)
class TextFitTest(private val language: String) {
    @get:Rule(order = 0) val auk = AppRule()
    @get:Rule(order = 1) val screen = ScreenRule()

    @Before
    fun setUp() {
        RuntimeEnvironment.setQualifiers("$language-w360dp-h740dp-xhdpi")
        auk.setUpPhone()
    }

    @Test
    fun everySettingIsWrittenInFull() {
        val cut = mutableListOf<String>()
        for (page in SettingsPage.entries) {
            screen.openSettings(page)
            screen.eachScreenful { cut += screen.cutTexts().map { "$page: $it" } }
        }
        assertEquals(emptyList<String>(), cut.distinct() - LEFT_TO_SHORTEN)
    }

    companion object {
        // The title of the page, in Russian.
        private const val LEFT_TO_SHORTEN = "Backup: Резервное копирование и восстановление"

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages() = listOf("en-rUS", "fr-rFR", "de-rDE", "es-rES", "pl-rPL", "ru-rRU")
    }
}
