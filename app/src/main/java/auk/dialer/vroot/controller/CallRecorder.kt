package auk.dialer.vroot.controller

import android.os.Build
import auk.dialer.vroot.controller.journal.noted
import auk.dialer.vroot.controller.journal.Journal
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.core.content.ContextCompat
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.PreferenceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CallRecorder {


    private val _isRecording = MutableStateFlow(false)
    val isRecording = _isRecording.asStateFlow()

    private val _hasNoSound = MutableStateFlow(false)
    /** The recording under way has not caught a single sound yet: Android mutes it. */
    val hasNoSound = _hasNoSound.asStateFlow()

    /** Whether the recording under way caught any sound since it began. */
    private var heard = false

    private var capture: Capture? = null
    private var currentFile: File? = null

    /** The file a recording is being written to, from its first attempt, which must not be moved. */
    @Volatile
    private var writingFile: File? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** Bumped by every start() and stop(), so a source still being checked when the
     * user stops (or starts again) can tell it was superseded and back off instead
     * of resurrecting a recording the user already cancelled. */
    @Volatile
    private var attemptId = 0

    /** True from the moment start() is called until a source is confirmed, rejected
     * for good, or the attempt is superseded. isRecording alone cannot guard against
     * a second start() call: it is not set until a source is confirmed, which can
     * take a couple of seconds now that each source gets checked for real signal, so
     * a second tap in that window used to launch a second, competing attempt at the
     * same file. */
    private val _isStarting = MutableStateFlow(false)
    val isStarting = _isStarting.asStateFlow()

    /** A recording is starting or under way: the app's own capture needs the microphone. */
    fun usesMicrophone(): Boolean = _isStarting.value || _isRecording.value

    private val audioSources = listOf(
        MediaRecorder.AudioSource.VOICE_CALL,
        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
        MediaRecorder.AudioSource.VOICE_RECOGNITION,
        MediaRecorder.AudioSource.MIC
    )

    // VOICE_CALL and the other privileged sources are often accepted without throwing on
    // modern Android, but the OS mutes the captured stream instead of rejecting it
    // outright, so a started recorder is not proof of a real signal. Sampling the level
    // for a moment catches that and lets a silent source fall through to the next one,
    // the same way a thrown exception already did.
    private const val SILENCE_CHECK_WINDOW_MS = 800L
    private const val SILENCE_CHECK_POLL_MS = 100L
    private const val SILENCE_AMPLITUDE_THRESHOLD = 300

    // The microphone always picks some noise up: nothing at all for this long is a muted capture.
    private const val NO_SOUND_AFTER_MS = 3000L
    private const val NO_SOUND_POLL_MS = 500L

    /** A recording under way, whichever process captures it. */
    private interface Capture {
        /** The highest level since the previous call, null when it cannot be told. */
        fun maxAmplitude(): Int?

        /** Ends the capture. False when nothing usable was written. */
        fun stop(): Boolean
    }

    /**
     * One way to record: a source, captured by the app itself or through Shizuku. A capture whose
     * level stays at or below [silenceThreshold] is taken as muted, and null skips that check.
     */
    private class Attempt(val name: String, val silenceThreshold: Int?, val open: (File) -> Capture)

    private fun sourceName(source: Int) = when (source) {
        MediaRecorder.AudioSource.VOICE_CALL -> "VOICE_CALL"
        MediaRecorder.AudioSource.VOICE_COMMUNICATION -> "VOICE_COMMUNICATION"
        MediaRecorder.AudioSource.VOICE_RECOGNITION -> "VOICE_RECOGNITION"
        MediaRecorder.AudioSource.MIC -> "MIC"
        else -> "unknown($source)"
    }

    private fun localCapture(context: Context, source: Int, file: File): Capture {
        val instance = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            instance.setAudioSource(source)
            instance.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            instance.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            instance.setAudioEncodingBitRate(128000)
            instance.setAudioSamplingRate(44100)
            instance.setOutputFile(file.absolutePath)
            instance.prepare()
            instance.start()
        } catch (e: Exception) {
            Journal.failed(e) { "recording" }
            try { instance.reset() } catch (ignored: Exception) {
                Journal.failed(ignored) { "recording" }
            }
            try { instance.release() } catch (ignored: Exception) {
                Journal.failed(ignored) { "recording" }
            }
            throw e
        }
        return object : Capture {
            override fun maxAmplitude() = runCatching { instance.maxAmplitude }.noted { "recording" }.getOrNull()

            override fun stop(): Boolean = try {
                instance.stop()
                true
            } catch (e: Exception) {
                Journal.failed(e) { "recording" }
                false
            } finally {
                try { instance.reset() } catch (ignored: Exception) {
                    Journal.failed(ignored) { "recording" }
                }
                try { instance.release() } catch (ignored: Exception) {
                    Journal.failed(ignored) { "recording" }
                }
            }
        }
    }

    private fun privilegedCapture(remote: IPrivilegedService, source: Int, file: File): Capture {
        val output = ParcelFileDescriptor.open(
            file,
            ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
        )
        // The service holds its own copy of the descriptor once the call returns.
        val started = output.use { remote.start(it, source) }
        if (!started) error("Shizuku service refused ${sourceName(source)}")
        return object : Capture {
            override fun maxAmplitude() = runCatching { remote.maxAmplitude() }.noted { "recording" }.getOrNull()

            override fun stop() = runCatching { remote.stop() }.noted { "recording" }.getOrDefault(false)
        }
    }

    private suspend fun peakAmplitude(capture: Capture): Int {
        val deadline = System.currentTimeMillis() + SILENCE_CHECK_WINDOW_MS
        var peak = 0
        while (System.currentTimeMillis() < deadline) {
            delay(SILENCE_CHECK_POLL_MS)
            val level = capture.maxAmplitude() ?: 0
            if (level > peak) peak = level
        }
        return peak
    }

    /** Takes the level reached since the last time into [heard]. One that cannot be told counts as sound. */
    @Synchronized
    private fun listen(active: Capture): Boolean {
        if (!heard) heard = active.maxAmplitude() != 0
        return heard
    }

    /** Tells through [hasNoSound] that a recording started without a check of its level stays mute. */
    private suspend fun watchForSound(active: Capture, attempt: Int) {
        val warnAt = System.currentTimeMillis() + NO_SOUND_AFTER_MS
        while (attemptId == attempt && !listen(active)) {
            if (!_hasNoSound.value && System.currentTimeMillis() >= warnAt) {
                Journal.note { "recording: no sound at all so far, Android mutes it" }
                _hasNoSound.value = true
            }
            delay(NO_SOUND_POLL_MS)
        }
        if (attemptId == attempt) _hasNoSound.value = false
    }

    fun hasPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** Whether a recording can start: the app holds the microphone, or Shizuku captures under its own grant. */
    fun canStart(context: Context): Boolean {
        ShizukuBridge.refresh()
        return hasPermission(context) || ShizukuBridge.status.value == ShizukuBridge.Status.Ready
    }

    fun start(context: Context, label: String) {
        if (_isRecording.value || _isStarting.value) {
            Journal.note { "recording: asked for again, already ${if (_isRecording.value) "under way" else "starting"}" }
            return
        }
        if (!canStart(context)) {
            Journal.note { "recording: cannot start, neither the microphone nor Shizuku is allowed" }
            return
        }
        _isStarting.value = true

        val safeLabel = label
            .replace(Regex("[^\\p{L}\\p{N}+_-]"), "_")
            .take(40)
            .ifBlank { "call" }
        val stamp = SimpleDateFormat(FILE_STAMP_PATTERN, Locale.US).format(Date())
        val file = File(RecordingStorage.workingDirectory(context), "${safeLabel}_$stamp.m4a")
        val thisAttempt = ++attemptId
        writingFile = file

        scope.launch {
            // The call itself, captured through Shizuku when it is set up, ahead of what the app
            // can capture on its own.
            val privileged = ShizukuBridge.service()
            Journal.note { "recording: Shizuku ${ShizukuBridge.status.value}, its service ${if (privileged != null) "answers" else "is not there"}" }
            val attempts = buildList {
                // A muted capture reads exact zeros, while a live call line always carries some
                // noise, even when nobody is talking during the check.
                if (privileged != null) {
                    add(Attempt("Shizuku VOICE_CALL", silenceThreshold = 0) {
                        privilegedCapture(privileged, MediaRecorder.AudioSource.VOICE_CALL, it)
                    })
                }
                audioSources.forEach { source ->
                    val threshold = if (source == MediaRecorder.AudioSource.MIC) null else SILENCE_AMPLITUDE_THRESHOLD
                    add(Attempt(sourceName(source), threshold) { localCapture(context, source, it) })
                }
            }

            for (attempt in attempts) {
                if (attemptId != thisAttempt) return@launch

                var opened: Capture? = null
                try {
                    opened = attempt.open(file)
                    val threshold = attempt.silenceThreshold
                    if (threshold != null) {
                        val peak = peakAmplitude(opened)
                        Journal.note { "recording: ${attempt.name} peaks at $peak, taken as muted up to $threshold" }
                        if (peak <= threshold) error("no signal from ${attempt.name}")
                    }
                    if (attemptId != thisAttempt) error("superseded")

                    heard = threshold != null
                    capture = opened
                    currentFile = file
                    // Recording before no longer starting, so the microphone is never seen as released.
                    _isRecording.value = true
                    Journal.note { "recording: under way with ${attempt.name}" }
                    _isStarting.value = false
                    watchForSound(opened, thisAttempt)
                    return@launch
                } catch (e: Exception) {
                    Journal.failed(e) { "recording" }
                    opened?.stop()
                    if (file.exists()) file.delete()
                }
            }
            if (attemptId == thisAttempt) {
                _isStarting.value = false
                writingFile = null
                Journal.note { "recording: given up, no source gave any sound" }
            }
        }
    }

    /** Ends the recording and gives its file, null when there is none: one without a sound is not kept, and the user is told. */
    fun stop(context: Context): File? {
        attemptId++
        _isStarting.value = false
        _hasNoSound.value = false
        // Left out of the move to its place until the file is complete.
        try {
            val active = capture ?: run {
                _isRecording.value = false
                return null
            }
            var saved = currentFile
            val muted = !listen(active)
            if (!active.stop() || muted) {
                saved?.delete()
                saved = null
            }
            capture = null
            currentFile = null
            _isRecording.value = false
            Journal.note { "recording: ended, ${if (muted) "thrown away without a sound" else "${saved?.length() ?: 0} bytes"}" }
            if (muted) tellNoSound(context)
            if (saved != null && (!saved.exists() || saved.length() == 0L)) {
                saved.delete()
                return null
            }
            return saved
        } finally {
            writingFile = null
        }
    }

    private fun tellNoSound(context: Context) {
        val advice = if (ShizukuBridge.status.value == ShizukuBridge.Status.Ready) {
            R.string.call_recording_no_sound
        } else {
            R.string.call_recording_no_sound_shizuku
        }
        Toast.makeText(context, advice, Toast.LENGTH_LONG).show()
    }

    /** A saved call recording, as the recordings list shows it. */
    data class Recording(val stored: StoredRecording, val caller: String, val startedAt: Long, val durationMs: Long) {
        /** Tells recordings apart across every place they are kept. */
        val key: String get() = stored.uri.toString()
    }

    private const val FILE_STAMP_PATTERN = "yyyyMMdd_HHmmss"
    private const val DURATIONS_FILE = "auk_recording_durations"

    // Files are named after the caller, then the time recording started: Marie_Dupont_20261101_141502.
    private val FILE_NAME = Regex("""^(.*)_(\d{8}_\d{6})$""")

    /**
     * The saved recordings, newest first, wherever they are kept. Blocking: a recording is opened to
     * read its duration the first time it is seen at its size, which is then remembered. One still
     * being written is read again once it has grown.
     */
    fun loadRecordings(context: Context, prefs: PreferenceManager): List<Recording> {
        val stored = RecordingStorage.list(context, prefs, writingFile)
        val durations = context.getSharedPreferences(DURATIONS_FILE, Context.MODE_PRIVATE)
        val known = durations.all
        val recordings = stored.map { item ->
            val baseName = item.name.substringBeforeLast('.')
            val parts = FILE_NAME.find(baseName)
            val startedAt = parts?.groupValues?.get(2)
                ?.let { runCatching { SimpleDateFormat(FILE_STAMP_PATTERN, Locale.US).parse(it)?.time }.noted { "recording" }.getOrNull() }
                ?: item.modified
            Recording(
                stored = item,
                caller = (parts?.groupValues?.get(1) ?: baseName).replace('_', ' ').trim(),
                startedAt = startedAt,
                durationMs = known[durationKey(item)] as? Long ?: durationMsOf(context, item)
            )
        }.sortedByDescending { it.startedAt }
        // Only the recordings still there are kept.
        val current = recordings.associate { durationKey(it.stored) to it.durationMs }
        if (current != known) {
            durations.edit().clear().apply { current.forEach { (key, value) -> putLong(key, value) } }.apply()
        }
        return recordings
    }

    private fun durationKey(recording: StoredRecording) = "${recording.name}:${recording.size}"

    private fun durationMsOf(context: Context, recording: StoredRecording): Long = runCatching {
        MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(context, recording.uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        }
    }.noted { "recording" }.getOrNull() ?: 0L

    fun delete(context: Context, recording: Recording): Boolean = RecordingStorage.delete(context, recording.stored)

    fun share(context: Context, recording: Recording, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, RecordingStorage.shareUri(context, recording.stored))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(
                Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            Journal.failed(e) { "recording" }
        }
    }
}
