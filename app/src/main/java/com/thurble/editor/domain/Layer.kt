package com.thurble.editor.domain

import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

enum class LayerType {
    VIDEO, IMAGE, AUDIO, TEXT, SHAPE;

    val isVisual: Boolean get() = this != AUDIO
    val isMedia: Boolean get() = this == VIDEO || this == AUDIO
}

enum class ShapeKind { RECTANGLE, ELLIPSE }

enum class TextPreset(val label: String) {
    NONE("Tanpa"), TYPEWRITER("Typewriter"), BOUNCE("Bounce"), WAVE("Wave")
}

data class EffectInstance(
    val id: String = newId(),
    val effectId: String,
    val enabled: Boolean = true,
    val params: Map<String, Float> = emptyMap(),
    val file: String? = null
)

data class TextSpec(
    val text: String = "Teks",
    val fontPath: String? = null,
    val sizeFrac: Float = 0.07f,
    val color: Int = 0xFFFFFFFF.toInt(),
    val strokeColor: Int = 0xFF000000.toInt(),
    val strokeWidth: Float = 0f,
    val shadow: Boolean = false,
    val gradientEnd: Int? = null,
    val preset: TextPreset = TextPreset.NONE
)

data class Layer(
    val id: String = newId(),
    val name: String,
    val type: LayerType,
    val sourcePath: String? = null,
    val startMs: Long = 0L,
    val durationMs: Long = 3000L,
    val sourceInMs: Long = 0L,
    val sourceDurationMs: Long = 0L,
    val speed: Float = 1f,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val colorArgb: Int = 0xFF5B9BF0.toInt(),
    val contentAspect: Float = 9f / 16f,
    val contentWidthFrac: Float = 0f,
    val hasAudio: Boolean = false,
    val base: Map<AnimProp, Float> = emptyMap(),
    val tracks: Map<AnimProp, List<Keyframe>> = emptyMap(),
    val effects: List<EffectInstance> = emptyList(),
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val beats: List<Long> = emptyList(),
    val text: TextSpec? = null,
    val shape: ShapeKind? = null,
    val shapeColor: Int = 0xFF34D1B3.toInt()
) {
    val endMs: Long get() = startMs + durationMs

    fun isActiveAt(timeMs: Long): Boolean = timeMs >= startMs && timeMs < endMs

    fun baseValue(prop: AnimProp): Float = base[prop] ?: prop.default

    fun hasKeyframes(prop: AnimProp): Boolean = !tracks[prop].isNullOrEmpty()

    fun valueAt(prop: AnimProp, projectTimeMs: Long): Float {
        val kfs = tracks[prop]
        val b = baseValue(prop)
        if (kfs.isNullOrEmpty()) return b
        return KeyframeInterpolator.valueAt(kfs, projectTimeMs - startMs, b)
    }

    fun volumeAt(projectTimeMs: Long): Float {
        val local = projectTimeMs - startMs
        var v = valueAt(AnimProp.VOLUME, projectTimeMs)
        if (fadeInMs > 0 && local < fadeInMs) v *= (local.toFloat() / fadeInMs).coerceIn(0f, 1f)
        val remaining = durationMs - local
        if (fadeOutMs > 0 && remaining < fadeOutMs) v *= (remaining.toFloat() / fadeOutMs).coerceIn(0f, 1f)
        return v.coerceAtLeast(0f)
    }

    /** Menulis nilai properti: jika properti sudah punya keyframe dan autoKey, nilai disimpan sebagai keyframe di waktu itu. */
    fun withValue(prop: AnimProp, projectTimeMs: Long, value: Float, autoKey: Boolean = true): Layer {
        val v = value.coerceIn(prop.min, prop.max)
        val kfs = tracks[prop]
        if (autoKey && !kfs.isNullOrEmpty()) {
            val local = (projectTimeMs - startMs).coerceIn(0L, durationMs)
            val existing = kfs.firstOrNull { it.timeMs == local }
            val kf = Keyframe(local, v, existing?.easing ?: Easing.Linear)
            return copy(tracks = tracks + (prop to KeyframeInterpolator.upsert(kfs, kf)))
        }
        return copy(base = base + (prop to v))
    }

    fun withKeyframeAt(prop: AnimProp, projectTimeMs: Long, easing: Easing = Easing.Linear): Layer {
        val local = (projectTimeMs - startMs).coerceIn(0L, durationMs)
        val value = valueAt(prop, projectTimeMs)
        val kfs = tracks[prop].orEmpty()
        val existing = kfs.firstOrNull { it.timeMs == local }
        val kf = Keyframe(local, value, existing?.easing ?: easing)
        return copy(tracks = tracks + (prop to KeyframeInterpolator.upsert(kfs, kf)))
    }

    fun withoutKeyframeAt(prop: AnimProp, localMs: Long): Layer {
        val kfs = KeyframeInterpolator.remove(tracks[prop].orEmpty(), localMs)
        return if (kfs.isEmpty()) copy(tracks = tracks - prop) else copy(tracks = tracks + (prop to kfs))
    }

    fun withEasingAt(prop: AnimProp, localMs: Long, easing: Easing): Layer {
        val kfs = tracks[prop].orEmpty()
        if (kfs.none { it.timeMs == localMs }) return this
        return copy(tracks = tracks + (prop to kfs.map { if (it.timeMs == localMs) it.copy(easing = easing) else it }))
    }
}

