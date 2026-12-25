package auk.dialer.vroot.controller.util

import android.accounts.Account

/** The places a contact can be saved in, as the preferences and the pickers name them. */
object ContactStorage {
    const val PRIVATE = "private"
    const val LOCAL = "local"

    /** An account is told apart by type as well as name: one address can hold several kinds of account. */
    fun of(account: Account): String = "${account.type}|${account.name}"
}
