package com.thurble.editor.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import com.thurble.editor.domain.Layer
import com.thurble.editor.domain.LayerType
import com.thurble.editor.domain.ShapeKind
import com.thurble.editor.domain.TextSpec
import com.thurble.editor.domain.ThurbleProject
import kotlin.math.max
import kotlin.math.roundToInt

/** Rasterisasi layer teks & bentuk menjadi bitmap, dipakai preview GL dan ekspor FFmpeg. */
object TextRaster {
    private val typefaces = HashMap<String, Typeface>()

    fun typefaceFor(path: String?): Typeface {
        if (path == null) return Typeface.DEFAULT_BOLD
        return typefaces.getOrPut(path) {
            runCatching { Typeface.createFromFile(path) }.getOrDefault(Typeface.DEFAULT_BOLD)
        }
    }

    private class Metrics(val widthPx: Int, val heightPx: Int, val padPx: Float, val sizePx: Float,
                          val lineWidths: List<Float>, val lineHeight: Float, val ascent: Float)

    private fun basePaint(spec: TextSpec, sizePx: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = typefaceFor(spec.fontPath)
        textSize = sizePx
    }

    private fun measureInternal(spec: TextSpec, refHeightPx: Int): Metrics {
        val sizePx = (spec.sizeFrac * refHeightPx).coerceAtLeast(8f)
        val p = basePaint(spec, sizePx)
        val lines = spec.text.split("\n")
        val widths = lines.map { p.measureText(it.ifEmpty { " " }) }
        val fm = p.fontMetrics
        val lineH = fm.descent - fm.ascent
        val pad = sizePx * 0.18f + spec.strokeWidth * sizePx + (if (spec.shadow) sizePx * 0.1f else 0f)
        val w = (widths.maxOrNull() ?: 1f) + pad * 2f
        val h = lineH * lines.size + pad * 2f
        return Metrics(max(2, w.roundToInt()), max(2, h.roundToInt()), pad, sizePx, widths, lineH, fm.ascent)
    }

    /** Memperbarui rasio & lebar konten layer teks sesuai ukuran kanvas proyek. */
    fun refresh(layer: Layer, canvasW: Int, canvasH: Int): Layer {
        val spec = layer.text ?: return layer
        val m = measureInternal(spec, canvasH)
        return layer.copy(
            contentAspect = m.widthPx.toFloat() / m.heightPx.toFloat(),
            contentWidthFrac = (m.widthPx.toFloat() / canvasW).coerceIn(0.02f, 1f)
        )
    }

    fun refreshAll(project: ThurbleProject): ThurbleProject =
        project.copy(layers = project.layers.map {
            if (it.type == LayerType.TEXT) refresh(it, project.width, project.height) else it
        })

    fun renderText(spec: TextSpec, refHeightPx: Int, visibleChars: Int = Int.MAX_VALUE): Bitmap {
        val m = measureInternal(spec, refHeightPx)
        val bmp = Bitmap.createBitmap(m.widthPx, m.heightPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val fill = basePaint(spec, m.sizePx).apply {
            style = Paint.Style.FILL
            color = spec.color
            val end = spec.gradientEnd
            if (end != null) {
                shader = LinearGradient(m.padPx, 0f, m.widthPx - m.padPx, 0f, spec.color, end, Shader.TileMode.CLAMP)
            }
            if (spec.shadow) setShadowLayer(m.sizePx * 0.06f, m.sizePx * 0.03f, m.sizePx * 0.03f, 0xAA000000.toInt())
        }
        val stroke = if (spec.strokeWidth > 0f) basePaint(spec, m.sizePx).apply {
            style = Paint.Style.STROKE
            strokeWidth = spec.strokeWidth * m.sizePx * 2f
            strokeJoin = Paint.Join.ROUND
            color = spec.strokeColor
        } else null
        var remaining = visibleChars
        val lines = spec.text.split("\n")
        for ((i, line) in lines.withIndex()) {
            if (remaining <= 0) break
            val shown = if (remaining >= line.length) line else line.substring(0, remaining)
            remaining -= line.length + 1
            val x = m.padPx + ((m.widthPx - m.padPx * 2f) - m.lineWidths[i]) / 2f
            val y = m.padPx + i * m.lineHeight - m.ascent
            stroke?.let { c.drawText(shown, x, y, it) }
            c.drawText(shown, x, y, fill)
        }
        return bmp
    }

    fun renderShape(kind: ShapeKind, color: Int, sizePx: Int = 256): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        if (kind == ShapeKind.ELLIPSE) c.drawOval(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), p)
        else c.drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), p)
        return bmp
    }
}
