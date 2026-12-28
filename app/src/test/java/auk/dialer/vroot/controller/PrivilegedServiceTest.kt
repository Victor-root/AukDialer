package auk.dialer.vroot.controller

import android.media.MediaRecorder.AudioSource
import android.os.ParcelFileDescriptor
import android.telephony.TelephonyManager
import auk.dialer.vroot.testing.app
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioRecord

/** The part of the app Shizuku runs with more rights: it records the call's own sound and reads the IMEI. */
@RunWith(RobolectricTestRunner::class)
class PrivilegedServiceTest {
    private val service = PrivilegedService(app)
    private val file = File(app.cacheDir, "call.m4a")

    /** What the microphone hears: always the same [level], or an error. */
    @Volatile private var level: Short? = 0

    @Before
    fun setUp() = ShadowAudioRecord.setSource(object : ShadowAudioRecord.AudioRecordSource {
        override fun readInDirectBuffer(buffer: ByteBuffer, sizeInBytes: Int, isBlocking: Boolean): Int {
            val heard = level ?: return -3
            Thread.sleep(1)
            val samples = buffer.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
            repeat(sizeInBytes / 2) { samples.put(it, if (it % 2 == 0) heard else 0) }
            return sizeInBytes
        }
    })

    @After
    fun tearDown() {
        service.stop()
        ShadowAudioRecord.clearSource()
    }

    private fun open() = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE)
    private fun waitUntil(what: String, done: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000
        while (!done()) { check(System.nanoTime() < deadline) { what }; Thread.sleep(2) }
    }

    @Test
    fun whatIsHeardGoesToTheFile() {
        level = 12000
        val output = open()
        assertTrue(service.start(output, AudioSource.VOICE_CALL))
        waitUntil("nothing is written") { file.length() > 4000 }
        assertTrue(service.stop())
        assertFalse("the file is let go", output.fileDescriptor.valid())
        assertTrue(file.length() > 4000)
        assertFalse("over already", service.stop())
    }

    @Test
    fun itTellsHowLoudItWasSinceLastAsked() {
        assertEquals("nothing under way", 0, service.maxAmplitude())
        level = -12000
        service.start(open(), AudioSource.VOICE_CALL)
        waitUntil("nothing is heard") { service.maxAmplitude() == 12000 }
        level = 0
        waitUntil("the loudest is never forgotten") { service.maxAmplitude() == 0 }
    }

    @Test
    fun aSecondRecordingIsRefusedAndTheFirstGoesOn() {
        service.start(open(), AudioSource.VOICE_CALL)
        val other = ParcelFileDescriptor.open(File(app.cacheDir, "other.m4a"), ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE)
        assertFalse(service.start(other, AudioSource.VOICE_CALL))
        assertFalse("the second file is let go", other.fileDescriptor.valid())
        waitUntil("the first has stopped") { file.length() > 0 }
        assertTrue(service.stop())
        assertTrue("and another may follow", service.start(open(), AudioSource.VOICE_CALL))
    }

    @Test
    fun aSourceThePhoneRefusesLeavesNothingBehind() {
        val output = open()
        assertFalse(service.start(output, 12345))
        assertFalse(output.fileDescriptor.valid())
        assertFalse(service.stop())
        assertTrue("the next one is not stuck", service.start(open(), AudioSource.VOICE_CALL))
    }

    @Test
    fun aMicrophoneThatFailsAtOnceHasRecordedNothing() {
        level = null
        assertTrue(service.start(open(), AudioSource.VOICE_CALL))
        Thread.sleep(50)
        assertFalse(service.stop())
    }

    @Test
    fun eachSimPlaceHasItsImei() {
        val telephony = shadowOf(app.getSystemService(TelephonyManager::class.java))
        telephony.setActiveModemCount(2)
        telephony.setImei(0, "356938035643809")
        telephony.setImei(1, "490154203237518")
        assertArrayEquals(arrayOf("356938035643809", "490154203237518"), service.deviceImeis())
        telephony.setImei(1, " ")
        assertArrayEquals("a place without one", arrayOf("356938035643809"), service.deviceImeis())
    }

    @Test
    @Config(sdk = [29])
    fun onAndroid10ItRecordsToo() {
        level = 500
        assertTrue(service.start(open(), AudioSource.VOICE_CALL))
        waitUntil("nothing is written") { file.length() > 0 }
        assertTrue(service.stop())
    }
}
