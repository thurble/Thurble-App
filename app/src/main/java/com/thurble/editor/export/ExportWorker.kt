package com.thurble.editor.export

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Cadangan lewat WorkManager bila foreground service tidak boleh dimulai (mis. app sedang di latar belakang). */
@HiltWorker
class ExportWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val engine: ExportEngine,
    private val bus: ExportProgressBus
) : CoroutineWorker(appContext, params) {

    private fun info(percent: Int, text: String): ForegroundInfo =
        ForegroundInfo(
            ExportNotifications.ID_PROGRESS,
            ExportNotifications.progress(applicationContext, "Mengekspor video", percent, text),
            ExportNotifications.foregroundType()
        )

    override suspend fun getForegroundInfo(): ForegroundInfo = info(0, "Menyiapkan")

    override suspend fun doWork(): Result = coroutineScope {
        val projectId = inputData.getString(ExportRequest.KEY_PROJECT) ?: return@coroutineScope Result.failure()
        val settings = ExportRequest.settingsFrom { key -> inputData.getString(key) }
        runCatching { setForeground(info(0, "Menyiapkan")) }
        val collector = launch {
            bus.state.collect { st ->
                if (st is ExportState.Running) {
                    runCatching { setForeground(info((st.progress * 100).toInt(), st.stage)) }
                }
            }
        }
        val result = engine.export(projectId, settings)
        collector.cancel()
        if (result is ExportState.Done) Result.success() else Result.failure()
    }

    companion object {
        const val TAG = "thurble_export"
    }
}
