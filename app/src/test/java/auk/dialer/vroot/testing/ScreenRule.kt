package auk.dialer.vroot.testing

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.KeyEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.unit.toSize
import androidx.core.view.children
import androidx.work.testing.WorkManagerTestInitHelper
import auk.dialer.vroot.MainActivity
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.theme.AukTheme
import java.io.File
import java.time.Duration
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.util.ReflectionHelpers

/**
 * The app's own screens, opened, read and touched as its user does: by what is written on them, or
 * told of them to someone who does not see them. After [AppRule].
 */
class ScreenRule : TestRule {
    private val compose = createEmptyComposeRule()
    private var opened: ActivityController<out ComponentActivity>? = null
    val activity: ComponentActivity get() = opened!!.get()

    /** How high the status bar and the navigation bar are, in pixels: the bench has none unless told, before a screen is opened. */
    var bars: Insets = Insets.NONE

    override fun apply(base: Statement, description: Description): Statement = compose.apply(object : Statement() {
        override fun evaluate() = try {
            ScreenThread.renew()
            ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
            base.evaluate()
        } finally {
            close()
        }
    }, description)

    /** The app's main screen, as on a phone where it was set up: opened for [intent]. */
    fun open(intent: Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)) =
        open(MainActivity::class.java, intent)

    fun <T : ComponentActivity> open(type: Class<T>, intent: Intent = Intent()) {
        close()
        if (intent.component == null) intent.setClass(app, type)
        opened = Robolectric.buildActivity(type, intent).setup()
        if (bars != Insets.NONE) showBars()
        settle()
    }

    /** Puts [content] alone on the screen, in the app's theme. */
    fun show(dark: Boolean = false, content: @Composable () -> Unit) {
        open()
        activity.setContent { AukTheme(darkTheme = dark) { content() } }
        settle()
    }

    private fun close() {
        opened?.close()
        opened = null
    }

    private fun showBars() {
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, bars.top, 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, bars.bottom)).build()
        activity.findViewById<View>(android.R.id.content).run {
            setOnApplyWindowInsetsListener { _, _ -> insets }
            requestApplyInsets()
        }
    }

    /** Draws the screen now shown at each of its frames from then on, as a phone does, and has [look] at it: for what is played over several of them. */
    fun drawEachFrame(look: (Bitmap) -> Unit = {}) {
        val whole = activity.window.decorView
        val picture = Bitmap.createBitmap(whole.width, whole.height, Bitmap.Config.ARGB_8888)
        whole.viewTreeObserver.addOnPreDrawListener {
            whole.draw(Canvas(picture))
            look(picture)
            true
        }
    }

    /** Lets what was asked end, animations and what is read in the background included. */
    fun settle(seconds: Long = 1) {
        waitForScreens()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
        // The fingers have a clock of their own, by which the next tap would make this one a double tap.
        compose.mainClock.advanceTimeBy(1000)
        val deadline = System.nanoTime() + 2_000_000_000
        while (worksInTheBackground() && System.nanoTime() < deadline) {
            Thread.sleep(1)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        }
        waitForScreens()
    }

    // With none at all it would first give one two seconds to come.
    private fun waitForScreens() {
        fun View.isScreen(): Boolean = this is ViewRootForTest || this is ViewGroup && children.any { it.isScreen() }
        if (windows().any { it.isScreen() }) compose.waitForIdle()
    }

    fun waitUntil(what: String, done: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (!done()) {
            check(System.nanoTime() < deadline) { "still waiting for: $what\n${texts()}" }
            settle()
            Thread.sleep(2)
        }
    }

    private fun SemanticsNode.words(): List<String> =
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            listOfNotNull(config.getOrNull(SemanticsProperties.EditableText)?.text) +
            config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    // Whatever the kind of its spaces, which a language may want unbreakable.
    private fun String.plain() = replace('\u00a0', ' ').replace('\u202f', ' ')
    private fun SemanticsNode.reads(label: String): Boolean = words().any { it.plain() == label.plain() }
    private fun says(label: String) = SemanticsMatcher("says \"$label\"") { it.reads(label) }

    // Every text apart, as a screen reader goes through them, and none a screen has put out of its reach.
    private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> = compose.onAllNodes(matcher, useUnmergedTree = true)
        .fetchSemanticsNodes(atLeastOneRootRequired = false).filter { node -> node.above().none { it.clears() } }

    private fun shown(matcher: SemanticsMatcher): List<SemanticsNode> {
        val front = frontWindow()
        return nodes(matcher).filter { it.isShown() && it.window() in front }.sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))
    }

    /** The window that takes the touches, a dialog or a menu before the page behind, with what only shows over it. */
    private fun frontWindow(): List<View> {
        val views = windows()
        val front = views.indexOfLast { it.isShown && (it.layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0 }
        return views.drop(front.coerceAtLeast(0))
    }

    /** All that is open, from the back to the front. */
    fun windows(): List<View> = ReflectionHelpers.callStaticMethod<Any>(Class.forName("android.view.WindowManagerGlobal"), "getInstance")
        .let { ReflectionHelpers.getField(it, "mViews") }

    private fun SemanticsNode.window(): View? = (root as? ViewRootForTest)?.view?.rootView

    private fun SemanticsNode.above(): Sequence<SemanticsNode> = generateSequence(parent) { it.parent }
    private fun SemanticsNode.clears(): Boolean = clearing.invoke(config) as Boolean
    private fun SemanticsNode.isShown(): Boolean {
        if (!layoutInfo.isPlaced) return false
        val screen = layoutInfo.coordinates.findRootCoordinates().size.toSize().toRect()
        return !boundsInRoot.isEmpty && boundsInRoot.overlaps(screen)
    }
    private fun at(node: SemanticsNode) = compose.onNode(SemanticsMatcher("what says ${node.words()}") { it.id == node.id }, useUnmergedTree = true)

    /** The whole of the front window. Compose only takes a dialog's picture from what is known as one. */
    private fun front() = at((shown(SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog)) + shown(SemanticsMatcher("a window") { it.isRoot })).first())

    /** All that can be read on the screen, from top to bottom. */
    fun texts(): List<String> = shown(SemanticsMatcher("says something") { it.words().any(String::isNotBlank) })
        .flatMap { it.words() }.filter(String::isNotBlank)

    /** The states told to someone who does not see the screen, beside what [texts] says. */
    fun states(): List<String> = shown(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)).map { it.config[SemanticsProperties.StateDescription] }

    /** What of it is written, as a picture of the screen shows it. */
    fun written(): List<String> = shown(SemanticsMatcher("has something written") { true })
        .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty() + listOfNotNull(node.config.getOrNull(SemanticsProperties.EditableText)) }.map { it.text }

    fun sees(label: String): Boolean = shown(says(label)).isNotEmpty()
    fun sees(@StringRes label: Int): Boolean = sees(app.getString(label))

    /** The texts that do not fit where they are written. */
    fun cutTexts(): List<String> = shown(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).filter { node ->
        val drawn = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(drawn)
        drawn.any { text -> text.multiParagraph.didExceedMaxLines || (0 until text.lineCount).any(text::isLineEllipsized) }
    }.flatMap { it.words() }

    /** The words cut in two by the end of a line. */
    fun brokenWords(): List<String> = shown(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).flatMap { node ->
        val drawn = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(drawn)
        drawn.flatMap { text ->
            val said = text.layoutInput.text
            (0 until text.lineCount - 1).map(text::getLineEnd).filter { said[it - 1].isLetterOrDigit() && said[it].isLetterOrDigit() }.map { said.take(it).split(" ").last() }
        }
    }

    /** The texts whose colour is too close to what is behind them, as they are drawn. Those on their way under the header are left out. */
    fun faintTexts(least: Float = 3f): List<String> {
        val picture = picture()
        val header = bars.top + 72 * activity.resources.displayMetrics.density
        return shown(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).mapNotNull { node ->
            if ((sequenceOf(node) + node.above()).any { SemanticsProperties.Disabled in it.config }) return@mapNotNull null
            if (node.config[SemanticsProperties.Text].all { it.text.isBlank() } || node.scrolls() && node.boundsInRoot.top < header) return@mapNotNull null
            val place = node.boundsInRoot.roundToIntRect().intersect(IntRect(0, 0, picture.width, picture.height))
            if (place.width < 4 || place.height < 4) return@mapNotNull null
            val seen = IntArray(place.width * place.height).also { picture.getPixels(it, 0, place.width, place.left, place.top, place.width, place.height) }
                .toList().groupingBy { it }.eachCount()
            val behind = Color(seen.maxBy { it.value }.key)
            val best = seen.keys.maxOf { contrast(Color(it), behind) }
            if (best < least) "\"${node.words().first()}\": %.1f".format(best) else null
        }
    }

    /** The buttons that stand half out of the screen where nothing scrolls, or over one another. */
    fun misplaced(): List<String> {
        fun SemanticsNode.name() = generateSequence(listOf(this)) { nodes -> nodes.flatMap { it.children }.ifEmpty { null } }.flatten()
            .flatMap { it.words() }.firstOrNull(String::isNotBlank) ?: "a button without a word"
        val buttons = shown(SemanticsMatcher("a button") { it.isButton() })
        val out = buttons.filter { !it.scrolls() && (it.boundsInRoot.size.width < it.size.width - 1 || it.boundsInRoot.size.height < it.size.height - 1) }
        val over = buttons.flatMapIndexed { index, one -> buttons.drop(index + 1).map { one to it } }.filter { (one, other) ->
            val both = one.boundsInRoot.intersect(other.boundsInRoot)
            // One may hold the other, as a row does the button at its end.
            both.width > 2 && both.height > 2 && both != one.boundsInRoot && both != other.boundsInRoot && one.scrolls() == other.scrolls()
        }
        return out.map { "\"${it.name()}\" is not whole" } + over.map { (one, other) -> "\"${one.name()}\" and \"${other.name()}\" are one over the other" }
    }

    /** What is written or drawn under the [bars] and stays there: all that scrolls is out from under the lower one once at its end, and the header may leave [onTheWayDown]. */
    fun underBars(onTheWayDown: Boolean = false): List<String> {
        val atTheEnd = listToGoDown() == null
        return shown(SemanticsMatcher("says something") { node -> node.children.isEmpty() && node.words().any(String::isNotBlank) }).filter { node ->
            // What shades the whole screen is under both, as it should.
            if (node.boundsInRoot.height >= node.window()!!.height) return@filter false
            val isUnderLower = node.boundsInRoot.bottom > node.window()!!.height - bars.bottom + 1
            if (node.scrolls()) atTheEnd && isUnderLower else isUnderLower || !onTheWayDown && node.boundsInRoot.top < bars.top - 1
        }.flatMap { it.words() }
    }

    /** Goes down the page, a screen at a time, and does [look] at each. */
    fun eachScreenful(look: () -> Unit) {
        do look() while (goDown())
    }

    /** The main list of the screen, if there is more of it below. */
    private fun listToGoDown(): SemanticsNode? {
        val list = shown(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).maxByOrNull { it.boundsInRoot.height } ?: return null
        val place = list.config[SemanticsProperties.VerticalScrollAxisRange]
        return list.takeIf { place.value() < place.maxValue() && SemanticsActions.ScrollBy in it.config }
    }

    /** Whether there was more below. */
    private fun goDown(): Boolean {
        val list = listToGoDown() ?: return false
        at(list).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, list.boundsInRoot.height * 0.8f) }
        settle()
        return true
    }

    /** Whether some text shown holds [part]. */
    fun tells(part: String): Boolean = texts().any { part in it }

    /** What says [label] once it is there, read in the background or further down as it may be. */
    private fun find(label: String, nth: Int = 0): SemanticsNode {
        waitUntil("\"$label\"") { shown(says(label)).size > nth || nth == 0 && reveal(label) }
        // What can be tapped, rather than a title that says the same.
        fun found() = shown(says(label)).partition { node -> (sequenceOf(node) + node.above()).any { it.isButton() } }.toList().flatten()[nth]
        val found = found()
        // Half out of the screen, it would be touched where it does not show.
        if (found.boundsInRoot.size == found.size.toSize() || runCatching { at(found).performScrollTo() }.isFailure) return found
        settle()
        return found()
    }

    private fun SemanticsNode.scrolls() = above().any { SemanticsProperties.VerticalScrollAxisRange in it.config || SemanticsProperties.HorizontalScrollAxisRange in it.config }
    private fun SemanticsNode.isButton() = SemanticsActions.OnClick in config

    /** Scrolls what is on the screen until [label] is, but for the pages of the tabs. */
    private fun reveal(label: String): Boolean {
        for (list in shown(hasScrollAction())) {
            if (SemanticsActions.PageRight in list.config) continue
            if (runCatching { at(list).performScrollToNode(says(label)) }.isSuccess && sees(label)) return true
            val lost = nodes(says(label)).firstOrNull { node -> node.above().any { it.id == list.id } } ?: continue
            if (runCatching { at(lost).performScrollTo() }.isSuccess && sees(label)) return true
        }
        return false
    }

    /** Whether [label] is on the page now, further down as it may be. */
    fun holds(@StringRes label: Int): Boolean = holds(app.getString(label))
    fun holds(label: String): Boolean = sees(label) || reveal(label)

    /** Whether the switch or the choice [label] is on, told by the nearest of what holds it: the switch may be beside the text. */
    fun isOn(label: String): Boolean {
        fun SemanticsNode.told(): Boolean? = config.getOrNull(SemanticsProperties.ToggleableState)?.let { it == ToggleableState.On }
            ?: config.getOrNull(SemanticsProperties.Selected) ?: children.firstNotNullOfOrNull { it.told() }
        val told = find(label).let { sequenceOf(it) + it.above() }.firstNotNullOfOrNull { it.told() }
        return checkNotNull(told) { "\"$label\" is neither a switch nor a choice" }
    }
    fun isOn(@StringRes label: Int): Boolean = isOn(app.getString(label))

    fun isEnabled(label: String): Boolean =
        find(label).let { sequenceOf(it) + it.above() }.none { SemanticsProperties.Disabled in it.config }

    /** What to touch for [word]: the button beside it when that is only the word under a round one. */
    private fun button(word: SemanticsNode): SemanticsNode {
        val around = word.parent
        if (word.isButton() || around == null || around.isButton()) return word
        return around.children.singleOrNull { it.isButton() } ?: word
    }

    /** Taps [label], the [nth] of them from the top. */
    fun tap(label: String, nth: Int = 0) {
        at(button(find(label, nth))).performClick()
        settle()
    }

    fun tap(@StringRes label: Int, nth: Int = 0) = tap(app.getString(label), nth)

    // Compose counts it on the machine's clock, and in two parts.
    private fun waitLongPress() {
        settle()
        for (part in listOf(ViewConfiguration.getLongPressTimeout() + 50L, 50L)) {
            Thread.sleep(part)
            settle()
        }
    }

    fun hold(label: String) {
        val held = at(find(label))
        held.performTouchInput { down(center) }
        waitLongPress()
        held.performTouchInput { up() }
        settle()
    }
    fun hold(@StringRes label: Int) = hold(app.getString(label))

    /** The buttons that say nothing, an icon alone, from top to bottom. */
    private fun unnamed(): List<SemanticsNode> {
        fun SemanticsNode.says(): Boolean = words().any(String::isNotBlank) || !clears() && children.any { it.says() }
        return shown(SemanticsMatcher("a button without a word") { it.isButton() && !it.says() })
    }

    /** Taps the [nth] button that says nothing, from the last one when negative. */
    fun tapUnnamed(nth: Int = 0) {
        fun place() = if (nth < 0) unnamed().size + nth else nth
        waitUntil("$nth buttons without a word") { place() in unnamed().indices }
        at(unnamed()[place()]).performClick()
        settle()
    }

    /** Taps the button that says nothing on the line of [label]. */
    fun tapBeside(label: String) {
        val line = find(label)
        val near = line.above().firstNotNullOf { around -> unnamed().filter { button -> button.above().any { it.id == around.id } }.ifEmpty { null } }
        val beside = near.minBy { abs(it.boundsInRoot.center.y - line.boundsInRoot.center.y) }
        at(beside).performClick()
        settle()
    }

    fun touch(label: String, gesture: TouchInjectionScope.() -> Unit) {
        at(find(label)).performTouchInput(gesture)
        settle()
    }

    /** Puts the [nth] slider at [value]. */
    fun slideTo(value: Float, nth: Int = 0) {
        fun sliders() = shown(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        while (sliders().size <= nth) check(goDown()) { "no slider: ${texts()}" }
        at(sliders()[nth]).performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        settle()
    }

    /** Has a screen reader do [action] on the [nth] thing that offers it. */
    fun perform(action: String, nth: Int = 0) {
        fun SemanticsNode.offered() = config.getOrNull(SemanticsActions.CustomActions).orEmpty().firstOrNull { it.label == action }
        checkNotNull(shown(SemanticsMatcher("offers $action") { it.offered() != null })[nth].offered()).action()
        settle()
    }

    /** Where [label] is on the screen. */
    fun placeOf(label: String): Offset = find(label).boundsInRoot.center
    fun placeOf(@StringRes label: Int): Offset = placeOf(app.getString(label))

    /** Where each [label] shown is, from top to bottom. */
    fun placesOf(label: String): List<Offset> = shown(says(label)).map { it.boundsInRoot.center }

    fun touchAt(place: Offset) {
        front().performTouchInput { click(place) }
        settle()
    }

    /** Slides a finger from [start] to [end], and lifts it there. */
    fun slide(start: Offset, end: Offset) {
        front().performTouchInput { down(start) }
        dragTo(start, end)
    }

    /** Holds what is at [start] until it comes off, then lets it go at [end]. */
    fun carry(start: Offset, end: Offset) {
        front().performTouchInput { down(start) }
        waitLongPress()
        dragTo(start, end)
    }

    // The screen follows each move, as it does under a real finger.
    private fun dragTo(start: Offset, end: Offset) {
        for (step in 1..10) {
            front().performTouchInput { moveTo(start + (end - start) * (step / 10f)) }
            compose.waitForIdle()
        }
        front().performTouchInput { up() }
        settle()
    }

    /** Types [text] in the [nth] field that says [label], in place of what it held. */
    fun type(label: String, text: String, nth: Int = 0) {
        val field = SemanticsMatcher("the field $label") { SemanticsActions.SetText in it.config && it.says(label) }
        waitUntil("the field \"$label\"") { shown(field).size > nth || reveal(label) }
        at(shown(field)[nth]).performTextReplacement(text)
        settle()
    }
    fun type(@StringRes label: Int, text: String, nth: Int = 0) = type(app.getString(label), text, nth)

    /** Selects from [start] to [end] in the field that holds [text], or puts the cursor there. */
    fun select(text: String, start: Int, end: Int) {
        at(shown(SemanticsMatcher("the field \"$text\"") { SemanticsActions.SetSelection in it.config && text in it.words() }).first())
            .performTextInputSelection(TextRange(start, end))
        settle()
    }

    /** Types [text] where the cursor is. */
    fun type(text: String) {
        val field = shown(SemanticsMatcher("the field with the cursor") { it.config.getOrNull(SemanticsProperties.Focused) == true && SemanticsActions.SetText in it.config }).single()
        at(field).performTextReplacement(text)
        settle()
    }

    private fun SemanticsNode.says(label: String): Boolean = reads(label) || children.any { it.says(label) }

    fun scrollTo(label: String) {
        find(label)
    }
    fun scrollTo(@StringRes label: Int) = scrollTo(app.getString(label))

    fun back() {
        val front = frontWindow().first()
        if (front == activity.window.decorView) activity.onBackPressedDispatcher.onBackPressed()
        else for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) front.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_BACK))
        settle()
    }

    /** Opens the app again for [intent], as Android does: the main screen is built anew unless asked otherwise, there is only one call screen. */
    fun reopen(intent: Intent) {
        if (activity is MainActivity && intent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP == 0) return open(intent)
        opened!!.pause().newIntent(intent).resume()
        settle()
    }

    /** Turns the phone, or otherwise has the screen built anew. */
    fun rebuild() {
        opened!!.recreate()
        settle()
    }

    /** Leaves the app and comes back to it. */
    fun leave() {
        opened!!.pause().stop()
        settle()
    }

    fun comeBack() {
        opened!!.restart().start().resume()
        settle()
    }

    /** Answers a page of Android's own the app has opened for a result. */
    fun answer(request: Intent, result: Int, data: Intent? = null) {
        shadowOf(activity).receiveResult(request, result, data)
        settle()
    }

    /** Answers what Android asks the user on the app's behalf. */
    fun answerPermissions(granted: Boolean) {
        val asked = shadowOf(activity).lastRequestedPermission
        val answer = if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        // Android takes no other request until this one is answered, which it notes by itself.
        ReflectionHelpers.setField(Activity::class.java, activity, "mHasCurrentPermissionsRequest", false)
        activity.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, IntArray(asked.requestedPermissions.size) { answer })
        settle()
    }

    /** Presses [code] on a keyboard plugged in the phone. */
    fun key(code: Int) {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) activity.dispatchKeyEvent(KeyEvent(action, code))
        settle()
    }

    /** The intents the app has sent to others since last asked. */
    fun sent(): List<Intent> = generateSequence { shadowApp.nextStartedActivity }.toList()

    /** The front window as it is drawn. */
    fun picture(): Bitmap = front().captureToImage().asAndroidBitmap()

    /** What is drawn around [place], for what is told by its look alone. */
    fun lookOf(place: Offset, width: Int, height: Int): Bitmap = picture().let { screen ->
        Bitmap.createBitmap(screen, (place.x.toInt() - width / 2).coerceIn(0, screen.width - width), (place.y.toInt() - height / 2).coerceIn(0, screen.height - height), width, height)
    }

    /** The line of [label], from side to side. */
    fun lineOf(label: String): Bitmap = lookOf(placeOf(label), activity.window.decorView.width, 60)

    /** Draws the screen in [file], to be looked at. */
    fun draw(file: File) = file.outputStream().use { picture().compress(Bitmap.CompressFormat.PNG, 90, it) }
}

