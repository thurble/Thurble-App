package com.thurble.editor.render

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/** Ekstraksi puncak amplitudo (dekode PCM via MediaCodec) untuk gambar waveform di timeline. */
object Waveform {
    private val cache = HashMap<String, FloatArray>()

    suspend fun peaks(path: String, durationMs: Long, buckets: Int = 240): FloatArray = withContext(Dispatchers.Default) {
        synchronized(cache) { cache[path] }?.let { return@withContext it }
        val result = runCatching { decode(path, durationMs, buckets) }.getOrDefault(FloatArray(0))
        synchronized(cache) { cache[path] = result }
        result
    }

    private fun decode(path: String, durationMsHint: Long, buckets: Int): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(path)
            var track = -1
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("audio/")) { track = i; break }
            }
            if (track < 0) return FloatArray(0)
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return FloatArray(0)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else durationMsHint * 1000L
            if (durationUs <= 0L) return FloatArray(0)
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            val peaks = FloatArray(buckets)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var guard = 0
            while (!outputDone && guard < 200000) {
                guard++
                if (!inputDone) {
                    val inIdx = c.dequeueInputBuffer(5000)
                    if (inIdx >= 0) {
                        val buf = c.getInputBuffer(inIdx)
                        val n = if (buf != null) extractor.readSampleData(buf, 0) else -1
                        if (n < 0) {
                            c.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(inIdx, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = c.dequeueOutputBuffer(info, 5000)
                if (outIdx >= 0) {
                    val out = c.getOutputBuffer(outIdx)
                    if (out != null && info.size > 0) {
                        out.position(info.offset)
                        out.limit(info.offset + info.size)
                        val shorts = out.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        var peak = 0
                        var i = 0
                        val step = 8
                        while (i < shorts.limit()) {
                            peak = max(peak, abs(shorts.get(i).toInt()))
                            i += step
                        }
                        val b = ((info.presentationTimeUs.toDouble() / durationUs) * buckets).toInt().coerceIn(0, buckets - 1)
                        peaks[b] = max(peaks[b], peak / 32768f)
                    }
                    c.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            val top = peaks.maxOrNull() ?: 0f
            if (top > 0f) for (i in peaks.indices) peaks[i] = peaks[i] / top
            return peaks
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
