package auk.dialer.vroot.modal.data

data class Voicemail(
    val id: Long,
    val number: String?,
    val date: Long,
    val durationSeconds: Int,
    val isRead: Boolean,
    val hasContent: Boolean,
    val sourcePackage: String?,
    val phoneAccountId: String?,
    val contactName: String? = null,
    val photoUri: String? = null,
    /** The SIM this message arrived on, on a phone with more than one. */
    val sim: SimBadge? = null
) {
    /** True when this row was imported by AukDialer rather than another voicemail app. */
    fun isOwnedBy(packageName: String): Boolean = sourcePackage == packageName
}

/**
 * A SIM as Android's settings show it: its slot number, the colour picked for it there and the
 * name given to it, null when it has none.
 */
data class SimBadge(val number: Int, val color: Int, val name: String? = null)

/**
 * Why voicemail is or is not working, so the screen can say something more
 * useful than showing nothing at all.
 */
enum class VoicemailStatus {
    /** Set up and reachable. An empty list here really means an empty mailbox. */
    Ready,

    /** Another app holds the dialer role, so the carrier never routes us anything. */
    NotDefaultDialer,

    /** The carrier runs a protocol this app does not implement. */
    CarrierUnsupported,

    /** The carrier has not been asked for the mailbox settings yet. */
    NotProvisioned,

    /** The carrier knows the line but is still switching the mailbox on. */
    ActivationPending,

    /** The carrier answered that this line has no voicemail service. */
    ServiceRefused,

    /** The mailbox rejected the credentials the carrier itself supplied. */
    AuthenticationRejected,

    /** The mailbox could not be reached at all. */
    ServerUnreachable,
}

/** Per-SIM outcome of a manual provisioning request, surfaced in settings. */
data class VoicemailProbeResult(
    val subscriptionId: Int,
    val carrierName: String,
    val success: Boolean,
    val message: String
)
