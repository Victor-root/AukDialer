package auk.dialer.vroot.testing

import android.app.KeyguardManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import java.util.concurrent.Executor
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

/** The phone's own lock, and what it is answered. Used with `@Config(shadows = [FakePhoneLock::class])`. */
@Implements(BiometricPrompt::class)
class FakePhoneLock {
    @Implementation
    fun authenticate(cancel: CancellationSignal, executor: Executor, callback: BiometricPrompt.AuthenticationCallback) {
        asked++
        waiting = callback
    }

    companion object {
        /** How many times it was asked for. */
        var asked = 0
            private set
        private var waiting: BiometricPrompt.AuthenticationCallback? = null

        /** Puts a lock on the phone, not asked for yet. */
        fun install() {
            asked = 0
            waiting = null
            setLocked(true)
        }

        fun takeOff() = setLocked(false)

        private fun setLocked(secure: Boolean) = shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(secure)

        fun open() = waiting!!.onAuthenticationSucceeded(Shadow.newInstanceOf(BiometricPrompt.AuthenticationResult::class.java))
        fun refuse() = waiting!!.run {
            onAuthenticationFailed()
            onAuthenticationError(BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, "")
        }
    }
}