// Compose keeps to itself what a screen hides from screen readers.
private val clearing = SemanticsConfiguration::class.java.methods.first { it.name.startsWith("isClearingSemantics") }

/**
 * Compose's hand on the screen's thread, made anew for each test: one that ended with work waiting would
 * leave it waiting for ever. The animations without an end are left still, or no screen would come to
 * rest. Compose's test clock does as much, but the app's screens run on a clock of their own.
 */
private object ScreenThread : InfiniteAnimationPolicy {
    fun renew() {
        val dispatcher = AndroidUiDispatcher::class.java.getDeclaredConstructor(Choreographer::class.java, Handler::class.java)
            .apply { isAccessible = true }.newInstance(Choreographer.getInstance(), Handler.createAsync(Looper.getMainLooper()))
        val main = AndroidUiDispatcher::class.java.getDeclaredField("Main\$delegate").apply { isAccessible = true }.get(null)
        checkNotNull(AndroidUiDispatcher.Main)
        main.javaClass.getDeclaredField("_value").apply { isAccessible = true }.set(main, dispatcher + dispatcher.frameClock + this)
    }

    override suspend fun <R> onInfiniteOperation(block: suspend () -> R): R = throw CancellationException("endless")
}

/** A phone where the app was set up: chosen for calls, and given all it asks for. */
fun AppRule.setUpPhone() {
    grant(
        Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG,
        Manifest.permission.READ_PHONE_STATE, Manifest.permission.CALL_PHONE, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.RECORD_AUDIO,
        Manifest.permission.SEND_SMS, Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.BLUETOOTH_CONNECT
    )
    setDefaultDialer()
    WorkManagerTestInitHelper.initializeTestWorkManager(app)
    getKoin().get<PreferenceManager>().setBoolean(PreferenceManager.KEY_ONBOARDING_SHOWN, true)
}
