package com.thurble.editor.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.thurble.editor.domain.CanvasPreset
import com.thurble.editor.domain.Layer
import com.thurble.editor.domain.LayerType
import com.thurble.editor.domain.TemplateDef
import com.thurble.editor.domain.ThurbleProject
import com.thurble.editor.domain.newId
import com.thurble.editor.render.TextRaster
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class ImportedMedia(
    val path: String,
    val name: String,
    val type: LayerType,
    val durationMs: Long,
    val aspect: Float,
    val hasAudio: Boolean
)

data class ImportResult(val project: ThurbleProject, val skippedLayers: Int)

@Singleton
class ProjectRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ProjectDao,
    private val shaders: ShaderStore
) {
    private val root = File(context.filesDir, "projects")

    fun projectDir(id: String): File = File(root, id).also { it.mkdirs() }
    fun assetsDir(id: String): File = File(projectDir(id), "assets").also { it.mkdirs() }

    fun observeProjects(): Flow<List<ProjectEntity>> = dao.observeProjects()
    fun observeTemplates(): Flow<List<ProjectEntity>> = dao.observeTemplates()
    suspend fun projectCount(): Int = dao.countProjects()

    suspend fun load(id: String): ThurbleProject? = withContext(Dispatchers.IO) {
        val e = dao.getById(id) ?: return@withContext null
        runCatching { ProjectCodec.decode(JSONObject(e.json), projectDir(id)) }.getOrNull()
    }

    suspend fun save(project: ThurbleProject) = withContext(Dispatchers.IO) {
        val p = project.copy(updatedAt = System.currentTimeMillis())
        val json = ProjectCodec.toText(p, projectDir(p.id))
        val existing = dao.getById(p.id)
        val thumb = p.layers.firstOrNull { it.visible && (it.type == LayerType.VIDEO || it.type == LayerType.IMAGE) && it.sourcePath != null }?.sourcePath
        dao.upsert(
            ProjectEntity(
                id = p.id, name = p.name, json = json, durationMs = p.durationMs,
                width = p.width, height = p.height, fps = p.fps,
                sizeBytes = json.toByteArray().size.toLong(), thumbPath = thumb,
                createdAt = p.createdAt, updatedAt = p.updatedAt, isTemplate = existing?.isTemplate ?: false
            )
        )
    }

    suspend fun createBlank(name: String, preset: CanvasPreset = CanvasPreset.PORTRAIT): ThurbleProject {
        val p = ThurbleProject(name = name, width = preset.width, height = preset.height)
        save(p)
        return p
    }

    suspend fun createFromTemplate(def: TemplateDef, name: String): ThurbleProject = withContext(Dispatchers.Default) {
        val p = TextRaster.refreshAll(def.build(name))
        save(p)
        p
    }

    suspend fun rename(id: String, name: String) {
        val p = load(id) ?: return
        save(p.copy(name = name))
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        dao.delete(id)
        File(root, id).deleteRecursively()
    }

    suspend fun duplicate(id: String, asTemplate: Boolean = false, newName: String? = null): String? = withContext(Dispatchers.IO) {
        val entity = dao.getById(id) ?: return@withContext null
        val nid = newId()
        val src = projectDir(id)
        val dst = File(root, nid)
        src.copyRecursively(dst, overwrite = true)
        val decoded = ProjectCodec.decode(JSONObject(entity.json), dst)
        val copy = decoded.copy(
            id = nid,
            name = newName ?: (if (asTemplate) entity.name else entity.name + " (salinan)"),
            createdAt = System.currentTimeMillis()
        )
        save(copy)
        if (asTemplate) {
            dao.getById(nid)?.let { dao.upsert(it.copy(isTemplate = true)) }
        }
        nid
    }

    fun displayName(uri: Uri): String {
        var name: String? = null
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) name = c.getString(0)
            }
        }
        return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "berkas"
    }

    private fun copyToAssets(projectId: String, uri: Uri, name: String): File? {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(assetsDir(projectId), "${System.currentTimeMillis()}_$safe")
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
            } ?: return null
            target
        }.getOrNull()
    }

    suspend fun importMedia(projectId: String, uri: Uri): ImportedMedia? = withContext(Dispatchers.IO) {
        val name = displayName(uri)
        val type = MediaProbe.typeOf(context.contentResolver.getType(uri), name) ?: return@withContext null
        val file = copyToAssets(projectId, uri, name) ?: return@withContext null
        val info = MediaProbe.probe(file, type)
        if (info == null) {
            file.delete()
            return@withContext null
        }
        ImportedMedia(file.absolutePath, name.substringBeforeLast('.'), type, info.durationMs, info.aspect, info.hasAudio)
    }

    /** Menyalin berkas pendukung (font .ttf/.otf, LUT .cube) ke folder aset proyek. */
    suspend fun importSupportFile(projectId: String, uri: Uri): String? = withContext(Dispatchers.IO) {
        copyToAssets(projectId, uri, displayName(uri))?.absolutePath
    }

    // ---------- .thurble & XML ----------

    suspend fun exportThurble(projectId: String, out: OutputStream) = withContext(Dispatchers.IO) {
        val project = load(projectId) ?: return@withContext
        val dir = projectDir(projectId)
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("project.json"))
            zip.write(ProjectCodec.toText(project, dir).toByteArray())
            zip.closeEntry()
            assetsDir(projectId).listFiles()?.forEach { f ->
                if (f.isFile) {
                    zip.putNextEntry(ZipEntry("assets/${f.name}"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            shaders.names.forEach { n ->
                zip.putNextEntry(ZipEntry("shaders/$n.frag"))
                zip.write(shaders.source(n).toByteArray())
                zip.closeEntry()
            }
            project.layers.forEach { l ->
                l.tracks.forEach { (prop, kfs) ->
                    zip.putNextEntry(ZipEntry("curves/${l.id}_${prop.name}.json"))
                    zip.write(ProjectCodec.encodeKeyframes(kfs).toString(2).toByteArray())
                    zip.closeEntry()
                }
            }
        }
    }

    suspend fun exportXml(projectId: String, out: OutputStream) = withContext(Dispatchers.IO) {
        val project = load(projectId) ?: return@withContext
        val xml = JsonXml.toXml(ProjectCodec.encode(project, projectDir(projectId)))
        out.use { it.write(xml.toByteArray()) }
    }

    /** Impor berkas .thurble (ZIP) atau XML proyek; mengembalikan proyek baru yang sudah disimpan. */
    suspend fun importProjectFile(uri: Uri): ImportResult? = withContext(Dispatchers.IO) {
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            ?: return@withContext null
        val isZip = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        val nid = newId()
        val dir = projectDir(nid)
        var skipped = 0
        val json: JSONObject = runCatching {
            if (isZip) {
                var text: String? = null
                ZipInputStream(bytes.inputStream()).use { zin ->
                    var e = zin.nextEntry
                    while (e != null) {
                        if (!e.isDirectory) {
                            if (e.name == "project.json") {
                                text = zin.readBytes().toString(Charsets.UTF_8)
                            } else if (e.name.startsWith("assets/")) {
                                val target = File(dir, e.name).canonicalFile
                                if (target.path.startsWith(dir.canonicalPath + File.separator)) {
                                    target.parentFile?.mkdirs()
                                    target.outputStream().use { zin.copyTo(it) }
                                }
                            }
                        }
                        zin.closeEntry()
                        e = zin.nextEntry
                    }
                }
                JSONObject(text ?: error("project.json tidak ada"))
            } else {
                JsonXml.fromXml(bytes.toString(Charsets.UTF_8))
            }
        }.getOrNull() ?: run { dir.deleteRecursively(); return@withContext null }

        var project = ProjectCodec.decode(json, dir)
        val kept = project.layers.filter { l ->
            val needsFile = l.type == LayerType.VIDEO || l.type == LayerType.IMAGE || l.type == LayerType.AUDIO
            !needsFile || (l.sourcePath != null && File(l.sourcePath).exists())
        }
        skipped = project.layers.size - kept.size
        project = project.copy(id = nid, layers = kept, createdAt = System.currentTimeMillis())
        project = TextRaster.refreshAll(project)
        save(project)
        ImportResult(project, skipped)
    }
}
