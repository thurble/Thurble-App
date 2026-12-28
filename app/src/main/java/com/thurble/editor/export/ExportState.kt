package com.thurble.editor.export

import android.net.Uri
import com.thurble.editor.domain.ExportCodec
import com.thurble.editor.domain.ExportFormat
import com.thurble.editor.domain.ExportResolution
import com.thurble.editor.domain.ExportSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val projectName: String, val progress: Float, val stage: String) : ExportState
    data class Done(val uri: Uri, val displayName: String, val mime: String) : ExportState
    data class Failed(val message: String) : ExportState
}

/** Bus status ekspor bersama (service, worker, dan UI). */
@Singleton
class ExportProgressBus @Inject constructor() {
    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state.asStateFlow()

    fun set(state: ExportState) { _state.value = state }
    fun reset() { _state.value = ExportState.Idle }
}

/** Serialisasi permintaan ekspor ke Intent extras / WorkManager Data (semua sebagai String). */
object ExportRequest {
    const val KEY_PROJECT = "project_id"
    private const val KEY_RES = "res"
    private const val KEY_FPS = "fps"
    private const val KEY_BITRATE = "bitrate"
    private const val KEY_CODEC = "codec"
    private const val KEY_FORMAT = "format"
    private const val KEY_TWO_PASS = "two_pass"

    fun encode(projectId: String, s: ExportSettings): Map<String, String> = mapOf(
        KEY_PROJECT to projectId,
        KEY_RES to s.resolution.name,
        KEY_FPS to s.fps.toString(),
        KEY_BITRATE to s.bitrateMbps.toString(),
        KEY_CODEC to s.codec.name,
        KEY_FORMAT to s.format.name,
        KEY_TWO_PASS to s.twoPass.toString()
    )

    fun settingsFrom(get: (String) -> String?): ExportSettings = ExportSettings(
        resolution = runCatching { ExportResolution.valueOf(get(KEY_RES) ?: "") }.getOrDefault(ExportResolution.P1080),
        fps = get(KEY_FPS)?.toIntOrNull() ?: 30,
        bitrateMbps = get(KEY_BITRATE)?.toIntOrNull() ?: 8,
        codec = runCatching { ExportCodec.valueOf(get(KEY_CODEC) ?: "") }.getOrDefault(ExportCodec.H264),
        format = runCatching { ExportFormat.valueOf(get(KEY_FORMAT) ?: "") }.getOrDefault(ExportFormat.MP4),
        twoPass = get(KEY_TWO_PASS)?.toBooleanStrictOrNull() ?: true
    ).normalized()
}