object LayerOps {
    const val MIN_DURATION_MS = 100L

    fun moved(l: Layer, newStartMs: Long): Layer = l.copy(startMs = newStartMs.coerceAtLeast(0L))

    private fun shiftKeyframes(kfs: List<Keyframe>, delta: Long, base: Float): List<Keyframe> {
        if (kfs.isEmpty() || delta == 0L) return kfs
        if (delta > 0L) return kfs.map { it.copy(timeMs = it.timeMs + delta) }
        val cut = -delta
        val vAtCut = KeyframeInterpolator.valueAt(kfs, cut, base)
        val seg = kfs.lastOrNull { it.timeMs <= cut }
        val rest = kfs.filter { it.timeMs > cut }.map { it.copy(timeMs = it.timeMs - cut) }
        return listOf(Keyframe(0L, vAtCut, seg?.easing ?: Easing.Linear)) + rest
    }

    private fun shiftTracks(l: Layer, delta: Long): Map<AnimProp, List<Keyframe>> =
        l.tracks.mapValues { (p, k) -> shiftKeyframes(k, delta, l.baseValue(p)) }

    fun trimStart(l: Layer, requestedStartMs: Long): Layer {
        var ns = requestedStartMs.coerceIn(0L, l.endMs - MIN_DURATION_MS)
        if (l.type.isMedia) {
            val minStart = l.startMs - (l.sourceInMs / l.speed).toLong()
            ns = ns.coerceAtLeast(minStart)
        }
        val delta = ns - l.startMs
        if (delta == 0L) return l
        val newIn = if (l.type.isMedia) (l.sourceInMs + delta * l.speed).toLong().coerceAtLeast(0L) else l.sourceInMs
        return l.copy(
            startMs = ns,
            durationMs = l.durationMs - delta,
            sourceInMs = newIn,
            tracks = shiftTracks(l, -delta)
        )
    }

    fun trimEnd(l: Layer, requestedEndMs: Long): Layer {
        var ne = requestedEndMs.coerceAtLeast(l.startMs + MIN_DURATION_MS)
        if (l.type.isMedia && l.sourceDurationMs > 0L) {
            val maxEnd = l.startMs + ((l.sourceDurationMs - l.sourceInMs) / l.speed).toLong()
            ne = ne.coerceAtMost(maxEnd)
        }
        return l.copy(durationMs = (ne - l.startMs).coerceAtLeast(MIN_DURATION_MS))
    }

    fun split(l: Layer, atMs: Long, rightId: String = newId()): Pair<Layer, Layer>? {
        if (atMs <= l.startMs + MIN_DURATION_MS / 2 || atMs >= l.endMs - MIN_DURATION_MS / 2) return null
        val cut = atMs - l.startMs
        val leftTracks = l.tracks.mapValues { (p, kfs) ->
            val inside = kfs.filter { it.timeMs < cut }
            val v = KeyframeInterpolator.valueAt(kfs, cut, l.baseValue(p))
            inside + Keyframe(cut, v, Easing.Linear)
        }
        val left = l.copy(
            durationMs = cut,
            tracks = leftTracks,
            fadeOutMs = 0L,
            beats = l.beats.filter { it < cut }
        )
        val right = l.copy(
            id = rightId,
            startMs = atMs,
            durationMs = l.durationMs - cut,
            sourceInMs = if (l.type.isMedia) (l.sourceInMs + cut * l.speed).toLong() else l.sourceInMs,
            fadeInMs = 0L,
            beats = l.beats.filter { it >= cut }.map { it - cut },
            effects = l.effects.map { it.copy(id = newId()) },
            tracks = shiftTracks(l, -cut)
        )
        return left to right
    }

