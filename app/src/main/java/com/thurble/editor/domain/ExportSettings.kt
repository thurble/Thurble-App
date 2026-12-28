package com.thurble.editor.domain

import kotlin.math.roundToInt

enum class ExportResolution(val label: String, val shortSide: Int) {
    P480("480p", 480), P720("720p", 720), P1080("1080p", 1080), P1440("1440p", 1440), P2160("4K", 2160)
}

enum class ExportCodec(val label: String) { H264("H.264"), H265("H.265"), VP9("VP9") }

enum class ExportFormat(val label: String, val ext: String, val mime: String) {
    MP4("MP4", "mp4", "video/mp4"),
    MOV("MOV", "mov", "video/quicktime"),
    WEBM("WebM", "webm", "video/webm"),
    GIF("GIF", "gif", "image/gif")
}

data class ExportSettings(
    val resolution: ExportResolution = ExportResolution.P1080,
    val fps: Int = 30,
    val bitrateMbps: Int = 8,
    val codec: ExportCodec = ExportCodec.H264,
    val format: ExportFormat = ExportFormat.MP4,
    val twoPass: Boolean = true
) {
    fun normalized(): ExportSettings {
        var c = codec
        var f = format
        if (f == ExportFormat.WEBM) c = ExportCodec.VP9
        if (c == ExportCodec.VP9 && f != ExportFormat.GIF) f = ExportFormat.WEBM
        return copy(
            codec = c,
            format = f,
            fps = if (fps in listOf(24, 30, 60)) fps else 30,
            bitrateMbps = bitrateMbps.coerceIn(2, 50)
        )
    }

    fun outputSize(canvasWidth: Int, canvasHeight: Int): Pair<Int, Int> {
        val s = resolution.shortSide.toFloat() / minOf(canvasWidth, canvasHeight)
        fun even(v: Float): Int = ((v.roundToInt()) / 2 * 2).coerceAtLeast(2)
        return even(canvasWidth * s) to even(canvasHeight * s)
    }
}
