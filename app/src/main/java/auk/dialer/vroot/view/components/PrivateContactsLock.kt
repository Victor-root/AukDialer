package auk.dialer.vroot.view.components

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
        isUnlocked = false
    }

    /** False on a phone with no lock set: there is nothing to unlock with, and nothing to guard. */
    fun isAvailable(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    /** Asks for a fingerprint, face or the phone's own code, and unlocks once given. */
    fun unlock(context: Context) {
        if (!isAvailable(context)) {
            isUnlocked = true
            return
        }
        BiometricPrompt.Builder(context)
            .setTitle(context.getString(R.string.private_lock_prompt_title))
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
            .build()
            .authenticate(CancellationSignal(), context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    isUnlocked = true
                }
            })
    }
}
