package com.thurble.editor.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import com.thurble.editor.domain.LayerType
import java.io.File
import kotlin.math.max

object MediaProbe {
    data class Info(val type: LayerType, val durationMs: Long, val aspect: Float, val hasAudio: Boolean)

    private val videoExt = setOf("mp4", "mov", "mkv", "webm", "3gp", "m4v", "avi")
    private val audioExt = setOf("mp3", "wav", "aac", "m4a", "ogg", "flac", "opus", "amr")
    private val imageExt = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif")

    fun typeOf(mime: String?, name: String): LayerType? {
        val m = mime ?: ""
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            m.startsWith("video/") || ext in videoExt -> LayerType.VIDEO
            m.startsWith("audio/") || ext in audioExt -> LayerType.AUDIO
            m.startsWith("image/") || ext in imageExt -> LayerType.IMAGE
            else -> null
        }
    }

    fun probe(file: File, type: LayerType): Info? {
        return when (type) {
            LayerType.IMAGE -> probeImage(file)
            LayerType.VIDEO, LayerType.AUDIO -> probeAv(file, type)
            else -> null
        }
    }

    private fun probeImage(file: File): Info? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var w = o.outWidth
        var h = o.outHeight
        val rot = BitmapLoader.exifRotation(file.absolutePath)
        if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
        return Info(LayerType.IMAGE, 0L, w.toFloat() / h.toFloat(), false)
    }

    private fun probeAv(file: File, type: LayerType): Info? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.absolutePath)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (type == LayerType.AUDIO) return Info(LayerType.AUDIO, dur, 1f, true)
            var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (w <= 0 || h <= 0) return null
            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
            val hasAudio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            return Info(LayerType.VIDEO, dur, w.toFloat() / h.toFloat(), hasAudio)
        } catch (e: Exception) {
            return null
        } finally {
            runCatching { r.release() }
        }
    }
}

object BitmapLoader {
    fun exifRotation(path: String): Int = runCatching {
        when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }.getOrDefault(0)

    fun decode(path: String, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val rot = exifRotation(path)
        if (rot == 0) return bmp
        val m = Matrix().apply { postRotate(rot.toFloat()) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }
}
