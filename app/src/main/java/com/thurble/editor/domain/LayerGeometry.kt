package com.thurble.editor.domain

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Geometri bersama untuk preview GL, kotak seleksi, dan builder ekspor. Sistem koordinat: NDC kanvas (-1..1), y ke atas. */
object LayerGeometry {

    /** Ukuran konten (fraksi lebar & tinggi kanvas) dalam kanvas. */
    fun fitScale(contentAspect: Float, widthFrac: Float, canvasAspect: Float): FloatArray {
        val a = contentAspect.coerceAtLeast(0.01f)
        return if (widthFrac > 0f) {
            floatArrayOf(widthFrac, widthFrac * canvasAspect / a)
        } else if (a > canvasAspect) {
            floatArrayOf(1f, canvasAspect / a)
        } else {
            floatArrayOf(a / canvasAspect, 1f)
        }
    }

    /**
     * Affine 2D (A,B,C,D,tx,ty) yang memetakan NDC masukan ke NDC keluaran:
     * out = Ap + R*S*(s - Ap) + P di ruang layar (y ke bawah, rotasi searah jarum jam).
     */
    fun affine(
        posX: Float, posY: Float, scaleX: Float, scaleY: Float, rotDeg: Float,
        anchorX: Float, anchorY: Float, canvasAspect: Float
    ): DoubleArray {
        val w = canvasAspect.toDouble()
        val h = 1.0
        val th = rotDeg * PI / 180.0
        val c = cos(th)
        val sn = sin(th)
        // L = R * S
        val l11 = c * scaleX
        val l12 = -sn * scaleY
        val l21 = sn * scaleX
        val l22 = c * scaleY
        // D = diag(w/2, -h/2)
        val d1 = w / 2.0
        val d2 = -h / 2.0
        // M = D^-1 * L * D
        val m11 = l11
        val m12 = l12 * d2 / d1
        val m21 = l21 * d1 / d2
        val m22 = l22
        val apx = anchorX * w
        val apy = anchorY * h
        val ppx = posX * w
        val ppy = posY * h
        val tx0 = apx - (l11 * apx + l12 * apy) + ppx
        val ty0 = apy - (l21 * apx + l22 * apy) + ppy
        return doubleArrayOf(m11, m12, m21, m22, tx0 / d1, ty0 / d2)
    }

    /** Matriks 4x4 column-major untuk quad NDC. */
    fun quadMatrix(
        posX: Float, posY: Float, scaleX: Float, scaleY: Float, rotDeg: Float,
        anchorX: Float, anchorY: Float, canvasAspect: Float
    ): FloatArray {
        val a = affine(posX, posY, scaleX, scaleY, rotDeg, anchorX, anchorY, canvasAspect)
        return floatArrayOf(
            a[0].toFloat(), a[2].toFloat(), 0f, 0f,
            a[1].toFloat(), a[3].toFloat(), 0f, 0f,
            0f, 0f, 1f, 0f,
            a[4].toFloat(), a[5].toFloat(), 0f, 1f
        )
    }

    fun apply(a: DoubleArray, x: Double, y: Double): DoubleArray =
        doubleArrayOf(a[0] * x + a[1] * y + a[4], a[2] * x + a[3] * y + a[5])

    /** Empat sudut konten (TL, TR, BR, BL) dalam fraksi kanvas 0..1 (asal kiri-atas, y ke bawah). */
    fun contentCorners(layer: Layer, timeMs: Long, canvasAspect: Float): List<Pair<Float, Float>> {
        val fit = fitScale(layer.contentAspect, layer.contentWidthFrac, canvasAspect)
        val a = affine(
            layer.valueAt(AnimProp.POSITION_X, timeMs), layer.valueAt(AnimProp.POSITION_Y, timeMs),
            layer.valueAt(AnimProp.SCALE_X, timeMs), layer.valueAt(AnimProp.SCALE_Y, timeMs),
            layer.valueAt(AnimProp.ROTATION, timeMs),
            layer.valueAt(AnimProp.ANCHOR_X, timeMs), layer.valueAt(AnimProp.ANCHOR_Y, timeMs), canvasAspect
        )
        val fx = fit[0].toDouble()
        val fy = fit[1].toDouble()
        val pts = listOf(-fx to fy, fx to fy, fx to -fy, -fx to -fy)
        return pts.map { (x, y) ->
            val o = apply(a, x, y)
            (((o[0] + 1.0) / 2.0).toFloat()) to (((1.0 - o[1]) / 2.0).toFloat())
        }
    }
}
