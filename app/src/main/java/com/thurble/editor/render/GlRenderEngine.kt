package com.thurble.editor.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.thurble.editor.data.BitmapLoader
import com.thurble.editor.data.ShaderStore
import com.thurble.editor.domain.AnimProp
import com.thurble.editor.domain.EffectCatalog
import com.thurble.editor.domain.EffectInstance
import com.thurble.editor.domain.Layer
import com.thurble.editor.domain.LayerGeometry
import com.thurble.editor.domain.LayerType
import com.thurble.editor.domain.ShaderKind
import com.thurble.editor.domain.TextAnim
import com.thurble.editor.domain.ThurbleProject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Mesin render preview: EGL/OpenGL ES 3.0 khusus (thread sendiri), komposit semua layer visual
 * ke satu permukaan TextureView. Setiap layer dirender ke FBO ukuran kanvas, melewati rantai efek GLSL,
 * lalu dikomposit dengan matriks transformasi hasil keyframe.
 */
class GlRenderEngine(private val context: Context, private val shaders: ShaderStore) {

    data class Scene(val project: ThurbleProject, val timeMs: Long, val playing: Boolean)

    private class Tex(val id: Int, val w: Int, val h: Int)
    private class VideoSource(val texId: Int, val st: SurfaceTexture, val surface: Surface) {
        val frame = AtomicBoolean(false)
        var hasFrame = false
        val matrix = FloatArray(16)
    }
    private class Lut(val id: Int, val size: Int)

    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "thurble-gl") }
    private val dispatcher = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val sceneRef = AtomicReference<Scene?>(null)
    private val sceneVersion = AtomicLong(0)
    private var loopJob: Job? = null

    @Volatile var glGeneration: Int = 0
        private set
    @Volatile private var glReady = false

    // EGL
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var windowSurface: Surface? = null
    private var surfW = 0
    private var surfH = 0

    // GL objects
    private var progPass2d: ShaderProgram? = null
    private var progPassOes: ShaderProgram? = null
    private var progComposite: ShaderProgram? = null
    private val effectPrograms = HashMap<ShaderKind, ShaderProgram>()
    private var vbo = 0
    private val fboTex = IntArray(2)
    private val fbo = IntArray(2)
    private var dummyLut = 0
    private val identity = FloatArray(16).also { it[0] = 1f; it[5] = 1f; it[10] = 1f; it[15] = 1f }

    private val videoSources = HashMap<String, VideoSource>()
    private val imageTextures = HashMap<String, Tex>()
    private val textTextures = HashMap<String, Pair<Int, Tex>>()
    private val shapeTextures = HashMap<String, Tex>()
    private val luts = HashMap<String, Lut?>()

    fun setScene(scene: Scene) {
        sceneRef.set(scene)
        sceneVersion.incrementAndGet()
    }

    fun attach(texture: SurfaceTexture, width: Int, height: Int) {
        detach()
        loopJob = scope.launch {
            try {
                initGl(texture, width, height)
                var frame = 0
                var lastVersion = -1L
                while (isActive) {
                    val start = SystemClock.uptimeMillis()
                    val scene = sceneRef.get()
                    val version = sceneVersion.get()
                    if (scene != null) {
                        val dirty = version != lastVersion || scene.playing || anyVideoFrame()
                        if (dirty) {
                            drawFrame(scene)
                            lastVersion = version
                        }
                        frame++
                        if (frame % 90 == 0) prune(scene.project)
                    }
                    delay((FRAME_MS - (SystemClock.uptimeMillis() - start)).coerceAtLeast(2L))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "Render loop berhenti karena galat", e)
            } finally {
                releaseGl()
            }
        }
    }

    fun detach() {
        val job = loopJob ?: return
        loopJob = null
        runBlocking { job.cancelAndJoin() }
    }

    fun release() {
        detach()
        executor.shutdown()
    }

    suspend fun videoSurface(layerId: String): Surface? = withContext(dispatcher) {
        if (!glReady) null else ensureVideoSource(layerId).surface
    }

    // ---------- inisialisasi EGL / GL ----------

    private fun initGl(texture: SurfaceTexture, width: Int, height: Int) {
        texture.setDefaultBufferSize(width, height)
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "eglInitialize gagal" }
        val attribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        check(EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, num, 0) && num[0] > 0) { "EGL config tidak ada" }
        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "Konteks GLES3 gagal dibuat" }
        val winSurface = Surface(texture)
        windowSurface = winSurface
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], winSurface, intArrayOf(EGL14.EGL_NONE), 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "Window surface gagal dibuat" }
        check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) { "eglMakeCurrent gagal" }
        val w = IntArray(1)
        val h = IntArray(1)
        EGL14.eglQuerySurface(eglDisplay, eglSurface, EGL14.EGL_WIDTH, w, 0)
        EGL14.eglQuerySurface(eglDisplay, eglSurface, EGL14.EGL_HEIGHT, h, 0)
        surfW = if (w[0] > 0) w[0] else width
        surfH = if (h[0] > 0) h[0] else height

        progPass2d = ShaderProgram(ShaderSources.VERTEX, ShaderSources.PASS0_2D)
        progPassOes = ShaderProgram(ShaderSources.VERTEX, ShaderSources.PASS0_OES)
        progComposite = ShaderProgram(ShaderSources.VERTEX, ShaderSources.COMPOSITE)
        for (kind in ShaderKind.values()) {
            effectPrograms[kind] = ShaderProgram(ShaderSources.VERTEX, shaders.source(kind.file))
        }

        val quad: FloatBuffer = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        quad.put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).position(0)
        val b = IntArray(1)
        GLES30.glGenBuffers(1, b, 0)
        vbo = b[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 8 * 4, quad, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)

        GLES30.glGenTextures(2, fboTex, 0)
        GLES30.glGenFramebuffers(2, fbo, 0)
        for (i in 0..1) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboTex[i])
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, surfW, surfH, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
            setTexParams(GLES30.GL_TEXTURE_2D)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[i])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, fboTex[i], 0)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)

        val dl = IntArray(1)
        GLES30.glGenTextures(1, dl, 0)
        dummyLut = dl[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, dummyLut)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        val dummyData = ByteBuffer.allocateDirect(3).order(ByteOrder.nativeOrder())
        dummyData.put(byteArrayOf(0, 0, 0))
        dummyData.position(0)
        GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGB8, 1, 1, 1, 0, GLES30.GL_RGB, GLES30.GL_UNSIGNED_BYTE, dummyData)
        setTexParams(GLES30.GL_TEXTURE_3D)

        glGeneration += 1
        glReady = true
    }

    private fun setTexParams(target: Int) {
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        if (target == GLES30.GL_TEXTURE_3D) GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
    }

    private fun releaseGl() {
        glReady = false
        runCatching {
            videoSources.values.forEach { destroyVideoSource(it) }
            videoSources.clear()
            imageTextures.values.forEach { deleteTex(it.id) }
            imageTextures.clear()
            textTextures.values.forEach { deleteTex(it.second.id) }
            textTextures.clear()
            shapeTextures.values.forEach { deleteTex(it.id) }
            shapeTextures.clear()
            luts.values.forEach { it?.let { l -> deleteTex(l.id) } }
            luts.clear()
            progPass2d?.delete(); progPassOes?.delete(); progComposite?.delete()
            progPass2d = null; progPassOes = null; progComposite = null
            effectPrograms.values.forEach { it.delete() }
            effectPrograms.clear()
            if (fboTex[0] != 0) GLES30.glDeleteTextures(2, fboTex, 0)
            if (fbo[0] != 0) GLES30.glDeleteFramebuffers(2, fbo, 0)
            fboTex[0] = 0; fboTex[1] = 0; fbo[0] = 0; fbo[1] = 0
            if (dummyLut != 0) deleteTex(dummyLut)
            dummyLut = 0
            if (vbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
            vbo = 0
        }
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
        windowSurface?.release()
        windowSurface = null
    }

    private fun deleteTex(id: Int) = GLES30.glDeleteTextures(1, intArrayOf(id), 0)

    // ---------- sumber tekstur ----------

    private fun ensureVideoSource(layerId: String): VideoSource = videoSources.getOrPut(layerId) {
        val t = IntArray(1)
        GLES30.glGenTextures(1, t, 0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, t[0])
        setTexParams(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
        val st = SurfaceTexture(t[0])
        val vs = VideoSource(t[0], st, Surface(st))
        st.setOnFrameAvailableListener { vs.frame.set(true) }
        vs
    }

    private fun destroyVideoSource(v: VideoSource) {
        runCatching { v.st.setOnFrameAvailableListener(null) }
        runCatching { v.surface.release() }
        runCatching { v.st.release() }
        deleteTex(v.texId)
    }

    private fun anyVideoFrame(): Boolean = videoSources.values.any { it.frame.get() }

    private fun uploadBitmap(bmp: Bitmap): Tex {
        val t = IntArray(1)
        GLES30.glGenTextures(1, t, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
        setTexParams(GLES30.GL_TEXTURE_2D)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        return Tex(t[0], bmp.width, bmp.height)
    }

    private fun imageTexture(path: String): Tex? {
        imageTextures[path]?.let { return it }
        val bmp = BitmapLoader.decode(path, max(surfW, surfH) * 2) ?: return null
        val tex = uploadBitmap(bmp)
        bmp.recycle()
        imageTextures[path] = tex
        return tex
    }

    private fun textTexture(layer: Layer, timeMs: Long): Tex? {
        val spec = layer.text ?: return null
        val chars = TextAnim.visibleChars(layer, timeMs)
        val key = (spec.hashCode() * 31 + chars) * 31 + surfH
        val cached = textTextures[layer.id]
        if (cached != null && cached.first == key) return cached.second
        cached?.let { deleteTex(it.second.id) }
        val bmp = TextRaster.renderText(spec, surfH, chars)
        val tex = uploadBitmap(bmp)
        bmp.recycle()
        textTextures[layer.id] = key to tex
        return tex
    }

    private fun shapeTexture(layer: Layer): Tex? {
        val kind = layer.shape ?: return null
        val key = "${kind.name}:${layer.shapeColor}"
        shapeTextures[key]?.let { return it }
        val bmp = TextRaster.renderShape(kind, layer.shapeColor)
        val tex = uploadBitmap(bmp)
        bmp.recycle()
        shapeTextures[key] = tex
        return tex
    }

    private fun lutTexture(path: String?): Lut? {
        if (path == null) return null
        if (luts.containsKey(path)) return luts[path]
        val lut = runCatching { loadCube(File(path)) }.getOrNull()
        luts[path] = lut
        return lut
    }

    private fun loadCube(file: File): Lut? {
        var size = 0
        val values = ArrayList<Float>()
        file.forEachLine { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachLine
            if (line.startsWith("LUT_3D_SIZE")) {
                size = line.split(Regex("\\s+"))[1].toInt()
            } else {
                val first = line[0]
                if (first == '-' || first == '.' || first.isDigit()) {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 3) {
                        values.add(parts[0].toFloat()); values.add(parts[1].toFloat()); values.add(parts[2].toFloat())
                    }
                }
            }
        }
        if (size < 2 || values.size < size * size * size * 3) return null
        val buf = ByteBuffer.allocateDirect(size * size * size * 3).order(ByteOrder.nativeOrder())
        for (i in 0 until size * size * size * 3) buf.put((values[i].coerceIn(0f, 1f) * 255f).roundToInt().toByte())
        buf.position(0)
        val t = IntArray(1)
        GLES30.glGenTextures(1, t, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, t[0])
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGB8, size, size, size, 0, GLES30.GL_RGB, GLES30.GL_UNSIGNED_BYTE, buf)
        setTexParams(GLES30.GL_TEXTURE_3D)
        return Lut(t[0], size)
    }

    private fun prune(project: ThurbleProject) {
        val layerIds = project.layers.map { it.id }.toSet()
        val vi = videoSources.entries.iterator()
        while (vi.hasNext()) {
            val e = vi.next()
            if (e.key !in layerIds) { destroyVideoSource(e.value); vi.remove() }
        }
        val paths = project.layers.mapNotNull { if (it.type == LayerType.IMAGE) it.sourcePath else null }.toSet()
        val pi = imageTextures.entries.iterator()
        while (pi.hasNext()) {
            val e = pi.next()
            if (e.key !in paths) { deleteTex(e.value.id); pi.remove() }
        }
        val ti = textTextures.entries.iterator()
        while (ti.hasNext()) {
            val e = ti.next()
            if (e.key !in layerIds) { deleteTex(e.value.second.id); ti.remove() }
        }
    }

    // ---------- gambar frame ----------

    private fun drawQuad() = GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

    private fun drawFrame(scene: Scene) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfW, surfH)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        val project = scene.project
        for (layer in project.layers.asReversed()) {
            if (!layer.visible || !layer.type.isVisual || !layer.isActiveAt(scene.timeMs)) continue
            runCatching { drawLayer(project, layer, scene.timeMs) }
                .onFailure { Log.w(TAG, "Gagal menggambar layer ${layer.name}", it) }
        }
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    private fun drawLayer(project: ThurbleProject, layer: Layer, timeMs: Long) {
        val canvasAspect = project.canvasAspect
        val fit = LayerGeometry.fitScale(layer.contentAspect, layer.contentWidthFrac, canvasAspect)
        var oesSource: VideoSource? = null
        var texId = 0
        when (layer.type) {
            LayerType.VIDEO -> {
                val vs = videoSources[layer.id] ?: return
                if (vs.frame.getAndSet(false)) {
                    vs.st.updateTexImage()
                    vs.st.getTransformMatrix(vs.matrix)
                    vs.hasFrame = true
                }
                if (!vs.hasFrame) return
                oesSource = vs
                texId = vs.texId
            }
            LayerType.IMAGE -> texId = imageTexture(layer.sourcePath ?: return)?.id ?: return
            LayerType.TEXT -> texId = textTexture(layer, timeMs)?.id ?: return
            LayerType.SHAPE -> texId = shapeTexture(layer)?.id ?: return
            LayerType.AUDIO -> return
        }

        // Pass 0: media -> FBO kanvas (fit + sudut membulat)
        var cur = 0
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[cur])
        GLES30.glViewport(0, 0, surfW, surfH)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        val p0 = if (oesSource != null) progPassOes!! else progPass2d!!
        p0.use()
        p0.setMat4("uMvp", identity)
        p0.setVec2("uFit", fit[0], fit[1])
        p0.setVec2("uCanvasPx", surfW.toFloat(), surfH.toFloat())
        p0.setFloat("uRadius", layer.valueAt(AnimProp.CORNER_RADIUS, timeMs))
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        if (oesSource != null) {
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
            p0.setMat4("uTexMat", oesSource.matrix)
        } else {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
            p0.setFloat("uFlipY", 1f)
        }
        p0.setInt("uTex", 0)
        drawQuad()

        // Rantai efek (ping-pong)
        val scale = min(surfW, surfH) / 1080f
        val chain = ArrayList<EffectInstance>()
        val blur = layer.valueAt(AnimProp.BLUR, timeMs)
        if (blur > 0.01f) {
            chain.add(EffectInstance(effectId = "blur", params = mapOf("radius" to blur * 30f)))
        }
        chain.addAll(layer.effects.filter { it.enabled })
        for (e in chain) {
            val def = EffectCatalog.find(e.effectId) ?: continue
            val kind = def.shader ?: continue
            val prog = effectPrograms[kind] ?: continue
            val next = 1 - cur
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[next])
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            prog.use()
            prog.setMat4("uMvp", identity)
            prog.setVec2("uTexel", 1f / surfW, 1f / surfH)
            prog.setVec2("uResolution", surfW.toFloat(), surfH.toFloat())
            prog.setInt("uMode", def.mode)
            prog.setFloat("uTime", timeMs / 1000f)
            prog.setInt("uTex", 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboTex[cur])
            var lutBound = false
            if (kind == ShaderKind.COLOR) {
                prog.setInt("uLut", 1)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                val lut = if (def.id == EffectCatalog.LUT) lutTexture(e.file) else null
                GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lut?.id ?: dummyLut)
                prog.setFloat("uLutSize", (lut?.size ?: 1).toFloat())
                lutBound = true
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                if (def.id == EffectCatalog.LUT && lut == null) {
                    // LUT gagal dimuat: lewati efek ini tanpa mengubah gambar
                    cur = next.also { copyThrough(fboTex[cur], fbo[next]) }
                    continue
                }
            }
            setEffectUniforms(prog, kind, e, scale)
            drawQuad()
            if (lutBound) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, dummyLut)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            }
            cur = next
        }

        // Komposit ke layar
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfW, surfH)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        val comp = progComposite!!
        comp.use()
        val m = LayerGeometry.quadMatrix(
            layer.valueAt(AnimProp.POSITION_X, timeMs), layer.valueAt(AnimProp.POSITION_Y, timeMs),
            layer.valueAt(AnimProp.SCALE_X, timeMs), layer.valueAt(AnimProp.SCALE_Y, timeMs),
            layer.valueAt(AnimProp.ROTATION, timeMs),
            layer.valueAt(AnimProp.ANCHOR_X, timeMs), layer.valueAt(AnimProp.ANCHOR_Y, timeMs), canvasAspect
        )
        comp.setMat4("uMvp", m)
        comp.setFloat("uOpacity", layer.valueAt(AnimProp.OPACITY, timeMs).coerceIn(0f, 1f))
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboTex[cur])
        comp.setInt("uTex", 0)
        drawQuad()
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    /** Menyalin tekstur ke FBO tujuan memakai shader komposit (opacity 1) tanpa blending. */
    private fun copyThrough(srcTex: Int, dstFbo: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dstFbo)
        GLES30.glDisable(GLES30.GL_BLEND)
        val comp = progComposite!!
        comp.use()
        comp.setMat4("uMvp", identity)
        comp.setFloat("uOpacity", 1f)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, srcTex)
        comp.setInt("uTex", 0)
        drawQuad()
    }

    private fun setEffectUniforms(prog: ShaderProgram, kind: ShaderKind, e: EffectInstance, scale: Float) {
        fun p(k: String) = EffectCatalog.param(e, k)
        when (kind) {
            ShaderKind.BLUR -> {
                prog.setFloat("uRadius", p("radius") * scale)
                prog.setFloat("uAngle", Math.toRadians(p("angle").toDouble()).toFloat())
                prog.setFloat("uIntensity", p("intensity"))
                prog.setFloat("uThreshold", p("threshold"))
                prog.setFloat("uAmount", p("amount"))
            }
            ShaderKind.GLITCH -> {
                prog.setFloat("uAmount", p("amount"))
                prog.setFloat("uSpeed", p("speed"))
                prog.setFloat("uAngle", Math.toRadians(p("angle").toDouble()).toFloat())
                prog.setFloat("uSize", p("size") * scale)
                prog.setFloat("uAmplitude", p("amplitude"))
                prog.setFloat("uFrequency", p("frequency"))
                prog.setFloat("uCount", p("count"))
                prog.setFloat("uMirror", p("mirror"))
            }
            ShaderKind.COLOR -> {
                prog.setFloat("uExposure", p("exposure"))
                prog.setFloat("uGamma", if (e.effectId == "exposure") p("gamma") else 1f)
                prog.setFloat("uStrength", p("strength"))
                prog.setFloat("uAmount", p("amount"))
                prog.setFloat("uMix", p("mix"))
            }
        }
    }

    companion object {
        private const val TAG = "GlRenderEngine"
        private const val FRAME_MS = 33L

        /** Ukuran buffer preview 480p mengikuti rasio kanvas proyek. */
        fun previewSize(project: ThurbleProject): Pair<Int, Int> {
            val short = 480f
            val a = project.canvasAspect
            val w = if (a >= 1f) short * a else short
            val h = if (a >= 1f) short else short / a
            fun even(v: Float) = max(2, (v.roundToInt() / 2) * 2)
            return even(w) to even(h)
        }
    }
}
