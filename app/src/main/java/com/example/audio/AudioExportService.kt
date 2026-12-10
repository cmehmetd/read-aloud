package com.example.audio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

class AudioExportService : Service() {

    companion object {
        private const val CHANNEL_ID = "read_aloud_export_channel"
        private const val FOREGROUND_NOTIFICATION_ID = 1001
        private const val RESULT_NOTIFICATION_ID = 1002
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        val initialNotification = buildProgressNotification(
            contentText = getString(R.string.label_exporting),
            progressPercent = 5
        )
        startAsForeground(initialNotification)

        val request = AudioExportCoordinator.consumePendingRequest()
        if (request == null) {
            stopForegroundSafely()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        serviceScope.launch {
            runExport(request, startId)
        }
        return START_NOT_STICKY
    }

    private suspend fun runExport(request: AudioExportRequest, startId: Int) {
        val ttsManager = AudioExportCoordinator.getOrCreateTtsManager(applicationContext)
        val tempDir = File(cacheDir, "tts_segments_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        var segmentFiles: List<File> = emptyList()
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        try {
            ttsManager.stopPlayback()
            segmentFiles = ttsManager.synthesizeSegmentsToWav(
                segments = request.segments,
                rate = request.speechRate,
                pitch = request.speechPitch,
                tempDir = tempDir,
                onProgress = { completed, total ->
                    val fraction = if (total > 0) (completed.toFloat() / total.toFloat()) * 0.70f else 0.1f
                    val status = if (total > 1) {
                        "Ses sentezleniyor ($completed/$total)..."
                    } else {
                        "Ses sentezleniyor..."
                    }
                    AudioExportCoordinator.updateProgress(status, fraction.coerceAtLeast(0.05f))
                    notificationManager.notify(
                        FOREGROUND_NOTIFICATION_ID,
                        buildProgressNotification(status, (fraction * 100).toInt())
                    )
                }
            )

            val savedResult = OfflineAudioExporter.exportSegments(
                context = applicationContext,
                segmentFiles = segmentFiles,
                format = request.format,
                saveTreeUriString = request.saveTreeUriString,
                filePrefix = request.filePrefix,
                insertPauseBetweenSegments = request.insertPauseBetweenSegments,
                onStageProgress = { stageLabel, fraction ->
                    AudioExportCoordinator.updateProgress(stageLabel, fraction)
                    notificationManager.notify(
                        FOREGROUND_NOTIFICATION_ID,
                        buildProgressNotification(stageLabel, (fraction * 100).toInt())
                    )
                }
            )

            val successMsg = getString(R.string.msg_saved_successfully, savedResult.fileName)
            val trackItem = savedResult.uriString?.let { uriStr ->
                com.example.model.AudioTrackItem(
                    uriString = uriStr,
                    title = savedResult.fileName,
                    subtitle = request.format.label,
                    isUserDeletable = true
                )
            }
            AudioExportCoordinator.finishSuccess(successMsg, trackItem)
            postResultNotification(
                title = getString(R.string.notif_export_complete_title),
                message = savedResult.fileName
            )
        } catch (t: Throwable) {
            val errorMsg = getString(
                R.string.msg_save_error,
                t.localizedMessage ?: "Bilinmeyen hata"
            )
            AudioExportCoordinator.finishError(errorMsg)
            postResultNotification(
                title = getString(R.string.notif_export_failed_title),
                message = t.localizedMessage ?: "Bilinmeyen hata"
            )
        } finally {
            segmentFiles.forEach { it.delete() }
            tempDir.deleteRecursively()
            stopForegroundSafely()
            stopSelf(startId)
        }
    }

    private fun startAsForeground(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                FOREGROUND_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(FOREGROUND_NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundSafely() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_export_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_export_desc)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildProgressNotification(
        contentText: String,
        progressPercent: Int
    ): android.app.Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.notif_export_title))
            .setContentText("$contentText (%$progressPercent)")
            .setProgress(100, progressPercent.coerceIn(0, 100), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .build()
    }

    private fun postResultNotification(title: String, message: String) {
        val openAppIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(RESULT_NOTIFICATION_ID, notification)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
