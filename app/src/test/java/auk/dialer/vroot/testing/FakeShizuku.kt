package auk.dialer.vroot.testing

import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import auk.dialer.vroot.controller.IPrivilegedService
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import rikka.shizuku.Shizuku

/**
 * Shizuku as an app sees it, and what it runs for this one with its rights: [service]. Used with
 * `@Config(shadows = [FakeShizuku::class], instrumentedPackages = ["rikka.shizuku"])`.
 */
@Implements(Shizuku::class)
class FakeShizuku {
    /** The app's service run by Shizuku: a line to record from, and the numbers of the phone itself. */
    class Service : IPrivilegedService.Stub() {
        var loudness = 1000
        var refuses = false
        var imeis = arrayOf("356938035643809", "356938035643817")
        val asked = mutableListOf<String>()
        override fun destroy() = Unit
        override fun start(output: ParcelFileDescriptor, audioSource: Int): Boolean {
            asked += "start $audioSource"
            if (!refuses) ParcelFileDescriptor.AutoCloseOutputStream(output.dup()).use { it.write("the call".toByteArray()) }
            return !refuses
        }
        override fun maxAmplitude() = loudness
        override fun stop() = true.also { asked += "stop" }
        override fun deviceImeis() = imeis
    }

    companion object {
        var runs = false
        var release = 13
        var isAllowed = false
        var isRefusedForGood = false
        /** Whether what the app has it run starts at all. */
        var starts = true
        var service = Service()
        var timesAsked = 0
            private set
        var timesStarted = 0
            private set

        // The app listens once for all, and no test may take that from it.
        private val came = mutableListOf<Shizuku.OnBinderReceivedListener>()
        private val left = mutableListOf<Shizuku.OnBinderDeadListener>()
        private val answered = mutableListOf<Shizuku.OnRequestPermissionResultListener>()
        private var connection: ServiceConnection? = null

        /** As on a phone where it has just been installed, and stopped. */
        fun forget() {
            stop()
            release = 13
            isAllowed = false
            isRefusedForGood = false
            starts = true
            service = Service()
            timesAsked = 0
            timesStarted = 0
        }

        fun start() {
            runs = true
            came.toList().forEach { it.onBinderReceived() }
        }

        fun stop() {
            runs = false
            left.toList().forEach { it.onBinderDead() }
        }

        /** The user's answer to the question it asked. */
        fun answer(allowed: Boolean, code: Int = lastCode) {
            isAllowed = allowed
            answered.toList().forEach { it.onRequestPermissionResult(code, if (allowed) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED) }
        }

        /** The app's service ends by itself, Shizuku telling so. */
        fun endService() = connection!!.onServiceDisconnected(null)

        private var lastCode = 0

        @JvmStatic @Implementation
        fun addBinderReceivedListenerSticky(listener: Shizuku.OnBinderReceivedListener) {
            came += listener
            if (runs) listener.onBinderReceived()
        }

        @JvmStatic @Implementation
        fun addBinderDeadListener(listener: Shizuku.OnBinderDeadListener) { left += listener }

        @JvmStatic @Implementation
        fun addRequestPermissionResultListener(listener: Shizuku.OnRequestPermissionResultListener) { answered += listener }

        @JvmStatic @Implementation
        fun removeRequestPermissionResultListener(listener: Shizuku.OnRequestPermissionResultListener): Boolean = answered.remove(listener)

        @JvmStatic @Implementation
        fun pingBinder(): Boolean = runs

        @JvmStatic @Implementation
        fun isPreV11(): Boolean = release < 11

        @JvmStatic @Implementation
        fun getVersion(): Int = running { release }

        @JvmStatic @Implementation
        fun getUid(): Int = running { 2000 }

        @JvmStatic @Implementation
        fun checkSelfPermission(): Int = running { if (isAllowed) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED }

        @JvmStatic @Implementation
        fun shouldShowRequestPermissionRationale(): Boolean = running { isRefusedForGood }

        @JvmStatic @Implementation
        fun requestPermission(code: Int) = running {
            lastCode = code
            timesAsked++
            Unit
        }

        @JvmStatic @Implementation
        fun bindUserService(args: Shizuku.UserServiceArgs, connection: ServiceConnection) = running {
            timesStarted++
            this.connection = connection
            if (starts) connection.onServiceConnected(null, service)
        }

        private fun <T> running(answer: () -> T): T {
            check(runs) { "binder haven't been received" }
            return answer()
        }
    }
}
