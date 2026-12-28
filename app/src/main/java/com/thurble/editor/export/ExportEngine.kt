package com.thurble.editor.export

import android.content.Context
import android.graphics.Bitmap
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.ReturnCode
import com.thurble.editor.data.ProjectRepository
import com.thurble.editor.domain.ExportFormat
import com.thurble.editor.domain.ExportSettings
import com.thurble.editor.domain.LayerType
import com.thurble.editor.render.TextRaster
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** Menjalankan ekspor: raster teks/bentuk -> susun perintah FFmpeg -> eksekusi (1-2 pass) -> simpan ke MediaStore. */
@Singleton
class ExportEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: ProjectRepository,
    private val bus: ExportProgressBus
) {
    suspend fun export(projectId: String, settings: ExportSettings): ExportState {
        val result = try {
            runExport(projectId, settings.normalized())
        } catch (e: CancellationException) {
            bus.set(ExportState.Failed("Ekspor dibatalkan"))
            throw e
        } catch (e: Throwable) {
            ExportState.Failed("Ekspor gagal: ${e.message ?: e.javaClass.simpleName}")
        }
        bus.set(result)
        return result
    }

    private suspend fun runExport(projectId: String, s: ExportSettings): ExportState = withContext(Dispatchers.IO) {
        val project = repository.load(projectId) ?: return@withContext ExportState.Failed("Proyek tidak ditemukan")
        if (project.layers.none { it.visible }) return@withContext ExportState.Failed("Proyek kosong: tambahkan klip terlebih dahulu")
        bus.set(ExportState.Running(project.name, 0f, "Menyiapkan layer"))

        val work = File(context.cacheDir, "export/$projectId")
        work.deleteRecursively()
        work.mkdirs()

        val raster = HashMap<String, String>()
        for (layer in project.layers) {
            if (!layer.visible) continue
            val bmp: Bitmap = when (layer.type) {
                LayerType.TEXT -> TextRaster.renderText(layer.text ?: continue, project.height)
                LayerType.SHAPE -> TextRaster.renderShape(layer.shape ?: continue, layer.shapeColor)
                else -> continue
            }
            val f = File(work, "${layer.id}.png")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            raster[layer.id] = f.absolutePath
        }

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeName = project.name.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "thurble" }
        val displayName = "thurble_${safeName}_$stamp.${s.format.ext}"
        val output = File(work, "out.${s.format.ext}")
        val plan = FfmpegCommandBuilder(project, s, raster, work.absolutePath).build(output.absolutePath)

        val total = plan.totalMs.toDouble().coerceAtLeast(1.0)
        for ((index, args) in plan.passes.withIndex()) {
            val stage = if (plan.passes.size > 1) "Pass ${index + 1} dari ${plan.passes.size}" else "Merender video"
            val session = runPass(args.toTypedArray()) { timeMs ->
                val p = ((index + (timeMs / total).coerceIn(0.0, 1.0)) / plan.passes.size).toFloat()
                bus.set(ExportState.Running(project.name, p.coerceIn(0f, 0.99f), stage))
            }
            if (!ReturnCode.isSuccess(session.returnCode)) {
                val log = (session.allLogsAsString ?: "").takeLast(500)
                work.deleteRecursively()
                return@withContext ExportState.Failed("FFmpeg gagal (kode ${session.returnCode}). $log")
            }
        }

        bus.set(ExportState.Running(project.name, 0.995f, "Menyimpan ke galeri"))
        val uri = MediaStoreSaver.save(context, output, displayName, s.format.mime)
        work.deleteRecursively()
        if (uri == null) ExportState.Failed("Gagal menyimpan ke galeri")
        else ExportState.Done(uri, displayName, if (s.format == ExportFormat.GIF) "image/gif" else s.format.mime)
    }

    private suspend fun runPass(args: Array<String>, onTime: (Double) -> Unit): FFmpegSession =
        suspendCancellableCoroutine { cont ->
            val session = FFmpegKit.executeWithArgumentsAsync(
                args,
                { s -> if (cont.isActive) cont.resume(s) },
                { _ -> },
                { stat -> onTime(stat.time.toDouble()) }
            )
            cont.invokeOnCancellation { FFmpegKit.cancel(session.sessionId) }
        }
}
