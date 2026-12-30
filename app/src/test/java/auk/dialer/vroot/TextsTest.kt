package auk.dialer.vroot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.NodeList
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The app's texts, as they are written in each of its languages. */
class TextsTest {
    private val folder = File("src/main/res")
    private val languages = folder.list().orEmpty().filter { File(folder, "$it/strings.xml").exists() && it != "values" }

    /** Each text of [file] by its name, those with several forms or lines one by one. */
    private fun read(file: String): Map<String, String> = buildMap {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(folder, file)).documentElement
        fun NodeList.elements() = (0 until length).map(::item).filterIsInstance<Element>()
        for (text in root.childNodes.elements()) {
            val name = text.getAttribute("name")
            if (text.tagName == "string") put(name, text.textContent)
            text.childNodes.elements().forEachIndexed { index, form ->
                if (form.tagName == "item") put("$name#${form.getAttribute("quantity").ifEmpty { "$index" }}", form.textContent)
            }
        }
    }
    private val english = read("values/strings.xml")
    private val written = languages.associateWith { read("$it/strings.xml") }

    /** What [wrong] says of each text, in each language, where it says something. */
    private fun faults(texts: Map<String, Map<String, String>> = written, wrong: (language: String, name: String, text: String) -> String?): List<String> =
        texts.flatMap { (language, all) -> all.mapNotNull { (name, text) -> wrong(language, name, text)?.let { "$language $name: $it" } } }

    @Test
    fun supportedLanguagesBesideEnglish() {
        assertEquals(setOf("values-fr-rFR", "values-de-rDE", "values-es-rES", "values-pl-rPL", "values-ru-rRU",
            "values-zh-rCN", "values-b+zh+Hant"), languages.toSet())
        assertTrue("${english.size}", english.size > 800)
    }

    @Test
    fun everyTextIsInEveryLanguage() {
        // Told of nowhere but in a preview: a made-up name.
        val names = english.keys.map { it.substringBefore('#') }.toSet() - "settings_call_background_preview_caller"
        for ((language, texts) in written) {
            val there = texts.keys.map { it.substringBefore('#') }.toSet()
            assertEquals("$language lacks", emptySet<String>(), names - there)
            assertEquals("$language has for nothing", emptySet<String>(), there - names)
        }
    }

    @Test
    fun whatIsFilledInIsTheSameInEveryLanguage() {
        val filled = Regex("""%(?:\d\$)?\d*[a-zA-Z%]""")
        fun String.toFill() = filled.findAll(this).map { it.value }.sorted().toList()
        assertEquals(emptyList<String>(), faults { _, name, text ->
            val original = english[name] ?: english["${name.substringBefore('#')}#other"].orEmpty()
            "$text / $original".takeIf { text.toFill() != original.toFill() }
        })
    }

    @Test
    fun noTextIsLeftInEnglish() {
        val words = Regex("""\p{L}{3,}""")
        assertEquals(emptyList<String>(), faults { _, name, text ->
            text.takeIf { it == english[name] && words.findAll(it).count() >= 3 && name != "about_copyright" }
        })
    }

    @Test
    fun theUserIsSpokenToFormally() {
        val familiar = mapOf(
            "values-fr-rFR" to """tu|te|toi|ton|ta|tes|tien\w*|t’""",
            "values-de-rDE" to """du|dich|dir|dein\w{0,2}|euch|eure\w?""",
            "values-es-rES" to """tú|tu|tus|te|ti|contigo|tuy\w+""",
            "values-pl-rPL" to """ty|ci|cię|ciebie|tobie|tobą|tw[oó]j\w*""",
            "values-ru-rRU" to """ты|тебя|тебе|тобой|тво\w+"""
        ).mapValues { (_, words) -> Regex("""(?<![\p{L}-])(?:$words)(?!\p{L})""", RegexOption.IGNORE_CASE) } +
            // Written without spaces between the words.
            listOf("values-zh-rCN", "values-b+zh+Hant").associateWith { Regex("你") }
        assertEquals(emptyList<String>(), faults(written.filterKeys(familiar::containsKey)) { language, _, text -> text.takeIf { familiar.getValue(language).containsMatchIn(it) } })
    }

    @Test
    fun theTextsAreCleanlyWritten() {
        assertEquals(emptyList<String>(), faults(written + ("values" to english)) { language, _, text ->
            when {
                '—' in text -> "a long dash"
                "..." in text -> "three dots instead of …"
                text != text.trim() -> "a space at an end"
                "  " in text -> "two spaces"
                language != "values" && '\'' in text -> "a straight apostrophe"
                language == "values-fr-rFR" && Regex("""\p{L}[!?:;]""").containsMatchIn(text) && "://" !in text -> "no space before a double sign: $text"
                else -> null
            }
        })
    }

    @Test
    fun theTextsOfTheTestBuildsAreInEnglishAndFrenchAlone() {
        val debug = read("values/strings_debug.xml")
        assertEquals(debug.keys, read("values-fr-rFR/strings_debug.xml").keys)
        assertTrue("none is among those of everyone", (debug.keys intersect english.keys).isEmpty())
        assertEquals(listOf("values", "values-fr-rFR"), folder.list().orEmpty().filter { File(folder, "$it/strings_debug.xml").exists() }.sorted())
    }
}
