package com.thurble.editor.domain

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

enum class EasingType(val label: String) {
    LINEAR("Linear"),
    EASE_IN("Ease In"),
    EASE_OUT("Ease Out"),
    EASE_IN_OUT("Ease In-Out"),
    OVERSHOOT("Overshoot"),
    CUBIC_BEZIER("Cubic Bezier"),
    SPRING("Spring")
}

data class Easing(
    val type: EasingType = EasingType.LINEAR,
    val x1: Float = 0f,
    val y1: Float = 0f,
    val x2: Float = 1f,
    val y2: Float = 1f,
    val damping: Float = 0.5f,
    val stiffness: Float = 200f
) {
    fun apply(t: Float): Float {
        val p = t.coerceIn(0f, 1f)
        return when (type) {
            EasingType.LINEAR -> p
            EasingType.SPRING -> springValue(p)
            else -> bezierValue(p)
        }
    }

    private fun bezierValue(x: Float): Float {
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        val px1 = x1.coerceIn(0f, 1f).toDouble()
        val px2 = x2.coerceIn(0f, 1f).toDouble()
        val py1 = y1.toDouble()
        val py2 = y2.toDouble()
        val cx = 3.0 * px1
        val bx = 3.0 * (px2 - px1) - cx
        val ax = 1.0 - cx - bx
        val cy = 3.0 * py1
        val by = 3.0 * (py2 - py1) - cy
        val ay = 1.0 - cy - by
        fun sx(t: Double) = ((ax * t + bx) * t + cx) * t
        fun sy(t: Double) = ((ay * t + by) * t + cy) * t
        fun dx(t: Double) = (3.0 * ax * t + 2.0 * bx) * t + cx
        val target = x.toDouble()
        var t = target
        for (i in 0 until 8) {
            val err = sx(t) - target
            if (abs(err) < 1e-7) return sy(t).toFloat()
            val d = dx(t)
            if (abs(d) < 1e-7) break
            t -= err / d
        }
        if (t < 0.0 || t > 1.0 || abs(sx(t) - target) > 1e-5) {
            var lo = 0.0
            var hi = 1.0
            t = target
            for (i in 0 until 48) {
                val v = sx(t)
                if (abs(v - target) < 1e-7) break
                if (v < target) lo = t else hi = t
                t = (lo + hi) / 2.0
            }
        }
        return sy(t).toFloat()
    }

    private fun springValue(p: Float): Float {
        if (p <= 0f) return 0f
        if (p >= 1f) return 1f
        val zeta = damping.coerceIn(0.05f, 1f).toDouble()
        val w0 = sqrt(stiffness.coerceIn(20f, 1000f).toDouble())
        fun raw(tau: Double): Double {
            return if (zeta >= 0.999) {
                1.0 - exp(-w0 * tau) * (1.0 + w0 * tau)
            } else {
                val wd = w0 * sqrt(1.0 - zeta * zeta)
                1.0 - exp(-zeta * w0 * tau) * (cos(wd * tau) + (zeta * w0 / wd) * sin(wd * tau))
            }
        }
        val tau = p.toDouble()
        val residual = 1.0 - raw(1.0)
        return (raw(tau) + residual * tau).toFloat()
    }

    companion object {
        val Linear = Easing(EasingType.LINEAR)
        val EaseIn = Easing(EasingType.EASE_IN, 0.42f, 0f, 1f, 1f)
        val EaseOut = Easing(EasingType.EASE_OUT, 0f, 0f, 0.58f, 1f)
        val EaseInOut = Easing(EasingType.EASE_IN_OUT, 0.42f, 0f, 0.58f, 1f)
        val Overshoot = Easing(EasingType.OVERSHOOT, 0.34f, 1.56f, 0.64f, 1f)

        fun cubic(x1: Float, y1: Float, x2: Float, y2: Float) =
            Easing(EasingType.CUBIC_BEZIER, x1, y1, x2, y2)

        fun springOf(damping: Float, stiffness: Float) =
            Easing(EasingType.SPRING, damping = damping, stiffness = stiffness)

        fun preset(type: EasingType): Easing = when (type) {
            EasingType.LINEAR -> Linear
            EasingType.EASE_IN -> EaseIn
            EasingType.EASE_OUT -> EaseOut
            EasingType.EASE_IN_OUT -> EaseInOut
            EasingType.OVERSHOOT -> Overshoot
            EasingType.CUBIC_BEZIER -> cubic(0.25f, 0.1f, 0.25f, 1f)
            EasingType.SPRING -> springOf(0.5f, 200f)
        }
    }
}
