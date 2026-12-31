package auk.dialer.vroot.controller.journal

import auk.dialer.vroot.controller.util.PreferenceManager

// What follows these is a contact, a number or a SIM.
private val OfSomeone = listOf(
    "last_used_number_", "favorite_number_", PreferenceManager.CONTACT_SIM_PREFIX, PreferenceManager.CONTACT_INCOMING_PREFIX, "favorite_email_",
    PreferenceManager.CONTACT_BACKGROUND_NUMBER_PREFIX, PreferenceManager.CONTACT_BACKGROUND_PREFIX, "sim_name_"
)

// The only settings kept as text that hold nothing of the user's.
private val PlainTexts = setOf(
    PreferenceManager.KEY_BOTTOM_NAV_ORDER, PreferenceManager.KEY_BOTTOM_NAV_HIDDEN
)

/** A setting as the journal tells it: its value when that is a switch or a choice, else only that there is one. */
fun setting(key: String, value: Any?): String {
    val someone = OfSomeone.firstOrNull(key::startsWith)
    val name = if (someone != null) "$someone…" else key
    val shown = when {
        value == null -> "removed"
        someone == null && (value is Boolean || value is Number || key in PlainTexts) -> value.toString()
        value is String && value.isEmpty() -> "empty"
        else -> "set"
    }
    return "$name=$shown"
}
