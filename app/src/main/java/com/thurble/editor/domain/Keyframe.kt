package com.thurble.editor.domain

enum class AnimProp(val label: String, val default: Float, val min: Float, val max: Float) {
    POSITION_X("Position X", 0f, -1.5f, 1.5f),
    POSITION_Y("Position Y", 0f, -1.5f, 1.5f),
    SCALE_X("Scale X", 1f, 0.05f, 6f),
    SCALE_Y("Scale Y", 1f, 0.05f, 6f),
    ROTATION("Rotation", 0f, -360f, 360f),
    OPACITY("Opacity", 1f, 0f, 1f),
    CORNER_RADIUS("Corner Radius", 0f, 0f, 0.5f),
    BLUR("Blur", 0f, 0f, 1f),
    ANCHOR_X("Anchor X", 0f, -0.5f, 0.5f),
    ANCHOR_Y("Anchor Y", 0f, -0.5f, 0.5f),
    VOLUME("Volume", 1f, 0f, 2f)
}

data class Keyframe(
    val timeMs: Long,
    val value: Float,
    val easing: Easing = Easing.Linear
)

object KeyframeInterpolator {

    fun valueAt(keyframes: List<Keyframe>, timeMs: Long, default: Float): Float {
        if (keyframes.isEmpty()) return default
        val first = keyframes.first()
        val last = keyframes.last()
        if (timeMs <= first.timeMs) return first.value
        if (timeMs >= last.timeMs) return last.value
        var lo = 0
        var hi = keyframes.size - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (keyframes[mid].timeMs <= timeMs) lo = mid else hi = mid
        }
        val a = keyframes[lo]
        val b = keyframes[hi]
        val span = b.timeMs - a.timeMs
        if (span <= 0L) return b.value
        val p = (timeMs - a.timeMs).toFloat() / span.toFloat()
        val e = a.easing.apply(p)
        return a.value + (b.value - a.value) * e
    }

    fun upsert(keyframes: List<Keyframe>, kf: Keyframe): List<Keyframe> {
        val out = keyframes.filter { it.timeMs != kf.timeMs }.toMutableList()
        out.add(kf)
        out.sortBy { it.timeMs }
        return out
    }

    fun remove(keyframes: List<Keyframe>, timeMs: Long): List<Keyframe> =
        keyframes.filter { it.timeMs != timeMs }

    fun findNear(keyframes: List<Keyframe>, timeMs: Long, toleranceMs: Long): Keyframe? =
        keyframes.minByOrNull { kotlin.math.abs(it.timeMs - timeMs) }
            ?.takeIf { kotlin.math.abs(it.timeMs - timeMs) <= toleranceMs }

    fun nextTime(keyframes: List<Keyframe>, timeMs: Long): Long? =
        keyframes.firstOrNull { it.timeMs > timeMs }?.timeMs

    fun previousTime(keyframes: List<Keyframe>, timeMs: Long): Long? =
        keyframes.lastOrNull { it.timeMs < timeMs }?.timeMs

    /** Titik (waktu, nilai) untuk aproksimasi linear per-segmen; dipakai builder ekspor. */
    fun samplePoints(keyframes: List<Keyframe>, samplesPerCurvedSegment: Int = 8): List<Pair<Long, Float>> {
        if (keyframes.isEmpty()) return emptyList()
        val pts = ArrayList<Pair<Long, Float>>()
        pts.add(keyframes[0].timeMs to keyframes[0].value)
        for (i in 0 until keyframes.size - 1) {
            val a = keyframes[i]
            val b = keyframes[i + 1]
            val n = if (a.easing.type == EasingType.LINEAR) 1 else samplesPerCurvedSegment
            for (s in 1..n) {
                val p = s.toFloat() / n
                val t = a.timeMs + ((b.timeMs - a.timeMs) * p).toLong()
                val v = a.value + (b.value - a.value) * a.easing.apply(p)
                pts.add(t to v)
            }
        }
        return pts
    }
}
