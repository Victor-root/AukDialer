package auk.dialer.vroot.controller.journal

import android.content.Context
import android.content.res.Resources
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import android.view.inspector.WindowInspector
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.window.DialogWindowProvider
import auk.dialer.vroot.BuildConfig
import auk.dialer.vroot.R
import java.util.WeakHashMap
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Notes what is touched: every button of every screen, without any of them having to say so. A button is
 * named by the app's own text on it, by that text's name in the code, the same in every language. Any
 * other text (a contact, a number, what was typed) is never noted, only that there was one.
 */
object TouchWatch {
    private const val DIALOG_BUILT_MS = 350L

    private val main = Handler(Looper.getMainLooper())
    private val watched = WeakHashMap<View, Unit>()

    /** Watches [window], called [name] in the journal, and the dialogs that come over it. */
    internal fun watch(window: Window, name: String) {
        val callback = window.callback ?: return
        readLabels(window.context)
        window.callback = WatchedWindow(callback, window, name)
    }

    /** Lets [Window.Callback] go through, noting what passes. */
    private class WatchedWindow(
        private val original: Window.Callback,
        private val window: Window,
        private val name: String
    ) : Window.Callback by original {
        private val gesture = Gesture()

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            gesture.follow(event, window.decorView, name)
            return original.dispatchTouchEvent(event)
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            noteKey(event, name)
            return original.dispatchKeyEvent(event)
        }

        override fun onWindowFocusChanged(hasFocus: Boolean) {
            original.onWindowFocusChanged(hasFocus)
            Journal.note { "$name: ${if (hasFocus) "in front" else "something came over it"}" }
            if (!hasFocus) watchDialogs()
        }

        // Kotlin's delegation leaves out the methods an interface already gives a body to.
        override fun onPointerCaptureChanged(hasCapture: Boolean) = original.onPointerCaptureChanged(hasCapture)

