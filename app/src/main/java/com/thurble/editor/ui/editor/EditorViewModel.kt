package com.thurble.editor.ui.editor

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thurble.editor.data.ProjectRepository
import com.thurble.editor.data.SettingsStore
import com.thurble.editor.data.ShaderStore
import com.thurble.editor.domain.AnimProp
import com.thurble.editor.domain.CanvasPreset
import com.thurble.editor.domain.Easing
import com.thurble.editor.domain.EffectCatalog
import com.thurble.editor.domain.EffectCategory
import com.thurble.editor.domain.EffectDef
import com.thurble.editor.domain.ExportSettings
import com.thurble.editor.domain.Keyframe
import com.thurble.editor.domain.KeyframeInterpolator
import com.thurble.editor.domain.Layer
import com.thurble.editor.domain.LayerFactory
import com.thurble.editor.domain.LayerOps
import com.thurble.editor.domain.LayerType
import com.thurble.editor.domain.ShapeKind
import com.thurble.editor.domain.TextAnim
import com.thurble.editor.domain.TextSpec
import com.thurble.editor.domain.ThurbleProject
import com.thurble.editor.domain.TransitionKind
import com.thurble.editor.domain.Transitions
import com.thurble.editor.domain.newId
import com.thurble.editor.export.ExportManager
import com.thurble.editor.render.TextRaster
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.max

/** Keyframe yang memulai segmen berisi waktu [projectTimeMs] (harus punya keyframe berikutnya). */
fun segmentKeyframe(layer: Layer, prop: AnimProp, projectTimeMs: Long): Keyframe? {
    val kfs = layer.tracks[prop] ?: return null
    val local = projectTimeMs - layer.startMs
    val idx = kfs.indexOfLast { it.timeMs <= local }
    if (idx < 0 || idx >= kfs.size - 1) return null
    return kfs[idx]
}

