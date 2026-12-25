package auk.dialer.vroot.view.components

import android.os.Build
import auk.dialer.vroot.controller.journal.Journal
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import auk.dialer.vroot.R

/**
 * Whether the private contacts may be shown while some are hidden: once the phone's own lock has
 * been passed, until the app leaves the screen.
 */
object PrivateContactsLock {
    var isUnlocked by mutableStateOf(false)
        private set

    fun lock() {
        if (isUnlocked) Journal.note { "private contacts: locked" }
        isUnlocked = false
    }

    /** False on a phone with no lock set: there is nothing to unlock with, and nothing to guard. */
    fun isAvailable(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    /** Asks for a fingerprint, face or the phone's own code, and unlocks once given. */
    fun unlock(context: Context) {
        if (!isAvailable(context)) {
            Journal.note { "private contacts: shown, the phone has no lock" }
            isUnlocked = true
            return
        }
        BiometricPrompt.Builder(context)
            .setTitle(context.getString(R.string.private_lock_prompt_title))
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
                } else {
                    @Suppress("DEPRECATION")
                    setDeviceCredentialAllowed(true)
                }
            }
            .build()
            .authenticate(CancellationSignal(), context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    Journal.note { "private contacts: unlocked" }
                    isUnlocked = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) =
                    Journal.note { "private contacts: not unlocked, code $errorCode" }

                override fun onAuthenticationFailed() = Journal.note { "private contacts: finger or face not recognised" }
            })
    }
}
