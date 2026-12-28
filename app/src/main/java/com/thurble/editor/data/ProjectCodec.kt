package com.thurble.editor.data

import com.thurble.editor.domain.AnimProp
import com.thurble.editor.domain.EffectInstance
import com.thurble.editor.domain.Easing
import com.thurble.editor.domain.EasingType
import com.thurble.editor.domain.Keyframe
import com.thurble.editor.domain.Layer
import com.thurble.editor.domain.LayerType
import com.thurble.editor.domain.ShapeKind
import com.thurble.editor.domain.TextPreset
import com.thurble.editor.domain.TextSpec
import com.thurble.editor.domain.ThurbleProject
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Serialisasi proyek ke JSON (format project.json di dalam berkas .thurble). Path aset disimpan relatif. */
object ProjectCodec {
    const val FORMAT_VERSION = 1

    private fun r5(v: Float): Double = Math.round(v.toDouble() * 100000.0) / 100000.0

    private fun rel(path: String?, base: File?): String? {
        if (path == null) return null
        if (base == null) return path
        val prefix = base.absolutePath + "/"
        return if (path.startsWith(prefix)) path.removePrefix(prefix) else path
    }

    private fun abs(path: String?, base: File?): String? {
        if (path == null) return null
        if (path.startsWith("/") || base == null) return path
        return File(base, path).absolutePath
    }

    fun encodeEasing(e: Easing): JSONObject = JSONObject().apply {
        put("t", e.type.name)
        put("x1", r5(e.x1)); put("y1", r5(e.y1)); put("x2", r5(e.x2)); put("y2", r5(e.y2))
        put("d", r5(e.damping)); put("s", r5(e.stiffness))
    }

    private fun decodeEasing(o: JSONObject?): Easing {
        if (o == null) return Easing.Linear
        val type = runCatching { EasingType.valueOf(o.optString("t", "LINEAR")) }.getOrDefault(EasingType.LINEAR)
        return Easing(
            type,
            o.optDouble("x1", 0.0).toFloat(), o.optDouble("y1", 0.0).toFloat(),
            o.optDouble("x2", 1.0).toFloat(), o.optDouble("y2", 1.0).toFloat(),
            o.optDouble("d", 0.5).toFloat(), o.optDouble("s", 200.0).toFloat()
        )
    }

    fun encodeKeyframes(kfs: List<Keyframe>): JSONArray = JSONArray().apply {
        kfs.forEach { k ->
            put(JSONObject().apply {
                put("time", k.timeMs); put("value", r5(k.value)); put("easing", encodeEasing(k.easing))
            })
        }
    }

