package com.thurble.editor.export

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.thurble.editor.domain.ExportSettings
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Foreground service: menjaga ekspor tetap berjalan saat app di latar belakang dan menampilkan notifikasi progres. */
@AndroidEntryPoint
class ExportService : Service() {

    @Inject lateinit var engine: ExportEngine
    @Inject lateinit var bus: ExportProgressBus

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var notifier: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            if (job?.isActive == true) job?.cancel() else stopSelf()
            return START_NOT_STICKY
        }
        val projectId = intent?.getStringExtra(ExportRequest.KEY_PROJECT)
        if (projectId == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val settings: ExportSettings = ExportRequest.settingsFrom { key -> intent?.getStringExtra(key) }
        ServiceCompat.startForeground(
            this, ExportNotifications.ID_PROGRESS,
            ExportNotifications.progress(this, "Mengekspor video", 0, "Menyiapkan"),
            ExportNotifications.foregroundType()
        )
        if (job?.isActive == true) return START_NOT_STICKY

        val nm = getSystemService(NotificationManager::class.java)
        notifier = scope.launch {
            bus.state.collect { st ->
                if (st is ExportState.Running) {
                    nm.notify(
                        ExportNotifications.ID_PROGRESS,
                        ExportNotifications.progress(this@ExportService, "Mengekspor ${st.projectName}", (st.progress * 100).toInt(), st.stage)
                    )
                }
            }
        }
        job = scope.launch {
            val result = engine.export(projectId, settings)
            notifier?.cancel()
            ServiceCompat.stopForeground(this@ExportService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            when (result) {
                is ExportState.Done -> nm.notify(
                    ExportNotifications.ID_DONE,
                    ExportNotifications.finished(this@ExportService, "Ekspor selesai", "Tersimpan: ${result.displayName}")
                )
                is ExportState.Failed -> nm.notify(
                    ExportNotifications.ID_DONE,
                    ExportNotifications.finished(this@ExportService, "Ekspor gagal", result.message.take(120))
                )
                else -> Unit
            }
            stopSelf()
        }
        job?.invokeOnCompletion { cause ->
            if (cause != null) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_CANCEL = "com.thurble.editor.action.CANCEL_EXPORT"

        fun startIntent(ctx: Context, projectId: String, settings: ExportSettings): Intent =
            Intent(ctx, ExportService::class.java).also { i ->
                ExportRequest.encode(projectId, settings).forEach { (k, v) -> i.putExtra(k, v) }
            }

        fun cancelIntent(ctx: Context): Intent =
            Intent(ctx, ExportService::class.java).setAction(ACTION_CANCEL)
    }
}
