package com.thurble.editor.export

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.thurble.editor.domain.ExportSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ExportManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bus: ExportProgressBus
) {
    val state = bus.state

    fun start(projectId: String, settings: ExportSettings) {
        bus.set(ExportState.Running("", 0f, "Menyiapkan"))
        try {
            ContextCompat.startForegroundService(context, ExportService.startIntent(context, projectId, settings))
        } catch (e: Exception) {
            val data = workDataOf(*ExportRequest.encode(projectId, settings).map { it.key to it.value }.toTypedArray())
            val request = OneTimeWorkRequestBuilder<ExportWorker>()
                .setInputData(data)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .addTag(ExportWorker.TAG)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(ExportWorker.TAG, ExistingWorkPolicy.REPLACE, request)
        }
    }

    fun cancel() {
        runCatching { context.startService(ExportService.cancelIntent(context)) }
        WorkManager.getInstance(context).cancelAllWorkByTag(ExportWorker.TAG)
    }

    fun dismiss() = bus.reset()
}
