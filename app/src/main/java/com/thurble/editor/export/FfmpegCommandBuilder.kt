package com.thurble.editor.export

import com.thurble.editor.domain.AnimProp
import com.thurble.editor.domain.EffectCatalog
import com.thurble.editor.domain.EffectInstance
import com.thurble.editor.domain.ExportCodec
import com.thurble.editor.domain.ExportFormat
import com.thurble.editor.domain.ExportSettings
import com.thurble.editor.domain.KeyframeInterpolator
import com.thurble.editor.domain.Layer
import com.thurble.editor.domain.LayerGeometry
import com.thurble.editor.domain.LayerType
import com.thurble.editor.domain.ThurbleProject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Menyusun argumen FFmpeg (tanpa shell, jadi tanpa masalah quoting) dari sebuah proyek.
 * Murni Kotlin: tidak bergantung pada Android sehingga bisa diuji di JVM.
 */
class FfmpegCommandBuilder(
    private val project: ThurbleProject,
    settings: ExportSettings,
    private val rasterPaths: Map<String, String>,
    private val workDir: String
) {
    private val s = settings.normalized()
    private val size = s.outputSize(project.width, project.height)
    private val w = size.first
    private val h = size.second
    private val fps = s.fps
    private val sc = min(w, h) / 1080f

    data class Plan(val passes: List<List<String>>, val totalMs: Long, val hasAudio: Boolean)

    fun build(outputPath: String): Plan {
        val total = project.durationMs.coerceAtLeast(100L)
        val full = Session(total).render(includeAudio = true)
        val isVp9Pass = s.codec == ExportCodec.VP9 && s.format != ExportFormat.GIF
        if (isVp9Pass && s.twoPass) {
            val v = Session(total).render(includeAudio = false)
            val logFile = "$workDir/vp9pass"
            val pass1 = v.prefix() + videoMaps(v) + vp9Args() + listOf("-pass", "1", "-passlogfile", logFile, "-an", "-f", "null", "/dev/null")
            val pass2 = full.prefix() + maps(full) + vp9Args() + listOf("-pass", "2", "-passlogfile", logFile) + audioArgs() + container(outputPath)
            return Plan(listOf(pass1, pass2), total, full.hasAudio)
        }
        val args = full.prefix() + maps(full) + videoArgs() + (if (full.hasAudio && s.format != ExportFormat.GIF) audioArgs() else listOf("-an")) + container(outputPath)
        return Plan(listOf(args), total, full.hasAudio)
    }

    // ---------- argumen keluaran ----------

    private fun rate() = "${s.bitrateMbps}M"

    private fun vp9Args() = listOf("-c:v", "libvpx-vp9", "-b:v", rate(), "-pix_fmt", "yuv420p", "-row-mt", "1", "-deadline", "good", "-cpu-used", "4")

    private fun videoArgs(): List<String> = when {
        s.format == ExportFormat.GIF -> listOf("-loop", "0")
        s.codec == ExportCodec.VP9 -> vp9Args()
        s.codec == ExportCodec.H265 -> listOf("-c:v", "hevc_mediacodec", "-b:v", rate(), "-tag:v", "hvc1")
        else -> listOf("-c:v", "h264_mediacodec", "-b:v", rate())
    }

    private fun audioArgs(): List<String> =
        if (s.format == ExportFormat.WEBM) listOf("-c:a", "libopus", "-b:a", "160k") else listOf("-c:a", "aac", "-b:a", "192k")

    private fun container(out: String): List<String> {
        val flags = if (s.format == ExportFormat.MP4 || s.format == ExportFormat.MOV) listOf("-movflags", "+faststart") else emptyList()
        return flags + listOf(out)
    }

    private fun videoMaps(r: Rendered) = listOf("-map", "[vout]", "-r", fps.toString(), "-t", sec(r.totalMs))

    private fun maps(r: Rendered): List<String> {
        val m = videoMaps(r).toMutableList()
        if (r.hasAudio && s.format != ExportFormat.GIF) m += listOf("-map", "[aout]")
        return m
    }

    private class Rendered(val inputs: List<String>, val graph: String, val hasAudio: Boolean, val totalMs: Long) {
        fun prefix(): List<String> = listOf("-y") + inputs + listOf("-filter_complex", graph)
    }

    // ---------- util angka ----------

    private fun num(v: Double): String {
        var t = String.format(Locale.US, "%.5f", v).trimEnd('0').trimEnd('.')
        if (t.isEmpty() || t == "-") t = "0"
        return t
    }

    private fun num(v: Float): String = num(v.toDouble())

    private fun sec(ms: Long): String = num(ms / 1000.0)

    private fun even(v: Float): Int = max(2, (v.roundToInt() / 2) * 2)

    /** Ekspresi linear-per-segmen (jumlah ramp ter-clip, tanpa nesting) untuk sebuah properti ber-keyframe. */
    private fun propExpr(layer: Layer, prop: AnimProp, timeVar: String): String {
        val kfs = layer.tracks[prop]
        if (kfs.isNullOrEmpty()) return num(layer.baseValue(prop))
        val pts = KeyframeInterpolator.samplePoints(kfs)
        val sb = StringBuilder(num(pts[0].second))
        for (i in 1 until pts.size) {
            val dt = (pts[i].first - pts[i - 1].first) / 1000.0
            val dv = pts[i].second - pts[i - 1].second
            if (dt <= 0.0 || abs(dv) < 1e-6f) continue
            val t0 = pts[i - 1].first / 1000.0
            sb.append("+(").append(num(dv)).append(")*clip((").append(timeVar).append("-").append(num(t0))
                .append(")/").append(num(dt)).append(",0,1)")
        }
        return "(" + sb.toString() + ")"
    }

    private fun staticValue(layer: Layer, prop: AnimProp): Float {
        val kfs = layer.tracks[prop]
        return if (kfs.isNullOrEmpty()) layer.baseValue(prop) else kfs.first().value
    }

    // ---------- sesi render (satu graf) ----------

    private inner class Session(val totalMs: Long) {
        private val graph = ArrayList<String>()
        private val inputs = ArrayList<String>()
        private var inputCount = 0
        private var uid = 0
        private val videoInputOf = HashMap<String, Int>()

        private fun lbl(): String = "[t${uid++}]"

        private inner class Chain(var label: String) {
            val pending = ArrayList<String>()
            fun add(f: String) { pending.add(f) }
            fun flush() {
                if (pending.isNotEmpty()) {
                    val out = lbl()
                    graph.add(label + pending.joinToString(",") + out)
                    label = out
                    pending.clear()
                }
            }
            /** Filter yang tidak menjaga alpha dijalankan hanya pada kanal warna lalu alpha digabung kembali. */
            fun colorOnly(filters: String) {
                flush()
                val c = lbl(); val a = lbl(); val al = lbl(); val cf = lbl(); val out = lbl()
                graph.add("${label}format=rgba,split$c$a")
                graph.add("${a}extractplanes=a$al")
                graph.add("${c}scale=iw:ih,format=yuv444p,$filters,format=rgba$cf")
                graph.add("$cf${al}alphamerge$out")
                label = out
            }
        }

        fun render(includeAudio: Boolean): Rendered {
            val totalSec = sec(totalMs)
            inputs.addAll(listOf("-f", "lavfi", "-i", "color=c=black:s=${w}x${h}:r=$fps:d=$totalSec"))
            inputCount = 1
            var cur = "[0:v]"
            val visuals = project.layers.filter { it.visible && it.type.isVisual && it.durationMs > 0L }.reversed()
            for (layer in visuals) {
                val path = (if (layer.type == LayerType.TEXT || layer.type == LayerType.SHAPE) rasterPaths[layer.id] else layer.sourcePath) ?: continue
                val idx = inputCount++
                videoInputOf[layer.id] = idx
                inputs.addAll(visualInput(layer, path))
                val lab = visualChain(layer, idx)
                val out = lbl()
                graph.add("$cur${lab}overlay=0:0:format=auto:eof_action=pass:enable='between(t,${sec(layer.startMs)},${sec(layer.endMs)})'$out")
                cur = out
            }
            if (s.format == ExportFormat.GIF) {
                graph.add("${cur}fps=15,scale='min(480,iw)':-2:flags=lanczos,split[g1][g2];[g1]palettegen[pal];[g2][pal]paletteuse[vout]")
            } else {
                graph.add("${cur}format=yuv420p[vout]")
            }
            val hasAudio = includeAudio && s.format != ExportFormat.GIF && buildAudio()
            return Rendered(inputs.toList(), graph.joinToString(";"), hasAudio, totalMs)
        }

        private fun visualInput(layer: Layer, path: String): List<String> =
            if (layer.type == LayerType.VIDEO) {
                listOf("-ss", sec(layer.sourceInMs), "-t", sec((layer.durationMs * layer.speed).toLong() + 100L), "-i", path)
            } else {
                listOf("-loop", "1", "-framerate", fps.toString(), "-t", sec(layer.durationMs), "-i", path)
            }

        private fun visualChain(layer: Layer, idx: Int): String {
            val ch = Chain("[$idx:v]")
            if (layer.type == LayerType.VIDEO) ch.add("setpts=(PTS-STARTPTS)/${num(layer.speed)}") else ch.add("setpts=PTS-STARTPTS")
            ch.add("fps=$fps")
            ch.add("format=rgba")
            val fit = LayerGeometry.fitScale(layer.contentAspect, layer.contentWidthFrac, w.toFloat() / h)
            val pw = min(w, even(fit[0] * w))
            val ph = min(h, even(fit[1] * h))
            ch.add("scale=$pw:$ph:flags=bicubic")
            ch.add("pad=$w:$h:(ow-iw)/2:(oh-ih)/2:color=black@0")
            for (e in layer.effects) applyEffect(ch, e)
            val blur = staticValue(layer, AnimProp.BLUR)
            if (blur > 0.01f) ch.add("gblur=sigma=${num(blur * 30f * sc)}")
            applyTransform(ch, layer)
            applyOpacity(ch, layer)
            if (layer.startMs > 0L) ch.add("setpts=PTS+${sec(layer.startMs)}/TB")
            ch.flush()
            return ch.label
        }

        private fun applyTransform(ch: Chain, layer: Layer) {
            val props = listOf(
                AnimProp.POSITION_X, AnimProp.POSITION_Y, AnimProp.SCALE_X, AnimProp.SCALE_Y,
                AnimProp.ROTATION, AnimProp.ANCHOR_X, AnimProp.ANCHOR_Y
            )
            val animated = props.any { layer.hasKeyframes(it) }
            val identity = !animated &&
                layer.baseValue(AnimProp.POSITION_X) == 0f && layer.baseValue(AnimProp.POSITION_Y) == 0f &&
                layer.baseValue(AnimProp.SCALE_X) == 1f && layer.baseValue(AnimProp.SCALE_Y) == 1f &&
                layer.baseValue(AnimProp.ROTATION) == 0f
            if (identity) return
            val tv = "(in/$fps)"
            val px = propExpr(layer, AnimProp.POSITION_X, tv)
            val py = propExpr(layer, AnimProp.POSITION_Y, tv)
            val sx = propExpr(layer, AnimProp.SCALE_X, tv)
            val sy = propExpr(layer, AnimProp.SCALE_Y, tv)
            val rot = propExpr(layer, AnimProp.ROTATION, tv)
            val ax = propExpr(layer, AnimProp.ANCHOR_X, tv)
            val ay = propExpr(layer, AnimProp.ANCHOR_Y, tv)
            val th = "($rot)*PI/180"
            val c = "cos($th)"
            val sn = "sin($th)"
            fun xe(ux: Double, uy: Double): String {
                val dx = "(${num(ux)}-($ax)*$w)"
                val dy = "(${num(uy)}-($ay)*$h)"
                return "(${num(w / 2.0)}+($ax)*$w+$c*($sx)*$dx-$sn*($sy)*$dy+($px)*$w)"
            }
            fun ye(ux: Double, uy: Double): String {
                val dx = "(${num(ux)}-($ax)*$w)"
                val dy = "(${num(uy)}-($ay)*$h)"
                return "(${num(h / 2.0)}+($ay)*$h+$sn*($sx)*$dx+$c*($sy)*$dy+($py)*$h)"
            }
            val hw = w / 2.0
            val hh = h / 2.0
            val corners = listOf(-hw to -hh, hw to -hh, -hw to hh, hw to hh)
            val sb = StringBuilder("perspective=")
            corners.forEachIndexed { i, (ux, uy) ->
                sb.append("x$i='").append(xe(ux, uy)).append("':y$i='").append(ye(ux, uy)).append("':")
            }
            sb.append("sense=destination:interpolation=linear:eval=").append(if (animated) "frame" else "init")
            ch.add(sb.toString())
        }

        private fun applyOpacity(ch: Chain, layer: Layer) {
            if (layer.hasKeyframes(AnimProp.OPACITY)) {
                ch.add("format=rgba")
                ch.add("geq=r='r(X,Y)':g='g(X,Y)':b='b(X,Y)':a='alpha(X,Y)*clip(${propExpr(layer, AnimProp.OPACITY, "T")},0,1)'")
                ch.add("format=rgba")
            } else {
                val o = layer.baseValue(AnimProp.OPACITY)
                if (o < 0.999f) ch.add("colorchannelmixer=aa=${num(o)}")
            }
        }

        private fun applyEffect(ch: Chain, e: EffectInstance) {
            if (!e.enabled) return
            fun p(k: String) = EffectCatalog.param(e, k)
            when (e.effectId) {
                "blur" -> ch.add("gblur=sigma=${num(max(0.1f, p("radius") * sc * 0.5f))}")
                "motion_blur" -> ch.add("dblur=angle=${num(p("angle"))}:radius=${num(max(1f, p("radius") * sc))}")
                "glow", "bloom" -> {
                    ch.flush()
                    val a = lbl(); val b = lbl(); val g = lbl(); val out = lbl()
                    val thr = if (e.effectId == "glow") p("threshold") else p("threshold") * 0.6f
                    val sigma = max(0.5f, p("radius") * sc * (if (e.effectId == "bloom") 0.6f else 0.45f))
                    val lut = "lutrgb=r='if(gt(val,${num(thr)}*maxval),val,0)':g='if(gt(val,${num(thr)}*maxval),val,0)':b='if(gt(val,${num(thr)}*maxval),val,0)'"
                    graph.add("${ch.label}split$a$b")
                    graph.add("$b$lut,gblur=sigma=${num(sigma)}$g")
                    graph.add("$a${g}blend=all_mode=screen:all_opacity=${num(min(1f, p("intensity")))}$out")
                    ch.label = out
                }
                "sharpen" -> {
                    val a = p("amount")
                    val k = "0 ${num(-a)} 0 ${num(-a)} ${num(1f + 4f * a)} ${num(-a)} 0 ${num(-a)} 0"
                    ch.add("convolution=0m='$k':1m='$k':2m='$k':3m='0 0 0 0 1 0 0 0 0'")
                }
                "glitch" -> {
                    val amt = p("amount")
                    ch.add("rgbashift=rh=${(-amt * 16f * sc).roundToInt()}:bh=${(amt * 16f * sc).roundToInt()}:gv=${(amt * 4f * sc).roundToInt()}")
                    ch.colorOnly("noise=alls=${(amt * 35f).roundToInt()}:allf=t")
                }
                "rgb_split" -> {
                    val d = p("amount") * 24f * sc
                    val rad = Math.toRadians(p("angle").toDouble())
                    val dx = (Math.cos(rad) * d).roundToInt()
                    val dy = (Math.sin(rad) * d).roundToInt()
                    ch.add("rgbashift=rh=${-dx}:rv=${-dy}:bh=$dx:bv=$dy")
                }
                "chromatic" -> {
                    val d = (p("amount") * 14f * sc).roundToInt()
                    ch.add("rgbashift=rh=${-d}:bh=$d:rv=${-d / 2}:bv=${d / 2}")
                }
                "pixelate" -> {
                    val px = max(2f, p("size") * sc)
                    ch.add("scale=max(2\\,trunc(iw/${num(px)})):max(2\\,trunc(ih/${num(px)})):flags=neighbor")
                    ch.add("scale=$w:$h:flags=neighbor")
                }
                "oscillate" -> {
                    val amp = num(p("amplitude") * w)
                    val freq = num(p("frequency") * 2.0 * Math.PI / h)
                    val spd = num(p("speed") * 2.0 * Math.PI)
                    val d = "(X+$amp*sin(Y*$freq+T*$spd))"
                    ch.add("format=rgba")
                    ch.add("geq=r='r($d,Y)':g='g($d,Y)':b='b($d,Y)':a='alpha($d,Y)'")
                    ch.add("format=rgba")
                }
                "tiles" -> applyTiles(ch, p("count").roundToInt().coerceIn(2, 6), p("mirror") > 0.5f)
                "exposure" -> {
                    ch.add("exposure=exposure=${num(p("exposure"))}")
                    if (abs(p("gamma") - 1f) > 0.001f) ch.colorOnly("eq=gamma=${num(p("gamma"))}")
                }
                "vignette" -> {
                    val angle = Math.PI / 2.0 - p("strength") * (Math.PI / 2.0 - 0.25)
                    ch.colorOnly("vignette=angle=${num(angle)}:eval=init")
                }
                "grain" -> ch.colorOnly("noise=alls=${(p("amount") * 40f).roundToInt()}:allf=t+u")
                EffectCatalog.LUT -> {
                    val f = e.file ?: return
                    ch.add("lut3d=file='${f.replace("'", "")}'")
                }
                else -> Unit
            }
        }

        private fun applyTiles(ch: Chain, n: Int, mirror: Boolean) {
            ch.add("scale=max(2\\,trunc(iw/$n)):max(2\\,trunc(ih/$n))")
            ch.flush()
            val copies = n * n
            val labels = List(copies) { lbl() }
            graph.add("${ch.label}split=$copies${labels.joinToString("")}")
            val rows = ArrayList<String>()
            for (r in 0 until n) {
                val rowParts = ArrayList<String>()
                for (c in 0 until n) {
                    val src = labels[r * n + c]
                    val flips = ArrayList<String>()
                    if (mirror && c % 2 == 1) flips.add("hflip")
                    if (mirror && r % 2 == 1) flips.add("vflip")
                    if (flips.isEmpty()) {
                        rowParts.add(src)
                    } else {
                        val o = lbl()
                        graph.add("$src${flips.joinToString(",")}$o")
                        rowParts.add(o)
                    }
                }
                val row = lbl()
                graph.add("${rowParts.joinToString("")}hstack=inputs=$n$row")
                rows.add(row)
            }
            val out = lbl()
            graph.add("${rows.joinToString("")}vstack=inputs=$n$out")
            ch.label = out
            ch.add("scale=$w:$h:flags=bicubic")
        }

        // ---------- audio ----------

        private fun atempoChain(speed: Float): List<String> {
            if (abs(speed - 1f) < 0.001f) return emptyList()
            val out = ArrayList<String>()
            var s = speed
            while (s > 2f) { out.add("atempo=2.0"); s /= 2f }
            while (s < 0.5f) { out.add("atempo=0.5"); s /= 0.5f }
            out.add("atempo=${num(s)}")
            return out
        }

        private fun buildAudio(): Boolean {
            val sources = project.layers.filter {
                it.visible && it.sourcePath != null &&
                    (it.type == LayerType.AUDIO || (it.type == LayerType.VIDEO && it.hasAudio))
            }
            if (sources.isEmpty()) return false
            val normal = ArrayList<String>()
            val triggers = ArrayList<String>()
            var depth = 0.65f
            for (layer in sources) {
                val idx = videoInputOf[layer.id] ?: run {
                    val i = inputCount++
                    inputs.addAll(listOf("-ss", sec(layer.sourceInMs), "-t", sec((layer.durationMs * layer.speed).toLong() + 100L), "-i", layer.sourcePath!!))
                    i
                }
                val parts = ArrayList<String>()
                parts.add("asetpts=PTS-STARTPTS")
                parts.addAll(atempoChain(layer.speed))
                if (layer.hasKeyframes(AnimProp.VOLUME)) {
                    parts.add("volume=volume='${propExpr(layer, AnimProp.VOLUME, "t")}':eval=frame")
                } else if (abs(layer.baseValue(AnimProp.VOLUME) - 1f) > 0.001f) {
                    parts.add("volume=${num(layer.baseValue(AnimProp.VOLUME))}")
                }
                if (layer.fadeInMs > 0L) parts.add("afade=t=in:st=0:d=${sec(layer.fadeInMs)}")
                if (layer.fadeOutMs > 0L) parts.add("afade=t=out:st=${sec((layer.durationMs - layer.fadeOutMs).coerceAtLeast(0L))}:d=${sec(layer.fadeOutMs)}")
                if (layer.startMs > 0L) parts.add("adelay=${layer.startMs}:all=1")
                parts.add("aformat=sample_rates=44100:channel_layouts=stereo")
                val out = lbl()
                graph.add("[$idx:a]${parts.joinToString(",")}$out")
                val duck = layer.effects.firstOrNull { it.enabled && it.effectId == EffectCatalog.DUCKING }
                if (duck != null) {
                    triggers.add(out)
                    depth = EffectCatalog.param(duck, "depth")
                } else {
                    normal.add(out)
                }
            }
            fun mix(list: List<String>, out: String) {
                if (list.size == 1) {
                    graph.add("${list[0]}anull$out")
                } else {
                    graph.add("${list.joinToString("")}amix=inputs=${list.size}:duration=longest:dropout_transition=0:normalize=0$out")
                }
            }
            if (triggers.isNotEmpty() && normal.isNotEmpty()) {
                val bg = lbl(); val tr = lbl(); val t1 = lbl(); val t2 = lbl(); val ducked = lbl()
                mix(normal, bg)
                val trRaw = lbl()
                mix(triggers, trRaw)
                graph.add("${trRaw}apad=whole_dur=${sec(totalMs)}$tr")
                graph.add("${tr}asplit$t1$t2")
                val ratio = 2f + depth * 18f
                graph.add("$bg${t1}sidechaincompress=threshold=0.03:ratio=${num(ratio)}:attack=20:release=400$ducked")
                graph.add("$ducked${t2}amix=inputs=2:duration=longest:dropout_transition=0:normalize=0[aout]")
            } else {
                mix(normal + triggers, "[aout]")
            }
            return true
        }
    }
}
