package com.tingeltangel.videoeditor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.tingeltangel.videoeditor.engine.api.ExportEngine
import com.tingeltangel.videoeditor.engine.api.ExportResult
import com.tingeltangel.videoeditor.engine.api.ExportState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Vordergrund-Dienst während eines Exports: Android beendet die App dann nicht, wenn sie in den
 * Hintergrund geht, und die Benachrichtigung zeigt Fortschritt und Restzeit (mit „Abbrechen“).
 * Der Export selbst läuft in der Engine; der Dienst beobachtet nur.
 */
class ExportService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        val exporter = (application as VideoEditorApplication).container.exporter
        val first = notification(exporter.state.value)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(ID, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(ID, first)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Vordergrund-Dienst nicht erlaubt – Export läuft trotzdem weiter", t)
        }
        scope.launch {
            exporter.state.collect { state ->
                getSystemService(NotificationManager::class.java)?.notify(ID, notification(state))
                if (state !is ExportState.Running) {
                    stopForeground(STOP_FOREGROUND_DETACH)
                    if (state is ExportState.Done && state.result is ExportResult.Cancelled) getSystemService(NotificationManager::class.java)?.cancel(ID)
                    stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) (application as VideoEditorApplication).container.exporter.cancel()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(state: ExportState): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val builder = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this))
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
        when (state) {
            is ExportState.Running -> {
                val percent = (state.fraction * 100).toInt()
                val rest = state.remainingMs?.let { " · noch ca. ${(it + 999) / 1000} s" } ?: ""
                val cancel = PendingIntent.getService(this, 1, Intent(this, ExportService::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE)
                builder.setContentTitle("Export: ${state.projectName}")
                    .setContentText("${state.phase.label} · $percent %$rest")
                    .setProgress(100, percent, state.framesTotal == 0L)
                    .setOngoing(true)
                    .addAction(Notification.Action.Builder(null, "Abbrechen", cancel).build())
            }
            is ExportState.Done -> when (val r = state.result) {
                is ExportResult.Success -> builder.setContentTitle("Export fertig").setContentText("${r.displayName} · in der Mediathek").setAutoCancel(true)
                is ExportResult.Failure -> builder.setContentTitle("Export fehlgeschlagen").setContentText(r.reason).setAutoCancel(true)
                else -> builder.setContentTitle("Export abgebrochen").setAutoCancel(true)
            }
            ExportState.Idle -> builder.setContentTitle("Export")
        }
        return builder.build()
    }

    companion object {
        private const val TAG = "ExportService"
        private const val CHANNEL = "export"
        private const val ID = 4711
        private const val ACTION_CANCEL = "com.tingeltangel.videoeditor.EXPORT_CANCEL"

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL) == null) {
                manager.createNotificationChannel(NotificationChannel(CHANNEL, "Export", NotificationManager.IMPORTANCE_LOW).apply { description = "Fortschritt laufender Exporte" })
            }
        }

        /** Startet den Dienst, sobald ein Export läuft. */
        fun observe(context: Context, exporter: ExportEngine) {
            val app = context.applicationContext
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
                exporter.state.map { it is ExportState.Running }.distinctUntilChanged().collect { running ->
                    if (!running) return@collect
                    try {
                        val intent = Intent(app, ExportService::class.java)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) app.startForegroundService(intent) else app.startService(intent)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Dienst für den Export nicht startbar – Export läuft trotzdem weiter", t)
                    }
                }
            }
        }
    }
}
