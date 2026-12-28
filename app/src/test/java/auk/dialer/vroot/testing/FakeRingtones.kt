package auk.dialer.vroot.testing

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

/** The ringtones the app plays. For `@Config(shadows = [FakeRingtones::class, FakeRingtone::class])`. */
@Implements(RingtoneManager::class)
class FakeRingtones {
    companion object {
        /** What was asked for last, whether it still plays, and what stands in the way of the next. */
        var last: FakeRingtone? = null
        var failure: RuntimeException? = null

        @Implementation
        @JvmStatic
        fun getRingtone(context: Context, uri: Uri): Ringtone {
            failure?.let { throw it }
            return Shadow.newInstanceOf(Ringtone::class.java).also { last = Shadow.extract<FakeRingtone>(it).apply { this.uri = uri } }
        }
    }
}

@Implements(Ringtone::class)
class FakeRingtone {
    var uri: Uri? = null
    var playing = false
        private set
    var loops = false
        private set
    var usage = 0
        private set

    @Implementation fun play() { playing = true }
    @Implementation fun stop() { playing = false }
    @Implementation fun setLooping(on: Boolean) { loops = on }
    @Implementation fun setAudioAttributes(attributes: AudioAttributes) { usage = attributes.usage }
}