    fun withSpeed(l: Layer, newSpeed: Float): Layer {
        val s = newSpeed.coerceIn(0.25f, 4f)
        if (s == l.speed) return l
        val factor = l.speed / s
        val newDur = (l.durationMs * factor).toLong().coerceAtLeast(MIN_DURATION_MS)
        val scaled = l.tracks.mapValues { (_, kfs) -> kfs.map { it.copy(timeMs = (it.timeMs * factor).toLong()) } }
        return l.copy(speed = s, durationMs = newDur, tracks = scaled)
    }

    fun duplicate(l: Layer): Layer = l.copy(
        id = newId(),
        startMs = l.endMs,
        effects = l.effects.map { it.copy(id = newId()) }
    )
}

object LayerFactory {
    private val palette = intArrayOf(
        0xFF5B9BF0.toInt(), 0xFF3CC4E0.toInt(), 0xFF8FC1F7.toInt(), 0xFF45D6B5.toInt(), 0xFFF4795B.toInt()
    )

    fun colorFor(index: Int): Int = palette[index.mod(palette.size)]

    fun media(
        name: String, type: LayerType, path: String, startMs: Long, sourceDurationMs: Long,
        aspect: Float, hasAudio: Boolean, colorIndex: Int
    ): Layer {
        val isAudio = type == LayerType.AUDIO
        val dur = if (type == LayerType.IMAGE) 4000L else sourceDurationMs.coerceAtLeast(LayerOps.MIN_DURATION_MS)
        return Layer(
            name = name,
            type = type,
            sourcePath = path,
            startMs = startMs,
            durationMs = dur,
            sourceDurationMs = if (type == LayerType.IMAGE) 0L else sourceDurationMs,
            colorArgb = if (isAudio) 0xFF45D6B5.toInt() else colorFor(colorIndex),
            contentAspect = aspect,
            hasAudio = hasAudio,
            fadeInMs = if (isAudio) 500L else 0L,
            fadeOutMs = if (isAudio) 500L else 0L
        )
    }

    fun text(spec: TextSpec, startMs: Long, aspect: Float, widthFrac: Float, colorIndex: Int): Layer =
        Layer(
            name = spec.text.take(18).ifBlank { "Teks" },
            type = LayerType.TEXT,
            startMs = startMs,
            durationMs = 4000L,
            colorArgb = colorFor(colorIndex),
            contentAspect = aspect,
            contentWidthFrac = widthFrac,
            text = spec
        ).let { TextAnim.applyPreset(it) }

    fun shape(kind: ShapeKind, startMs: Long, colorIndex: Int): Layer = Layer(
        name = if (kind == ShapeKind.ELLIPSE) "Lingkaran" else "Persegi",
        type = LayerType.SHAPE,
        startMs = startMs,
        durationMs = 4000L,
        colorArgb = colorFor(colorIndex),
        contentAspect = 1f,
        contentWidthFrac = 0.4f,
        shape = kind
    )
}

object TextAnim {
    fun visibleChars(layer: Layer, projectTimeMs: Long): Int {
        val spec = layer.text ?: return 0
        val total = spec.text.length
        if (spec.preset != TextPreset.TYPEWRITER) return total
        val local = (projectTimeMs - layer.startMs).coerceAtLeast(0L)
        val typingMs = minOf(layer.durationMs * 8 / 10, total * 90L).coerceAtLeast(1L)
        return ((local.toFloat() / typingMs) * total).toInt().coerceIn(0, total)
    }

    fun applyPreset(layer: Layer): Layer {
        val spec = layer.text ?: return layer
        var tracks = layer.tracks - AnimProp.SCALE_X - AnimProp.SCALE_Y - AnimProp.ROTATION
        when (spec.preset) {
            TextPreset.BOUNCE -> {
                val d = minOf(700L, layer.durationMs)
                for (p in listOf(AnimProp.SCALE_X, AnimProp.SCALE_Y)) {
                    tracks = tracks + (p to listOf(Keyframe(0L, 0f, Easing.Overshoot), Keyframe(d, layer.baseValue(p))))
                }
            }
            TextPreset.WAVE -> {
                val step = 450L
                val list = ArrayList<Keyframe>()
                var t = 0L
                var sign = 1f
                while (t <= layer.durationMs && list.size < 60) {
                    list.add(Keyframe(t, 5f * sign, Easing.EaseInOut))
                    sign = -sign
                    t += step
                }
                tracks = tracks + (AnimProp.ROTATION to list)
            }
            else -> Unit
        }
        return layer.copy(tracks = tracks)
    }
}
