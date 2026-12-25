package auk.dialer.vroot.controller.journal

import android.system.ErrnoException
import android.system.OsConstants

private const val FRAMES = 4
private const val CAUSES = 4

/**
 * The kinds of [error] and of its causes, with where each came from. Their messages are left out,
 * except the [plainWords] of those Android and the libraries raise about the app itself: a file or a
 * contact would be named in the others.
 */
fun describe(error: Throwable, frames: Int = FRAMES): String =
    generateSequence(error) { it.cause }.take(CAUSES).joinToString("; caused by ") { one ->
        buildString {
            append(one.javaClass.name.substringAfterLast('.'))
            when (one) {
                is ErrnoException -> append(" ").append(OsConstants.errnoName(one.errno))
                is SecurityException, is IllegalStateException, is IllegalArgumentException,
                is NullPointerException, is IndexOutOfBoundsException, is ClassCastException, is LinkageError ->
                    one.message?.let { append(" \"").append(plainWords(it.lineSequence().first().take(200))).append('"') }
            }
            append(" at ").append(frames(one, frames))
        }
    }

/** The first [count] frames, and past them the first one of the app's own code. */
private fun frames(error: Throwable, count: Int): String {
    val first = error.stackTrace.take(count)
    val own = error.stackTrace.firstOrNull(::isOwn)
    val shown = if (own == null || own in first) first else first + own
    return shown.joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
}

private fun isOwn(frame: StackTraceElement) = frame.className.startsWith("auk.dialer.vroot")

private val Address = Regex("""\b(tel|sip|sips|mailto|smsto|sms|voicemail|content|file|https?):[^\s"',)\]}]+""")
private val Quoted = Regex(""""[^"]*"|'[^']*'|“[^”]*”""")
private val Email = Regex("""[^\s@<>()]+@[^\s@<>()]+\.[^\s@<>()]+""")
private val FilePath = Regex("""(?<![\w.])/(data|storage|sdcard|mnt|document|tree)/\S+""")
private val LongNumber = Regex("""\+?\d[\d ()./-]{4,}\d""")
private val IpAddress = Regex("""\b\d{1,3}(\.\d{1,3}){3}\b""")
private val Measure = Regex("""(0|[1-9]\d{0,6})\.\d{1,8}""")

/** [text] without what could name someone: addresses, paths and long numbers. Measures are left alone. */
fun masked(text: String): String = text
    .replace(Address) { it.groupValues[1] + ":…" }
    .replace(Email, "…@…")
    .replace(IpAddress, "#")
    .replace(FilePath) { "/${it.groupValues[1]}/…" }
    .replace(LongNumber) { if (Measure.matches(it.value) || it.value.count(Char::isDigit) < 6) it.value else "#" }

/**
 * Of [message], which the app did not write, only what cannot be a name: common words, short numbers
 * and the names Android and the code give to things. The rest is left out.
 */
fun plainWords(message: String): String =
    masked(message).replace(Quoted, "…").replace(NamedFile, "…").split(' ').filter(String::isNotEmpty)
        .mapIndexed { index, word -> if (PlainWord.matches(word) || index == 0 && FirstWord.matches(word)) word else "…" }
        .joinToString(" ").replace(Repeated, "…")

/** Up to the end of the file's name, which may hold spaces. */
private val NamedFile = Regex("""\S*/.*\.\w{2,4}\b""")
private val PlainWord = Regex(
    """\(?([a-z]+|[a-z]+(_[a-z]+)+|[A-Z][A-Z_]+|\d{1,4}|[A-Za-z]*[a-z][A-Z][A-Za-z]*(\.\w+)?|(android|androidx|auk|com\.android|java|kotlin)\.[\w.$]+|…)[.,;:)]*"""
)
private val FirstWord = Regex("""[A-Z][a-z]+:?""")
private val Repeated = Regex("""…( …)+""")