        override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) =
            original.onProvideKeyboardShortcuts(data, menu, deviceId)
    }

    /** Looks for the dialogs just opened, which are windows of their own. */
    private fun watchDialogs() = main.postDelayed({
        WindowInspector.getGlobalWindowViews().forEach { root ->
            val dialog = root.find { it is DialogWindowProvider } as? DialogWindowProvider ?: return@forEach
            if (root in watched) return@forEach
            watched[root] = Unit
            watch(dialog.window, "dialog")
            Journal.note { "dialog opened: ${labelsIn(root)}" }
            root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) = Unit
                override fun onViewDetachedFromWindow(view: View) = Journal.note { "dialog closed" }
            })
        }
    }, DIALOG_BUILT_MS)

    /** One finger's way over a window, told once it is lifted. */
    class Gesture {
        private var from = Offset.Zero
        private var fromScreen = Offset.Zero
        private var fingers = 0

        /** [root] is the window's own view, [place] its name in the journal. */
        fun follow(event: MotionEvent, root: View, place: String) {
            if (!BuildConfig.DEBUG_TOOLS) return
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    from = Offset(event.x, event.y)
                    fromScreen = Offset(event.rawX, event.rawY)
                    fingers = 1
                }
                MotionEvent.ACTION_POINTER_DOWN -> fingers = maxOf(fingers, event.pointerCount)
                MotionEvent.ACTION_CANCEL -> Journal.note { "touch: taken over by the phone, on $place" }
                MotionEvent.ACTION_UP -> {
                    // On the screen rather than in the window, which may follow the finger.
                    val moved = Offset(event.rawX, event.rawY) - fromScreen
                    val slop = ViewConfiguration.get(root.context).scaledTouchSlop
                    val held = event.eventTime - event.downTime >= ViewConfiguration.getLongPressTimeout()
                    val what = when {
                        fingers > 1 -> "$fingers fingers"
                        maxOf(abs(moved.x), abs(moved.y)) > slop -> "swipe " + when {
                            abs(moved.x) > abs(moved.y) -> if (moved.x > 0) "right" else "left"
                            else -> if (moved.y > 0) "down" else "up"
                        }
                        else -> under(root, from)?.let { (if (held) "long press on " else "tap on ") + it } ?: return
                    }
                    Journal.note { "touch: $what, $place" }
                }
            }
        }
    }

    /** What stands under [point] of the window [root], or null for what must not be noted. */
    private fun under(root: View, point: Offset): String? = readScreens(root) { screens ->
        val node = screens.asReversed().firstNotNullOfOrNull { touchable(it, point) }
        when {
            node == null -> "no button"
            isKeypadKey(node) -> if (isKeypadNews()) "a keypad, whose keys are not told" else null
            else -> nameOf(node)
        }
    }

    // How many keys were tapped, and how fast, would already say something of what was dialed.
    private var keypadAt = 0L

    private fun isKeypadNews(): Boolean {
        val now = SystemClock.elapsedRealtime()
        return (now - keypadAt > KEYPAD_LEFT_MS).also { keypadAt = now }
    }

    private const val KEYPAD_LEFT_MS = 15_000L

    /** A key that types a digit, or takes one back. */
    private fun isKeypadKey(node: SemanticsNode): Boolean = textsOn(node).any { text ->
        text.split(' ').any { it.length == 1 && it[0] in KEYPAD } || label(text)?.contains(BACKSPACE) == true
    }

    private const val KEYPAD = "0123456789*#+"
    private const val BACKSPACE = "backspace"

    /** Has [read] go through the screens of the window [root]. One caught while it changes is not worth a crash. */
    private fun <T : String?> readScreens(root: View, read: (List<SemanticsNode>) -> T): String? = try {
        val screens = mutableListOf<RootForTest>()
        root.collect(screens)
        read(screens.map { it.semanticsOwner.unmergedRootSemanticsNode })
    } catch (e: RuntimeException) {
        "something not read, ${describe(e)}"
    }

    /** The innermost node at [point] that can be tapped. */
    private fun touchable(node: SemanticsNode, point: Offset): SemanticsNode? {
        if (!node.boundsInWindow.contains(point)) return null
        node.children.asReversed().firstNotNullOfOrNull { touchable(it, point) }?.let { return it }
        return node.takeIf(::isTouchable)
    }

    private fun isTouchable(node: SemanticsNode): Boolean = with(node.config) {
        contains(SemanticsActions.OnClick) || contains(SemanticsActions.OnLongClick) || contains(SemanticsActions.SetText)
    }

    /** The texts [button] carries, those of a button inside it left to that one. */
    private fun textsOn(button: SemanticsNode): List<String> =
        textsOf(button) + button.children.filterNot(::isTouchable).flatMap(::textsOn)

    private fun nameOf(node: SemanticsNode): String {
        val config = node.config
        if (SemanticsActions.SetText in config) return "a text field"
        val texts = textsOn(node)
        val kind = when (config.getOrNull(SemanticsProperties.Role)) {
            Role.Switch -> "switch"
            Role.Checkbox -> "checkbox"
            Role.RadioButton -> "choice"
            Role.Tab -> "tab"
            else -> "button"
        }
        // A key of a dialpad, a letter of the contacts' index, someone's initial.
        if (texts.any { it.trim().length == 1 }) return "a button whose text is not told"
        val state = listOfNotNull(
            stateOf(node)?.let { "was ${onOff(it == ToggleableState.On)}" },
            config.getOrNull(SemanticsProperties.Selected)?.let { if (it) "already selected" else null },
            if (SemanticsProperties.Disabled in config) "disabled" else null
        )
        val label = texts.firstNotNullOfOrNull(::label)
        val name = if (label != null) "the $kind $label" else "a $kind without a text of the app's own"
        return if (state.isEmpty()) name else "$name (${state.joinToString()})"
    }

    /** Whether [button] is on, told by itself or by the switch it holds. */
    private fun stateOf(button: SemanticsNode): ToggleableState? =
        button.config.getOrNull(SemanticsProperties.ToggleableState) ?: button.children.firstNotNullOfOrNull(::stateOf)

    private fun textsOf(node: SemanticsNode): List<String> =
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    /** The app's own texts found in [root], the first few, which tell which dialog it is. */
    private fun labelsIn(root: View): String? = readScreens(root) { screens ->
        val found = LinkedHashSet<String>()
        fun look(node: SemanticsNode) {
            textsOf(node).mapNotNullTo(found, ::label)
            node.children.forEach(::look)
        }
        screens.forEach(::look)
        found.take(DIALOG_LABELS).joinToString().ifEmpty { "no text of the app's own" }
    }

    private const val DIALOG_LABELS = 4

    @Volatile
    private var labels: Map<String, String> = emptyMap()
    private var labelsLanguage = ""

    private fun label(text: String): String? = labels[text]

    /**
     * Reads every text of the app in [context]'s language, with its name in the code. Android numbers
     * them in a row; what the build left out makes holes in it.
     */
    private fun readLabels(context: Context) {
        val language = context.resources.configuration.locales.toLanguageTags()
        if (language == labelsLanguage) return
        labelsLanguage = language
        thread(name = "AukJournalLabels") {
            val resources = context.resources
            val read = HashMap<String, String>()
            var id = R.string.app_name and FIRST_OF_KIND
            var holes = 0
            while (holes < LARGEST_HOLE) {
                try {
                    val text = resources.getString(id)
                    val name = resources.getResourceEntryName(id)
                    // Two texts apart in one language may be the same in another: both are told.
                    if (text.count(Char::isLetter) > 1 && '%' !in text && SIM_NAME !in name) read.merge(text, name) { one, other -> "$one/$other" }
                    holes = 0
                } catch (e: Resources.NotFoundException) {
                    holes++
                }
                id++
            }
            labels = read
        }
    }

    // Names a SIM, or a contact, may well have.
    private const val SIM_NAME = "sim_name"
    private const val FIRST_OF_KIND = 0xFFFF0000.toInt()
    private const val LARGEST_HOLE = 500

    private fun View.collect(into: MutableList<RootForTest>) {
        if (this is RootForTest) into += this
        if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).collect(into)
    }

    private fun View.find(wanted: (View) -> Boolean): View? {
        if (wanted(this)) return this
        if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).find(wanted)?.let { return it }
        return null
    }

    /** For a menu, whose window lets nothing else through. */
    internal fun noteTap(root: View, point: Offset, place: String) {
        val what = under(root, point) ?: return
        Journal.note { "touch: tap on $what, $place" }
    }

    /** The buttons of the phone itself, never what is typed on a keyboard. */
    private fun noteKey(event: KeyEvent, place: String) {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return
        if (event.isPrintingKey || !event.isSystem) return
        Journal.note { "key: ${KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_")}, $place" }
    }
}

/** Notes what is tapped in a menu, called [place] in the journal: its window is not one [TouchWatch] can stand in. */
fun Modifier.notedTouches(place: String): Modifier = if (!BuildConfig.DEBUG_TOOLS) this else composed {
    // Read from inside the menu: around it, this is the screen's.
    val view = LocalView.current
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    onPlaced { placed[0] = it }.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val lifted = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
            placed[0]?.takeIf { it.isAttached }?.let { TouchWatch.noteTap(view.rootView, it.localToWindow(lifted.position), place) }
        }
    }
}
