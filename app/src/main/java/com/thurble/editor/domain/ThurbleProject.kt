package com.thurble.editor.domain

data class ThurbleProject(
    val id: String = newId(),
    val name: String = "Proyek Baru",
    val width: Int = 1080,
    val height: Int = 1920,
    val fps: Int = 30,
    val layers: List<Layer> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val durationMs: Long get() = layers.maxOfOrNull { it.endMs } ?: 0L
    val canvasAspect: Float get() = width.toFloat() / height.toFloat()
    val visualCount: Int get() = layers.count { it.type.isVisual }
    val audioCount: Int get() = layers.count { it.type == LayerType.AUDIO }

    fun layer(id: String?): Layer? = if (id == null) null else layers.firstOrNull { it.id == id }

    fun canAdd(type: LayerType): Boolean =
        if (type == LayerType.AUDIO) audioCount < MAX_AUDIO else visualCount < MAX_VISUAL

    fun addLayer(layer: Layer): ThurbleProject =
        if (layer.type == LayerType.AUDIO) copy(layers = layers + layer) else copy(layers = listOf(layer) + layers)

    fun updateLayer(id: String, f: (Layer) -> Layer): ThurbleProject =
        copy(layers = layers.map { if (it.id == id) f(it) else it })

    fun replaceLayer(id: String, vararg with: Layer): ThurbleProject {
        val out = ArrayList<Layer>()
        for (l in layers) if (l.id == id) out.addAll(with) else out.add(l)
        return copy(layers = out)
    }

    fun removeLayer(id: String): ThurbleProject = copy(layers = layers.filter { it.id != id })

    fun rippleRemove(id: String): ThurbleProject {
        val target = layer(id) ?: return this
        val gap = target.durationMs
        val cutEnd = target.endMs
        return copy(layers = layers.filter { it.id != id }.map {
            if (it.startMs >= cutEnd) it.copy(startMs = (it.startMs - gap).coerceAtLeast(0L)) else it
        })
    }

    fun reorder(id: String, delta: Int): ThurbleProject {
        val idx = layers.indexOfFirst { it.id == id }
        if (idx < 0) return this
        val target = (idx + delta).coerceIn(0, layers.size - 1)
        if (target == idx) return this
        val list = layers.toMutableList()
        val item = list.removeAt(idx)
        list.add(target, item)
        return copy(layers = list)
    }

    fun aspectLabel(): String = aspectLabelOf(width, height)

    fun resolutionLabel(): String = "${minOf(width, height)}p"

    companion object {
        const val MAX_VISUAL = 12
        const val MAX_AUDIO = 4
    }
}

fun aspectLabelOf(width: Int, height: Int): String {
    fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
    val g = gcd(width, height).coerceAtLeast(1)
    val w = width / g
    val h = height / g
    if (w == 7 && h == 3) return "21:9"
    return if (w > 40 || h > 40) "%.2f:1".format(width.toFloat() / height) else "$w:$h"
}

object Timecode {
    fun frames(ms: Long, fps: Int): String {
        val total = ms.coerceAtLeast(0L)
        val m = total / 60000
        val s = (total / 1000) % 60
        val f = ((total % 1000) * fps / 1000)
        return "%02d:%02d:%02d".format(m, s, f)
    }

    fun hms(ms: Long): String {
        val total = ms.coerceAtLeast(0L) / 1000
        return "%02d:%02d:%02d".format(total / 3600, (total / 60) % 60, total % 60)
    }

    fun seconds(ms: Long): String = "%.1fs".format(ms / 1000f)
}

object Snapper {
    fun snap(valueMs: Long, candidatesMs: List<Long>, thresholdMs: Long): Long? {
        var best: Long? = null
        var bestDist = Long.MAX_VALUE
        for (c in candidatesMs) {
            val d = kotlin.math.abs(c - valueMs)
            if (d <= thresholdMs && d < bestDist) {
                best = c
                bestDist = d
            }
        }
        return best
    }
}
