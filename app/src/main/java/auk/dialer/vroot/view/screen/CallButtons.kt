package auk.dialer.vroot.view.screen

import auk.dialer.vroot.controller.util.PreferenceManager

/** The buttons of the call screen above hang up, which the user can lay out in any order. */
enum class CallButton(val key: String) {
    AddCall("add"),
    MessageOrRecord("message"),
    Hold("hold"),
    Mute("mute"),
    Keypad("keypad"),
    Audio("audio");

    companion object {
        val Default: List<CallButton> = entries
    }
}

/** Buttons per row on the call screen. */
const val CallButtonsPerRow = 3

private const val KEY_CALL_BUTTON_ORDER = "call_button_order"
private const val KEY_CALL_BUTTONS_SHOW_ACTION = "call_buttons_show_action"

/**
 * The saved order. A missing or unknown button, from an older or newer version, falls back to its
 * default place, so every button always shows exactly once.
 */
fun PreferenceManager.getCallButtonOrder(): List<CallButton> {
    val saved = getString(KEY_CALL_BUTTON_ORDER, null)
        ?.split(',')
        ?.mapNotNull { key -> CallButton.entries.firstOrNull { it.key == key } }
        ?.distinct()
        .orEmpty()
    return if (saved.size == CallButton.entries.size) saved else CallButton.Default
}

fun PreferenceManager.setCallButtonOrder(order: List<CallButton>) {
    setString(KEY_CALL_BUTTON_ORDER, order.joinToString(",") { it.key })
}

/** Whether the toggle buttons show what a press will do rather than what is on now. */
fun PreferenceManager.callButtonsShowAction(): Boolean = getBoolean(KEY_CALL_BUTTONS_SHOW_ACTION, false)

fun PreferenceManager.setCallButtonsShowAction(value: Boolean) {
    setBoolean(KEY_CALL_BUTTONS_SHOW_ACTION, value)
}

fun PreferenceManager.resetCallButtons() {
    setString(KEY_CALL_BUTTON_ORDER, null)
    setBoolean(KEY_CALL_BUTTONS_SHOW_ACTION, false)
}
