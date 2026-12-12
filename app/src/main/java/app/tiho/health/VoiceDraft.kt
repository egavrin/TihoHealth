package app.tiho.health

import android.animation.ValueAnimator
import android.graphics.*
import android.media.*
import android.os.SystemClock
import android.view.*
import android.widget.*
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** The old clip remains playable until the new AAC file has a valid final sample. */
internal class VoiceDraft(private val a: MainActivity, scope: String = "dialog") {
    enum class Take {
        NEW,
        APPEND,
        REPLACE,
    }

    var recorder: MediaRecorder? = null
        private set

    var startedAt = 0L
        private set

    private var action = Take.NEW
    private lateinit var target: File
    private val segment = File(a.filesDir, "$scope-active-take.m4a")
    private val result = File(a.filesDir, "$scope-joined-take.m4a")

    var prefixPackets = 0
        private set

    init {
        // Temp files from a killed process never replace the last completed clip.
        segment.delete()
        result.delete()
        if (scope == "dialog")
            a.cacheDir
                .listFiles()
                ?.filter { it.name.startsWith("voice-tail-") }
                ?.forEach { it.delete() }
    }

    fun start(clip: File, mode: Take, limitReached: () -> Unit) {
        check(recorder == null)
        check(mode != Take.NEW || !clip.exists())
        prefixPackets = 0
        target = clip
        action = mode
        val timeLeft = if (mode == Take.APPEND) MAX_MS - duration(clip) else MAX_MS
        require(timeLeft > 1500) { a.getString(R.string.ui_save_the_recording_first_a_draft) }
        segment.delete()
        val r = MediaRecorder(a)
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(48000)
            r.setAudioEncodingBitRate(96000)
            r.setMaxDuration(timeLeft.toInt())
            r.setOnInfoListener { source, what, _ ->
                if (
                    what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED &&
                        recorder === source
                )
                    limitReached()
            }
            r.setOnErrorListener { source, _, _ -> if (recorder === source) limitReached() }
            r.setOutputFile(segment)
            r.prepare()
            r.start()
            startedAt = SystemClock.elapsedRealtime()
            recorder = r
        } catch (e: Exception) {
            r.release()
            segment.delete()
            throw e
        }
    }

    fun stop(keep: Boolean): Boolean {
        val r = recorder ?: return false
        recorder = null
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        try {
            if (!keep) return false
            // Some recorders auto-stop at the duration limit before the info callback.
            if (
                (!ok && SystemClock.elapsedRealtime() - startedAt < 1000) ||
                    duration(segment) < 150L
            ) {
                a.toast(a.getString(R.string.ui_recording_too_short_try_again))
                return false
            }
            val complete =
                if (action == Take.APPEND) {
                    prefixPackets = remux(listOf(target, segment), result)
                    check(duration(result) > duration(target))
                    result
                } else segment
            check(complete.renameTo(target))
            return true
        } catch (_: Exception) {
            a.toast(
                if (target.exists()) a.getString(R.string.ui_could_not_append_audio_the_original)
                else a.getString(R.string.ui_could_not_save_the_recording_try)
            )
            return false
        } finally {
            segment.delete()
            result.delete()
        }
    }

    fun clear() {
        stop(false)
        segment.delete()
        result.delete()
    }

    // Both files originate in our mono recorder. Reject mismatched formats before replacing either.
    suspend fun transcribe(key: String, clip: File, skip: Int): String {
        val task = currentCoroutineContext()
        task.ensureActive()
        require(skip >= 0)
        if (skip == 0) return Cloud.transcribe(key, clip) { task.ensureActive() }
        val tail = File.createTempFile("voice-tail-", ".m4a", a.cacheDir)
        return try {
            remux(listOf(clip), tail, skip)
            check(duration(tail) > 0L)
            Cloud.transcribe(key, tail) { task.ensureActive() }
        } finally {
            tail.delete()
        }
    }

    /**
     * Skip a count of encoded samples, never an approximate clock time, to avoid re-uploading a
     * prefix.
     */
    private fun remux(parts: List<File>, destination: File, skip: Int = 0): Int {
        val output = MediaMuxer(destination.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val buffer = ByteBuffer.allocateDirect(65536)
        val info = MediaCodec.BufferInfo()
        var next = 0L
        var track = -1
        var firstPart = 0
        try {
            for ((index, file) in parts.withIndex()) {
                val source = MediaExtractor()
                try {
                    source.setDataSource(file.path)
                    require(source.trackCount == 1)
                    val format = source.getTrackFormat(0)
                    require(
                        format.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC &&
                            format.getInteger(MediaFormat.KEY_SAMPLE_RATE) == 48000 &&
                            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 1
                    )
                    source.selectTrack(0)
                    if (track < 0) {
                        track = output.addTrack(format)
                        output.start()
                    }
                    if (index == 0) repeat(skip) { check(source.advance()) }
                    val start = source.sampleTime
                    check(start >= 0)
                    val base = next
                    while (true) {
                        buffer.clear()
                        val count = source.readSampleData(buffer, 0)
                        if (count < 0) break
                        val time = base + source.sampleTime - start
                        info.set(0, count, time, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                        output.writeSampleData(track, buffer, info)
                        if (index == 0) firstPart++
                        next = time + 1024L * 1000000 / 48000
                        if (!source.advance()) break
                    }
                } finally {
                    source.release()
                }
            }
            output.stop()
            return firstPart
        } finally {
            output.release()
        }
    }

    companion object {
        private const val MAX_MS = 600000L

        fun duration(file: File): Long =
            runCatching {
                    MediaMetadataRetriever().use { reader ->
                        reader.setDataSource(file.path)
                        reader
                            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: 0L
                    }
                }
                .getOrDefault(0L)

        fun stamp(ms: Long): String =
            String.format(Locale.ROOT, "%02d:%02d", ms / 60000, (ms / 1000) % 60)
    }
}

/** Sample a level only while the foreground recorder is active. Never animate a fake voice. */
internal class VoiceTrace(
    private val a: MainActivity,
    private val voice: VoiceDraft,
    private val time: TextView,
) : View(a) {
    private val brush =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Paper.pine
            strokeWidth = a.dp(3).toFloat()
            strokeCap = Paint.Cap.ROUND
        }
    private val levels = FloatArray(41)
    private val clock =
        object : Runnable {
            override fun run() {
                val r = voice.recorder ?: return
                if (!isAttachedToWindow) return
                val value = VoiceDraft.stamp(SystemClock.elapsedRealtime() - voice.startedAt)
                if (time.text.toString() != value) time.text = value
                val animate = ValueAnimator.areAnimatorsEnabled()
                if (animate) {
                    levels.copyInto(levels, 0, 1)
                    levels[levels.lastIndex] =
                        sqrt(runCatching { r.maxAmplitude }.getOrDefault(0) / 32768f)
                    invalidate()
                }
                postDelayed(this, if (animate) 100L else 500L)
            }
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post(clock)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(clock)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val step = width.toFloat() / levels.size
        val mid = height / 2f
        val calm = !ValueAnimator.areAnimatorsEnabled()
        for ((index, level) in levels.withIndex()) {
            val x = step * (index + .5f)
            val bar =
                if (calm) (1f - abs(index - 20) / 20f) * (.18f + (.09f * (index % 4))) else level
            val h = a.dp(2) + bar * (mid - a.dp(4))
            canvas.drawLine(x, mid - h, x, mid + h, brush)
        }
    }
}
