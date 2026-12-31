package auk.dialer.vroot.modal.data

import android.telecom.PhoneAccountHandle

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
    val photoUri: String? = null
) {
    /** True when this row was imported by AukDialer rather than another voicemail app. */
    fun isOwnedBy(packageName: String): Boolean = sourcePackage == packageName
}

/**
 * A SIM as Android's settings show it: its slot number, the colour picked for it there
 * ([systemColor]) and the name given to it ([systemName], null when it has none). [color] and
 * [name] are those the app's settings give it instead, else the same; [key] is what those settings
 * are kept under.
 */
data class SimBadge(
    val key: String,
    val number: Int,
    val color: Int,
    val systemColor: Int,
    val systemName: String?,
    val name: String?
)

/** A line a call can go out on, with the SIM it belongs to. */
data class CallLine(val account: PhoneAccountHandle, val sim: SimBadge)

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

    /** The phone has no voicemail settings for the carrier, which is then never asked for anything. */
    CarrierSettingsMissing,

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
