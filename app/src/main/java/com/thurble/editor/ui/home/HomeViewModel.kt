package com.thurble.editor.ui.home

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thurble.editor.data.ProjectEntity
import com.thurble.editor.data.ProjectRepository
import com.thurble.editor.data.SettingsStore
import com.thurble.editor.data.SortOrder
import com.thurble.editor.domain.CanvasPreset
import com.thurble.editor.domain.LayerFactory
import com.thurble.editor.domain.ShapeKind
import com.thurble.editor.domain.TemplateDef
import com.thurble.editor.domain.TemplateStyle
import com.thurble.editor.domain.Templates
import com.thurble.editor.domain.ThurbleProject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class ElementDef(val id: String, val title: String, val subtitle: String)

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: ProjectRepository,
    private val settings: SettingsStore
) : ViewModel() {

    val sortOrder: StateFlow<SortOrder> = settings.sortOrder.stateIn(viewModelScope, SharingStarted.Eagerly, SortOrder.DATE)
    val profilePhotoUri: StateFlow<String?> = settings.profilePhotoUri.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val experience: StateFlow<Int> = settings.experience.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    fun setProfilePhoto(uri: String?) {
        viewModelScope.launch { settings.setProfilePhotoUri(uri) }
    }

    val projects: StateFlow<List<ProjectEntity>> = combine(repo.observeProjects(), sortOrder) { list, sort ->
        when (sort) {
            SortOrder.DATE -> list.sortedByDescending { it.updatedAt }
            SortOrder.NAME -> list.sortedBy { it.name.lowercase() }
            SortOrder.DURATION -> list.sortedByDescending { it.durationMs }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val userTemplates: StateFlow<List<ProjectEntity>> =
        repo.observeTemplates().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val presets: List<TemplateDef> = Templates.all

    val elements = listOf(
        ElementDef("TITLE_BOUNCE", "Judul Bounce", "Teks memantul saat muncul"),
        ElementDef("TYPEWRITER", "Mesin Ketik", "Teks muncul huruf demi huruf"),
        ElementDef("WAVE", "Gelombang", "Teks bergoyang berirama"),
        ElementDef("SPOTLIGHT", "Sorotan", "Lingkaran sorot dengan teks"),
        ElementDef("RECT", "Persegi", "Bentuk persegi yang dapat dianimasikan"),
        ElementDef("ELLIPSE", "Lingkaran", "Bentuk lingkaran yang dapat dianimasikan")
    )

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun consumeMessage() { _message.value = null }

    fun setSort(order: SortOrder) {
        viewModelScope.launch { settings.setSortOrder(order) }
    }

    fun createBlank(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            runCatching { repo.createBlank("Proyek Baru ${repo.projectCount() + 1}", CanvasPreset.PORTRAIT) }
                .onSuccess { onCreated(it.id) }
                .onFailure { _message.value = "Proyek gagal dibuat: ${it.localizedMessage ?: "coba lagi"}" }
        }
    }

    fun createFromPreset(def: TemplateDef, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            runCatching { repo.createFromTemplate(def, "Proyek Baru ${repo.projectCount() + 1}") }
                .onSuccess { onCreated(it.id) }
                .onFailure { _message.value = "Template gagal dibuat: ${it.localizedMessage ?: "coba lagi"}" }
        }
    }

    fun createFromUserTemplate(entity: ProjectEntity, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val id = repo.duplicate(entity.id, asTemplate = false, newName = "Proyek Baru ${repo.projectCount() + 1}")
            if (id != null) onCreated(id) else _message.value = "Template tidak dapat dibuka"
        }
    }

    fun createElement(def: ElementDef, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val name = "Proyek Baru ${repo.projectCount() + 1}"
            val p: ThurbleProject = when (def.id) {
                "RECT" -> repo.createBlank(name).let { base ->
                    base.addLayer(LayerFactory.shape(ShapeKind.RECTANGLE, 0L, 0)).also { repo.save(it) }
                }
                "ELLIPSE" -> repo.createBlank(name).let { base ->
                    base.addLayer(LayerFactory.shape(ShapeKind.ELLIPSE, 0L, 0)).also { repo.save(it) }
                }
                else -> {
                    val style = runCatching { TemplateStyle.valueOf(def.id) }.getOrDefault(TemplateStyle.TITLE_BOUNCE)
                    repo.createFromTemplate(TemplateDef("el_${def.id}", def.title, CanvasPreset.PORTRAIT, style), name)
                }
            }
            onCreated(p.id)
        }
    }

    fun rename(id: String, name: String) {
        viewModelScope.launch { repo.rename(id, name.ifBlank { "Proyek" }) }
    }

    fun delete(id: String) {
        viewModelScope.launch { repo.delete(id) }
    }

    fun duplicate(id: String) {
        viewModelScope.launch {
            repo.duplicate(id)
            _message.value = "Proyek diduplikat"
        }
    }

    fun saveAsTemplate(id: String) {
        viewModelScope.launch {
            repo.duplicate(id, asTemplate = true)
            _message.value = "Disimpan ke Template Anda"
        }
    }

    fun export(id: String, uri: Uri, xml: Boolean) {
        viewModelScope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri) ?: error("Tidak bisa menulis berkas")
                    if (xml) repo.exportXml(id, out) else repo.exportThurble(id, out)
                }
            }.isSuccess
            _message.value = if (ok) "Proyek diekspor" else "Ekspor proyek gagal"
        }
    }

    fun importFile(uri: Uri, onOpen: (String) -> Unit) {
        viewModelScope.launch {
            val r = repo.importProjectFile(uri)
            if (r == null) {
                _message.value = "Berkas proyek tidak dapat dibaca"
            } else {
                _message.value = if (r.skippedLayers > 0) "Diimpor; ${r.skippedLayers} layer media dilewati karena berkasnya tidak ada. Gunakan .thurble untuk membawa media." else "Proyek diimpor"
                onOpen(r.project.id)
            }
        }
    }
}