    private fun decodeKeyframes(a: JSONArray?): List<Keyframe> {
        if (a == null) return emptyList()
        val out = ArrayList<Keyframe>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            out.add(Keyframe(o.optLong("time"), o.optDouble("value").toFloat(), decodeEasing(o.optJSONObject("easing"))))
        }
        return out.sortedBy { it.timeMs }
    }

    private fun encodeText(t: TextSpec) = JSONObject().apply {
        put("text", t.text)
        t.fontPath?.let { put("font", it) }
        put("size", r5(t.sizeFrac)); put("color", t.color); put("strokeColor", t.strokeColor)
        put("strokeWidth", r5(t.strokeWidth)); put("shadow", t.shadow)
        t.gradientEnd?.let { put("gradientEnd", it) }
        put("preset", t.preset.name)
    }

    private fun decodeText(o: JSONObject, base: File?) = TextSpec(
        text = o.optString("text", "Teks"),
        fontPath = abs(o.optString("font", "").ifEmpty { null }, base),
        sizeFrac = o.optDouble("size", 0.07).toFloat(),
        color = o.optInt("color", -1),
        strokeColor = o.optInt("strokeColor", 0xFF000000.toInt()),
        strokeWidth = o.optDouble("strokeWidth", 0.0).toFloat(),
        shadow = o.optBoolean("shadow", false),
        gradientEnd = if (o.has("gradientEnd")) o.optInt("gradientEnd") else null,
        preset = runCatching { TextPreset.valueOf(o.optString("preset", "NONE")) }.getOrDefault(TextPreset.NONE)
    )

    private fun encodeLayer(l: Layer, base: File?) = JSONObject().apply {
        put("id", l.id); put("name", l.name); put("type", l.type.name)
        rel(l.sourcePath, base)?.let { put("source", it) }
        put("startMs", l.startMs); put("durationMs", l.durationMs)
        put("sourceInMs", l.sourceInMs); put("sourceDurationMs", l.sourceDurationMs)
        put("speed", r5(l.speed)); put("visible", l.visible); put("locked", l.locked)
        put("color", l.colorArgb); put("aspect", r5(l.contentAspect)); put("widthFrac", r5(l.contentWidthFrac))
        put("hasAudio", l.hasAudio)
        put("fadeIn", l.fadeInMs); put("fadeOut", l.fadeOutMs)
        put("beats", JSONArray().apply { l.beats.forEach { put(it) } })
        put("base", JSONObject().apply { l.base.forEach { (k, v) -> put(k.name, r5(v)) } })
        put("tracks", JSONObject().apply { l.tracks.forEach { (k, v) -> put(k.name, encodeKeyframes(v)) } })
        put("effects", JSONArray().apply {
            l.effects.forEach { e ->
                put(JSONObject().apply {
                    put("id", e.id); put("effect", e.effectId); put("enabled", e.enabled)
                    put("params", JSONObject().apply { e.params.forEach { (k, v) -> put(k, r5(v)) } })
                    rel(e.file, base)?.let { put("file", it) }
                })
            }
        })
        l.text?.let { t ->
            val tj = encodeText(t)
            val f = rel(t.fontPath, base)
            if (f != null) tj.put("font", f)
            put("text", tj)
        }
        l.shape?.let { put("shape", it.name) }
        put("shapeColor", l.shapeColor)
    }

    private fun decodeLayer(o: JSONObject, base: File?): Layer {
        val type = runCatching { LayerType.valueOf(o.optString("type")) }.getOrDefault(LayerType.IMAGE)
        val baseMap = HashMap<AnimProp, Float>()
        o.optJSONObject("base")?.let { b ->
            b.keys().forEach { k ->
                runCatching { AnimProp.valueOf(k) }.getOrNull()?.let { p -> baseMap[p] = b.optDouble(k).toFloat() }
            }
        }
        val tracks = HashMap<AnimProp, List<Keyframe>>()
        o.optJSONObject("tracks")?.let { t ->
            t.keys().forEach { k ->
                val p = runCatching { AnimProp.valueOf(k) }.getOrNull() ?: return@forEach
                val kfs = decodeKeyframes(t.optJSONArray(k))
                if (kfs.isNotEmpty()) tracks[p] = kfs
            }
        }
        val effects = ArrayList<EffectInstance>()
        o.optJSONArray("effects")?.let { a ->
            for (i in 0 until a.length()) {
                val e = a.optJSONObject(i) ?: continue
                val params = HashMap<String, Float>()
                e.optJSONObject("params")?.let { pj -> pj.keys().forEach { k -> params[k] = pj.optDouble(k).toFloat() } }
                effects.add(
                    EffectInstance(
                        id = e.optString("id"), effectId = e.optString("effect"), enabled = e.optBoolean("enabled", true),
                        params = params, file = abs(e.optString("file", "").ifEmpty { null }, base)
                    )
                )
            }
        }
        val beats = ArrayList<Long>()
        o.optJSONArray("beats")?.let { a -> for (i in 0 until a.length()) beats.add(a.optLong(i)) }
        return Layer(
            id = o.optString("id"), name = o.optString("name", "Layer"), type = type,
            sourcePath = abs(o.optString("source", "").ifEmpty { null }, base),
            startMs = o.optLong("startMs"), durationMs = o.optLong("durationMs", 3000L),
            sourceInMs = o.optLong("sourceInMs"), sourceDurationMs = o.optLong("sourceDurationMs"),
            speed = o.optDouble("speed", 1.0).toFloat(), visible = o.optBoolean("visible", true),
            locked = o.optBoolean("locked", false), colorArgb = o.optInt("color", 0xFF5B9BF0.toInt()),
            contentAspect = o.optDouble("aspect", 0.5625).toFloat(), contentWidthFrac = o.optDouble("widthFrac", 0.0).toFloat(),
            hasAudio = o.optBoolean("hasAudio", false), base = baseMap, tracks = tracks, effects = effects,
            fadeInMs = o.optLong("fadeIn"), fadeOutMs = o.optLong("fadeOut"), beats = beats,
            text = o.optJSONObject("text")?.let { decodeText(it, base) },
            shape = o.optString("shape", "").ifEmpty { null }?.let { s -> runCatching { ShapeKind.valueOf(s) }.getOrNull() },
            shapeColor = o.optInt("shapeColor", 0xFF34D1B3.toInt())
        )
    }

    fun encode(project: ThurbleProject, base: File?): JSONObject = JSONObject().apply {
        put("format", FORMAT_VERSION)
        put("id", project.id); put("name", project.name)
        put("width", project.width); put("height", project.height); put("fps", project.fps)
        put("createdAt", project.createdAt); put("updatedAt", project.updatedAt)
        put("layers", JSONArray().apply { project.layers.forEach { put(encodeLayer(it, base)) } })
    }

    fun decode(o: JSONObject, base: File?): ThurbleProject {
        val layers = ArrayList<Layer>()
        o.optJSONArray("layers")?.let { a ->
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { layers.add(decodeLayer(it, base)) }
        }
        return ThurbleProject(
            id = o.optString("id"), name = o.optString("name", "Proyek"),
            width = o.optInt("width", 1080), height = o.optInt("height", 1920), fps = o.optInt("fps", 30),
            layers = layers, createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
        )
    }

    fun toText(project: ThurbleProject, base: File?): String = encode(project, base).toString(2)
}
