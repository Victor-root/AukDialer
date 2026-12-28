package auk.dialer.vroot.testing

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.KeyEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.toSize
import androidx.work.testing.WorkManagerTestInitHelper
import auk.dialer.vroot.MainActivity
import auk.dialer.vroot.controller.util.PreferenceManager
import java.io.File
import java.time.Duration
import kotlin.coroutines.cancellation.CancellationException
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
        opened = Robolectric.buildActivity(type, intent.setClass(app, type)).setup()
        settle()
    }

    private fun close() {
        opened?.close()
        opened = null
    }

    /** Lets what was asked end, animations included. */
    fun settle() {
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        // The fingers have a clock of their own, by which the next tap would make this one a double tap.
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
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
        val windows = Class.forName("android.view.WindowManagerGlobal").let { ReflectionHelpers.callStaticMethod<Any>(it, "getInstance") }
        val views = ReflectionHelpers.getField<List<View>>(windows, "mViews")
        val front = views.indexOfLast { it.isShown && (it.layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0 }
        return views.drop(front.coerceAtLeast(0))
    }
    private fun SemanticsNode.window(): View? = (root as? ViewRootForTest)?.view?.rootView

    private fun SemanticsNode.above(): Sequence<SemanticsNode> = generateSequence(parent) { it.parent }
    private fun SemanticsNode.clears(): Boolean = clearing.invoke(config) as Boolean
    private fun SemanticsNode.isShown(): Boolean {
        if (!layoutInfo.isPlaced) return false
        val screen = layoutInfo.coordinates.findRootCoordinates().size.toSize().toRect()
        return !boundsInRoot.isEmpty && boundsInRoot.overlaps(screen)
    }
    private fun at(node: SemanticsNode) = compose.onNode(SemanticsMatcher("what says ${node.words()}") { it.id == node.id }, useUnmergedTree = true)

    /** The whole of the front window. */
    private fun front() = at(shown(SemanticsMatcher("a window") { it.isRoot }).last())

    /** All that can be read on the screen, from top to bottom. */
    fun texts(): List<String> = shown(SemanticsMatcher("says something") { it.words().any(String::isNotBlank) })
        .flatMap { it.words() }.filter(String::isNotBlank)

    fun sees(label: String): Boolean = shown(says(label)).isNotEmpty()
    fun sees(@StringRes label: Int): Boolean = sees(app.getString(label))

    /** Whether some text shown holds [part]. */
    fun tells(part: String): Boolean = texts().any { part in it }

    /** What says [label] once it is there, read in the background or further down as it may be. */
    private fun find(label: String, nth: Int = 0): SemanticsNode {
        waitUntil("\"$label\"") { shown(says(label)).size > nth || nth == 0 && reveal(label) }
        // What can be tapped, rather than a title that says the same.
        return shown(says(label)).partition { node -> (sequenceOf(node) + node.above()).any { it.isButton() } }.toList().flatten()[nth]
    }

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

    /** The nearest of what holds [label] that tells its [state]: the switch may be beside the text. */
    private fun <T> state(label: String, state: SemanticsPropertyKey<T>): T? {
        fun SemanticsNode.told(): T? = config.getOrNull(state) ?: children.firstNotNullOfOrNull { it.told() }
        return find(label).let { sequenceOf(it) + it.above() }.firstNotNullOfOrNull { it.told() }
    }

    /** Whether the switch or the choice [label] is on. */
    fun isOn(label: String): Boolean = when (state(label, SemanticsProperties.ToggleableState)) {
        ToggleableState.On -> true
        null -> checkNotNull(state(label, SemanticsProperties.Selected)) { "\"$label\" is neither a switch nor a choice" }
        else -> false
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
        val beside = line.above().firstNotNullOf { around -> unnamed().singleOrNull { button -> button.above().any { it.id == around.id } } }
        at(beside).performClick()
        settle()
    }

    fun touch(label: String, gesture: TouchInjectionScope.() -> Unit) {
        at(find(label)).performTouchInput(gesture)
        settle()
    }

    /** Puts the [nth] slider at [value]. */
    fun slideTo(value: Float, nth: Int = 0) {
        at(shown(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))[nth]).performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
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

    /** Hands [intent] to the screen already open. */
    fun reopen(intent: Intent) {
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
