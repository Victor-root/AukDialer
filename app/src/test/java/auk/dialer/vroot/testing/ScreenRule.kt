package auk.dialer.vroot.testing

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Looper
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import auk.dialer.vroot.MainActivity
import auk.dialer.vroot.controller.util.PreferenceManager
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import java.io.File
import java.time.Duration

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

    private fun says(label: String) = SemanticsMatcher("says \"$label\"") { label in it.words() }

    // Every text apart, as a screen reader goes through them, and none a screen has put out of its reach.
    private fun nodes(matcher: SemanticsMatcher) = compose.onAllNodes(
        SemanticsMatcher("within reach") { node -> node.above().none { it.clears() } } and matcher, useUnmergedTree = true
    ).let { all -> all.fetchSemanticsNodes(atLeastOneRootRequired = false).indices.map { all[it] } }

    private fun shown(matcher: SemanticsMatcher) = nodes(matcher).filter { it.isDisplayed() }

    private fun SemanticsNode.above(): Sequence<SemanticsNode> = generateSequence(parent) { it.parent }
    private fun SemanticsNode.clears(): Boolean = clearing.invoke(config) as Boolean

    /** All that can be read on the screen, from top to bottom. */
    fun texts(): List<String> = shown(SemanticsMatcher("says something") { it.words().any(String::isNotBlank) })
        .map { it.fetchSemanticsNode() }
        .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left })).flatMap { it.words() }.filter(String::isNotBlank)

    fun sees(label: String): Boolean = shown(says(label)).isNotEmpty()
    fun sees(@StringRes label: Int): Boolean = sees(app.getString(label))

    /** Whether some text shown holds [part]. */
    fun tells(part: String): Boolean = texts().any { part in it }

    /** What says [label] once it is there, read in the background or further down as it may be. */
    private fun find(label: String, nth: Int = 0): SemanticsNodeInteraction {
        waitUntil("\"$label\"") { shown(says(label)).size > nth || nth == 0 && reveal(label) }
        // What can be tapped, rather than a title that says the same.
        return shown(says(label)).partition { found ->
            found.fetchSemanticsNode().let { sequenceOf(it) + it.above() }.any { SemanticsActions.OnClick in it.config }
        }.toList().flatten()[nth]
    }

    /** Scrolls what is on the screen until [label] is, but for the pages of the tabs. */
    private fun reveal(label: String): Boolean {
        for (list in shown(hasScrollAction())) {
            if (SemanticsActions.PageRight in list.fetchSemanticsNode().config) continue
            if (runCatching { list.performScrollToNode(says(label)) }.isSuccess && sees(label)) return true
            val lost = nodes(says(label)).firstOrNull { node -> node.fetchSemanticsNode().above().any { it.id == list.fetchSemanticsNode().id } } ?: continue
            if (runCatching { lost.performScrollTo() }.isSuccess && sees(label)) return true
        }
        return false
    }

    /** The nearest of what holds [label] that tells its [state]: the switch may be beside the text. */
    private fun <T> state(label: String, state: SemanticsPropertyKey<T>): T? {
        fun SemanticsNode.told(): T? = config.getOrNull(state) ?: children.firstNotNullOfOrNull { it.told() }
        return find(label).fetchSemanticsNode().let { sequenceOf(it) + it.above() }.firstNotNullOfOrNull { it.told() }
    }

    /** Whether the switch or the choice [label] is on. */
    fun isOn(label: String): Boolean = when (state(label, SemanticsProperties.ToggleableState)) {
        ToggleableState.On -> true
        null -> checkNotNull(state(label, SemanticsProperties.Selected)) { "\"$label\" is neither a switch nor a choice" }
        else -> false
    }
    fun isOn(@StringRes label: Int): Boolean = isOn(app.getString(label))

    fun isEnabled(label: String): Boolean =
        find(label).fetchSemanticsNode().let { sequenceOf(it) + it.above() }.none { SemanticsProperties.Disabled in it.config }

    /** What to touch for [found]: the button beside it when that is only the word under a round one. */
    private fun button(found: SemanticsNodeInteraction): SemanticsNodeInteraction {
        fun SemanticsNode.isButton() = SemanticsActions.OnClick in config
        val word = found.fetchSemanticsNode()
        val around = word.parent
        if (word.isButton() || around == null || around.isButton()) return found
        val beside = around.children.singleOrNull { it.isButton() } ?: return found
        return nodes(SemanticsMatcher("the button beside") { it.id == beside.id }).first()
    }

    /** Taps [label], the [nth] of them from the top. */
    fun tap(label: String, nth: Int = 0) {
        button(find(label, nth)).performClick()
        settle()
    }

    fun tap(@StringRes label: Int, nth: Int = 0) = tap(app.getString(label), nth)

    fun hold(label: String) {
        val held = find(label)
        held.performTouchInput { down(center) }
        settle()
        // Compose counts it on the machine's clock.
        Thread.sleep(ViewConfiguration.getLongPressTimeout() + 50L)
        settle()
        held.performTouchInput { up() }
        settle()
    }
    fun hold(@StringRes label: Int) = hold(app.getString(label))

    fun touch(label: String, gesture: TouchInjectionScope.() -> Unit) {
        find(label).performTouchInput(gesture)
        settle()
    }

    /** Types [text] in the field that says [label], in place of what it held. */
    fun type(label: String, text: String) {
        val field = SemanticsMatcher("the field $label") { node ->
            SemanticsActions.SetText in node.config && (label in node.words() || node.children.any { it.says(label) })
        }
        waitUntil("the field \"$label\"") { shown(field).isNotEmpty() }
        shown(field).first().performTextReplacement(text)
        settle()
    }

    fun type(@StringRes label: Int, text: String) = type(app.getString(label), text)

    private fun SemanticsNode.says(label: String): Boolean = label in words() || children.any { it.says(label) }

    fun scrollTo(label: String) {
        find(label)
    }
    fun scrollTo(@StringRes label: Int) = scrollTo(app.getString(label))

    fun back() {
        activity.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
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

    /** Draws the screen in [file], to be looked at. */
    fun draw(file: File) = file.outputStream().use {
        compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, it)
    }
}

// Compose keeps to itself what a screen hides from screen readers.
private val clearing = SemanticsConfiguration::class.java.methods.first { it.name.startsWith("isClearingSemantics") }

/** A phone where the app was set up: chosen for calls, and given all it asks for. */
fun AppRule.setUpPhone() {
    grant(
        Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG,
        Manifest.permission.READ_PHONE_STATE, Manifest.permission.CALL_PHONE, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.RECORD_AUDIO,
        Manifest.permission.SEND_SMS, Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.BLUETOOTH_CONNECT
    )
    setDefaultDialer()
    getKoin().get<PreferenceManager>().setBoolean(PreferenceManager.KEY_ONBOARDING_SHOWN, true)
}