@HiltViewModel
class EditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: ProjectRepository,
    private val settings: SettingsStore,
    private val exportManager: ExportManager,
    val shaderStore: ShaderStore
) : ViewModel() {

    val projectId: String = savedStateHandle.get<String>("projectId") ?: ""

    private val _project = MutableStateFlow(ThurbleProject(id = projectId))
    val project: StateFlow<ThurbleProject> = _project.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()
    private val _loadFailed = MutableStateFlow(false)
    val loadFailed: StateFlow<Boolean> = _loadFailed.asStateFlow()
    private val _selectedId = MutableStateFlow<String?>(null)
    val selectedId: StateFlow<String?> = _selectedId.asStateFlow()
    private val _playhead = MutableStateFlow(0L)
    val playhead: StateFlow<Long> = _playhead.asStateFlow()
    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()
    private val _seekEpoch = MutableStateFlow(0)
    val seekEpoch: StateFlow<Int> = _seekEpoch.asStateFlow()
    private val _zoom = MutableStateFlow(1f)
    val zoom: StateFlow<Float> = _zoom.asStateFlow()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _copiedCurve = MutableStateFlow<Easing?>(null)
    val copiedCurve: StateFlow<Easing?> = _copiedCurve.asStateFlow()

    val exportSettings: StateFlow<ExportSettings> =
        settings.exportSettings.stateIn(viewModelScope, SharingStarted.Eagerly, ExportSettings())
    val exportState = exportManager.state

    private val undoStack = ArrayDeque<ThurbleProject>()
    private val redoStack = ArrayDeque<ThurbleProject>()
    private var dirty = false
    private var lastLiveExperienceAt = 0L
    private var playJob: Job? = null
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        viewModelScope.launch {
            val p = repo.load(projectId)
            if (p != null) {
                _project.value = p
                _loaded.value = true
            } else {
                _loadFailed.value = true
                _message.value = "Proyek tidak ditemukan. Kembali ke beranda dan coba buat proyek lagi."
            }
            while (isActive) {
                delay(AUTOSAVE_MS)
                if (dirty) saveNow()
            }
        }
    }

    fun consumeMessage() { _message.value = null }
    private fun msg(text: String) { _message.value = text }

    // ---------- persistensi ----------

    fun saveNow() {
        if (!_loaded.value) return
        dirty = false
        val snapshot = _project.value
        saveScope.launch { repo.save(snapshot) }
    }

    override fun onCleared() {
        if (dirty && _loaded.value) {
            val snapshot = _project.value
            saveScope.launch { repo.save(snapshot) }
        }
        super.onCleared()
    }

    // ---------- undo / redo ----------

    private fun refreshUndoFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    private fun pushUndo() {
        undoStack.addLast(_project.value)
        if (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        refreshUndoFlags()
    }

    fun beginGesture() = pushUndo()

    private fun commit(f: (ThurbleProject) -> ThurbleProject) {
        pushUndo()
        _project.value = f(_project.value)
        dirty = true
        viewModelScope.launch { settings.addEditExperience(5) }
    }

    private fun live(f: (ThurbleProject) -> ThurbleProject) {
        _project.value = f(_project.value)
        dirty = true
        // Continuous slider/gesture changes earn XP without counting every frame.
        val now = SystemClock.elapsedRealtime()
        if (now - lastLiveExperienceAt >= 1_500L) {
            lastLiveExperienceAt = now
            viewModelScope.launch { settings.addEditExperience(5) }
        }
    }

    private fun fixSelection() {
        val sel = _selectedId.value
        if (sel != null && _project.value.layer(sel) == null) _selectedId.value = null
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(_project.value)
        _project.value = prev
        dirty = true
        refreshUndoFlags()
        fixSelection()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_project.value)
        _project.value = next
        dirty = true
        refreshUndoFlags()
        fixSelection()
    }

    // ---------- pemutaran ----------

    fun seek(ms: Long) {
        _playhead.value = ms.coerceIn(0L, max(_project.value.durationMs, 0L))
        _seekEpoch.value = _seekEpoch.value + 1
    }

    fun togglePlay() { if (_playing.value) pause() else play() }

    fun pause() {
        _playing.value = false
        playJob?.cancel()
    }

    fun play() {
        val end = _project.value.durationMs
        if (end <= 0L) { msg("Tambahkan klip terlebih dahulu"); return }
        if (_playhead.value >= end - 30L) seek(0L)
        _seekEpoch.value = _seekEpoch.value + 1
        _playing.value = true
        playJob?.cancel()
        playJob = viewModelScope.launch {
            var last = SystemClock.uptimeMillis()
            while (isActive && _playing.value) {
                delay(16)
                val now = SystemClock.uptimeMillis()
                val next = _playhead.value + (now - last)
                last = now
                val limit = _project.value.durationMs
                if (next >= limit) {
                    _playhead.value = limit
                    _playing.value = false
                    break
                }
                _playhead.value = next
            }
        }
    }

    private fun boundaries(): List<Long> =
        (_project.value.layers.flatMap { listOf(it.startMs, it.endMs) } + 0L).distinct().sorted()

    fun skipBack() {
        val t = _playhead.value
        seek(boundaries().lastOrNull { it < t - 300L } ?: 0L)
    }

    fun skipForward() {
        val t = _playhead.value
        seek(boundaries().firstOrNull { it > t + 300L } ?: _project.value.durationMs)
    }

    fun setZoom(z: Float) { _zoom.value = z.coerceIn(0.25f, 8f) }

    // ---------- pilih & tambah layer ----------

    fun select(id: String?) { _selectedId.value = id }
    fun selected(): Layer? = _project.value.layer(_selectedId.value)

    fun addMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            for (uri in uris) {
                val media = repo.importMedia(projectId, uri)
                if (media == null) { msg("Berkas tidak didukung atau rusak"); continue }
                val p = _project.value
                if (!p.canAdd(media.type)) {
                    File(media.path).delete()
                    msg(if (media.type == LayerType.AUDIO) "Batas 4 track audio tercapai" else "Batas 12 track visual tercapai")
                    continue
                }
                val layer = LayerFactory.media(
                    media.name, media.type, media.path, _playhead.value, media.durationMs,
                    media.aspect, media.hasAudio, p.layers.size
                )
                commit { it.addLayer(layer) }
                _selectedId.value = layer.id
            }
        }
    }

    fun addText(spec: TextSpec) {
        val p = _project.value
        if (!p.canAdd(LayerType.TEXT)) { msg("Batas 12 track visual tercapai"); return }
        val base = LayerFactory.text(spec, _playhead.value, 4f, 0.5f, p.layers.size)
        val layer = TextRaster.refresh(base, p.width, p.height)
        commit { it.addLayer(layer) }
        _selectedId.value = layer.id
    }

    fun updateText(layerId: String, spec: TextSpec) {
        val p = _project.value
        commit { proj ->
            proj.updateLayer(layerId) { l ->
                val renamed = l.copy(text = spec, name = spec.text.take(18).ifBlank { "Teks" })
                TextRaster.refresh(TextAnim.applyPreset(renamed), p.width, p.height)
            }
        }
    }

    fun addShape(kind: ShapeKind) {
        val p = _project.value
        if (!p.canAdd(LayerType.SHAPE)) { msg("Batas 12 track visual tercapai"); return }
        val layer = LayerFactory.shape(kind, _playhead.value, p.layers.size)
        commit { it.addLayer(layer) }
        _selectedId.value = layer.id
    }

    suspend fun importSupportFile(uri: Uri): String? = repo.importSupportFile(projectId, uri)

    // ---------- operasi layer ----------

    fun toggleVisible(id: String) = commit { it.updateLayer(id) { l -> l.copy(visible = !l.visible) } }
    fun toggleLock(id: String) = commit { it.updateLayer(id) { l -> l.copy(locked = !l.locked) } }
    fun reorder(id: String, delta: Int) = live { it.reorder(id, delta) }

    fun moveLayer(id: String, startMs: Long) =
        live { it.updateLayer(id) { l -> if (l.locked) l else LayerOps.moved(l, startMs) } }

    fun trimLayerStart(id: String, startMs: Long) =
        live { it.updateLayer(id) { l -> if (l.locked) l else LayerOps.trimStart(l, startMs) } }

    fun trimLayerEnd(id: String, endMs: Long) =
        live { it.updateLayer(id) { l -> if (l.locked) l else LayerOps.trimEnd(l, endMs) } }

    fun splitSelected() {
        val l = selected() ?: run { msg("Pilih layer terlebih dahulu"); return }
        if (l.locked) { msg("Layer terkunci"); return }
        val parts = LayerOps.split(l, _playhead.value) ?: run { msg("Posisikan playhead di dalam klip"); return }
        if (!_project.value.canAdd(l.type)) { msg("Batas track tercapai, hapus layer lain untuk split"); return }
        commit { it.replaceLayer(l.id, parts.first, parts.second) }
        _selectedId.value = parts.second.id
    }

    fun duplicateSelected() {
        val l = selected() ?: run { msg("Pilih layer terlebih dahulu"); return }
        if (!_project.value.canAdd(l.type)) { msg("Batas track tercapai"); return }
        val copy = LayerOps.duplicate(l)
        commit { it.addLayer(copy) }
        _selectedId.value = copy.id
    }

    fun deleteSelected(ripple: Boolean) {
        val l = selected() ?: run { msg("Pilih layer terlebih dahulu"); return }
        if (l.locked) { msg("Layer terkunci"); return }
        commit { if (ripple) it.rippleRemove(l.id) else it.removeLayer(l.id) }
        _selectedId.value = null
        if (_playhead.value > _project.value.durationMs) seek(_project.value.durationMs)
    }

    fun setSpeed(speed: Float) {
        val l = selected() ?: return
        commit { it.updateLayer(l.id) { x -> LayerOps.withSpeed(x, speed) } }
    }

    fun setVolume(volume: Float) {
        val l = selected() ?: return
        live { it.updateLayer(l.id) { x -> x.withValue(AnimProp.VOLUME, _playhead.value, volume) } }
    }

    /** Mengatur nilai properti pada playhead (auto-keyframe bila properti sudah beranimasi). */
    fun setPropertyValue(prop: AnimProp, value: Float) {
        val l = selected() ?: return
        live { it.updateLayer(l.id) { x -> x.withValue(prop, _playhead.value, value) } }
    }

    fun setFade(inMs: Long?, outMs: Long?) {
        val l = selected() ?: return
        live { it.updateLayer(l.id) { x -> x.copy(fadeInMs = inMs ?: x.fadeInMs, fadeOutMs = outMs ?: x.fadeOutMs) } }
    }

    fun markBeat() {
        val l = selected() ?: run { msg("Pilih layer audio/video"); return }
        val local = _playhead.value - l.startMs
        if (local < 0 || local > l.durationMs) { msg("Playhead di luar klip"); return }
        commit { it.updateLayer(l.id) { x -> x.copy(beats = (x.beats + local).distinct().sorted()) } }
        msg("Beat ditandai di ${local} ms")
    }

    fun extractAudio() {
        val l = selected() ?: run { msg("Pilih layer video"); return }
        if (l.type != LayerType.VIDEO || !l.hasAudio || l.sourcePath == null) { msg("Layer ini tidak punya audio"); return }
        if (!_project.value.canAdd(LayerType.AUDIO)) { msg("Batas 4 track audio tercapai"); return }
        val audio = LayerFactory.media(
            l.name + " (audio)", LayerType.AUDIO, l.sourcePath, l.startMs, l.sourceDurationMs,
            1f, true, 0
        ).copy(sourceInMs = l.sourceInMs, durationMs = l.durationMs, speed = l.speed)
        commit { p -> p.addLayer(audio).updateLayer(l.id) { x -> x.copy(hasAudio = false) } }
        _selectedId.value = audio.id
        msg("Audio diekstrak ke track audio")
    }

    // ---------- efek & transisi ----------

    fun addEffect(def: EffectDef, file: String? = null) {
        val l = selected() ?: run { msg("Pilih layer terlebih dahulu"); return }
        val isAudioEffect = def.category == EffectCategory.AUDIO
        if (isAudioEffect && !(l.type == LayerType.AUDIO || (l.type == LayerType.VIDEO && l.hasAudio))) {
            msg("Ducking hanya untuk layer yang punya audio"); return
        }
        if (!isAudioEffect && !l.type.isVisual) { msg("Efek visual tidak berlaku untuk layer audio"); return }
        if (def.needsFile && file == null) { msg("Pilih berkas .cube terlebih dahulu"); return }
        commit { it.updateLayer(l.id) { x -> x.copy(effects = x.effects + EffectCatalog.create(def, file)) } }
    }

    fun removeEffect(instanceId: String) {
        val l = selected() ?: return
        commit { it.updateLayer(l.id) { x -> x.copy(effects = x.effects.filter { e -> e.id != instanceId }) } }
    }

    fun toggleEffect(instanceId: String) {
        val l = selected() ?: return
        commit { it.updateLayer(l.id) { x -> x.copy(effects = x.effects.map { e -> if (e.id == instanceId) e.copy(enabled = !e.enabled) else e }) } }
    }

    fun setEffectParam(instanceId: String, key: String, value: Float) {
        val l = selected() ?: return
        live {
            it.updateLayer(l.id) { x ->
                x.copy(effects = x.effects.map { e -> if (e.id == instanceId) e.copy(params = e.params + (key to value)) else e })
            }
        }
    }

    fun applyTransition(kind: TransitionKind) {
        val l = selected() ?: run { msg("Pilih layer terlebih dahulu"); return }
        if (!l.type.isVisual) { msg("Transisi hanya untuk layer visual"); return }
        commit { it.updateLayer(l.id) { x -> Transitions.apply(x, kind) } }
    }

    // ---------- keyframe ----------

    fun addKeyframe(prop: AnimProp) {
        val l = selected() ?: run { msg("Pilih layer terlebih dahulu"); return }
        if (!l.isActiveAt(_playhead.value)) { msg("Playhead harus berada di dalam klip"); return }
        commit { it.updateLayer(l.id) { x -> x.withKeyframeAt(prop, _playhead.value) } }
    }

    fun removeKeyframe(prop: AnimProp) {
        val l = selected() ?: return
        val local = _playhead.value - l.startMs
        val near = KeyframeInterpolator.findNear(l.tracks[prop].orEmpty(), local, KEYFRAME_TOLERANCE_MS)
        if (near == null) { msg("Tidak ada keyframe di posisi playhead"); return }
        commit { it.updateLayer(l.id) { x -> x.withoutKeyframeAt(prop, near.timeMs) } }
    }

    fun jumpKeyframe(prop: AnimProp, forward: Boolean) {
        val l = selected() ?: return
        val kfs = l.tracks[prop].orEmpty()
        val local = _playhead.value - l.startMs
        val target = if (forward) KeyframeInterpolator.nextTime(kfs, local + 1) else KeyframeInterpolator.previousTime(kfs, local - 1)
        if (target != null) seek(l.startMs + target)
    }

    fun setEasing(prop: AnimProp, localMs: Long, easing: Easing) {
        val l = selected() ?: return
        live { it.updateLayer(l.id) { x -> x.withEasingAt(prop, localMs, easing) } }
    }

    fun setKeyframeValue(prop: AnimProp, localMs: Long, value: Float) {
        val l = selected() ?: return
        live {
            it.updateLayer(l.id) { x ->
                val kfs = x.tracks[prop].orEmpty()
                val existing = kfs.firstOrNull { k -> k.timeMs == localMs } ?: return@updateLayer x
                x.copy(tracks = x.tracks + (prop to KeyframeInterpolator.upsert(kfs, existing.copy(value = value.coerceIn(prop.min, prop.max)))))
            }
        }
    }

    fun copyCurve(easing: Easing) {
        _copiedCurve.value = easing
        msg("Kurva disalin")
    }

    fun pasteCurve(prop: AnimProp, localMs: Long) {
        val e = _copiedCurve.value ?: run { msg("Belum ada kurva yang disalin"); return }
        val l = selected() ?: return
        commit { it.updateLayer(l.id) { x -> x.withEasingAt(prop, localMs, e) } }
    }

    // ---------- transformasi lewat gestur kanvas ----------

    fun transformSelected(dxFrac: Float, dyFrac: Float, zoomFactor: Float, rotDeg: Float) {
        val id = _selectedId.value ?: return
        val t = _playhead.value
        live { p ->
            p.updateLayer(id) { l ->
                if (l.locked || !l.type.isVisual) return@updateLayer l
                var n = l
                if (dxFrac != 0f) n = n.withValue(AnimProp.POSITION_X, t, l.valueAt(AnimProp.POSITION_X, t) + dxFrac)
                if (dyFrac != 0f) n = n.withValue(AnimProp.POSITION_Y, t, l.valueAt(AnimProp.POSITION_Y, t) + dyFrac)
                if (abs(zoomFactor - 1f) > 0.0001f) {
                    n = n.withValue(AnimProp.SCALE_X, t, l.valueAt(AnimProp.SCALE_X, t) * zoomFactor)
                    n = n.withValue(AnimProp.SCALE_Y, t, l.valueAt(AnimProp.SCALE_Y, t) * zoomFactor)
                }
                if (rotDeg != 0f) n = n.withValue(AnimProp.ROTATION, t, l.valueAt(AnimProp.ROTATION, t) + rotDeg)
                n
            }
        }
    }

    /** Skala satu sumbu (handle sisi) atau kedua sumbu (handle sudut). */
    fun scaleSelectedAxes(factorX: Float, factorY: Float) {
        val id = _selectedId.value ?: return
        val t = _playhead.value
        live { p ->
            p.updateLayer(id) { l ->
                if (l.locked || !l.type.isVisual) return@updateLayer l
                l.withValue(AnimProp.SCALE_X, t, l.valueAt(AnimProp.SCALE_X, t) * factorX)
                    .withValue(AnimProp.SCALE_Y, t, l.valueAt(AnimProp.SCALE_Y, t) * factorY)
            }
        }
    }

    // ---------- pengaturan proyek & ekspor ----------

    fun renameProject(name: String) = commit { it.copy(name = name.ifBlank { it.name }) }

    fun setFps(fps: Int) = commit { it.copy(fps = fps) }

    fun setCanvas(preset: CanvasPreset) {
        commit { p ->
            val resized = p.copy(width = preset.width, height = preset.height)
            TextRaster.refreshAll(resized)
        }
    }

    fun startExport(s: ExportSettings) {
        viewModelScope.launch {
            settings.saveExportSettings(s)
            repo.save(_project.value)
            dirty = false
            exportManager.start(projectId, s)
        }
    }

    fun cancelExport() = exportManager.cancel()
    fun dismissExport() = exportManager.dismiss()

    companion object {
        private const val AUTOSAVE_MS = 30_000L
        private const val MAX_UNDO = 50
        private const val KEYFRAME_TOLERANCE_MS = 80L
    }
}
