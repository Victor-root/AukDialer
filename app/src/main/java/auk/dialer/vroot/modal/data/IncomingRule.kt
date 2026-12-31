package auk.dialer.vroot.modal.data

/** What becomes of a contact's calls, as set on its page. */
enum class IncomingRule {
    Ring,

    /** Declined without ringing: the carrier's voicemail takes it. */
    Voicemail,

    /** Answered and hung up at once, without ringing: no message can be left. */
    HangUp
}
