package auk.dialer.vroot.testing

import android.media.MediaRecorder
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowMediaRecorder
import java.io.File

/** A microphone, and the sources a phone may refuse or mute. Used with `@Config(shadows = [FakeRecorder::class])`. */
@Implements(MediaRecorder::class)
class FakeRecorder : ShadowMediaRecorder() {
    @Implementation
    override fun start() {
        val source = audioSource
        tried += source
        if (source in refused) throw IllegalStateException("refused")
        super.start()
        File(outputPath).writeText("audio of $source")
    }

    @Implementation
    override fun stop() {
        if (failsToStop) throw RuntimeException("stop failed")
        super.stop()
        stopped++
    }

    @Implementation
    fun getMaxAmplitude(): Int = loudness[audioSource] ?: 0

    companion object {
        val tried = mutableListOf<Int>()
        val refused = mutableSetOf<Int>()
        val loudness = mutableMapOf<Int, Int>()
        var failsToStop = false
        var stopped = 0

        fun forget() {
            tried.clear()
            refused.clear()
            loudness.clear()
            failsToStop = false
            stopped = 0
        }
    }
}
