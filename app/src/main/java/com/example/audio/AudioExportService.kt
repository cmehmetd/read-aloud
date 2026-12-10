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

        val job = AudioExportCoordinator.consumePendingJob()
        if (job == null) {
            stopForegroundSafely()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        serviceScope.launch {
            runExportJob(job, startId)
        }
        return START_NOT_STICKY
    }

    private suspend fun runExportJob(job: BackgroundExportJob, startId: Int) {
        val ttsManager = AudioExportCoordinator.getOrCreateTtsManager(applicationContext)
        val tempDir = File(cacheDir, "tts_segments_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        val tempAudioFiles = mutableListOf<File>()
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        try {
            ttsManager.stopPlayback()
            when (job) {
                is BackgroundExportJob.AudioJob -> {
                    val requests = job.segments.map { (voiceName, rawText) ->
                        OfflineTtsManager.TtsTimelineRequest(
                            voiceName = voiceName,
                            text = rawText,
                            rate = job.speechRate,
                            pitch = job.speechPitch
                        )
                    }
                    val synthesized = ttsManager.synthesizeTimelineToWav(
                        requests = requests,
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

                    val exportItems = synthesized.map { item ->
                        when (item) {
                            is OfflineTtsManager.SynthesizedTimelineItem.AudioSegment -> {
                                tempAudioFiles.add(item.file)
                                OfflineAudioExporter.ExportAudioItem.AudioFile(item.file)
                            }
                            is OfflineTtsManager.SynthesizedTimelineItem.Silence -> {
                                OfflineAudioExporter.ExportAudioItem.Silence(item.durationMs)
                            }
                        }
                    }

                    val savedResult = OfflineAudioExporter.exportTimeline(
                        context = applicationContext,
                        items = exportItems,
                        format = job.format,
                        saveTreeUriString = job.saveTreeUriString,
                        filePrefix = job.filePrefix,
                        insertPauseBetweenSpeech = job.insertPauseBetweenSegments,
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
                            subtitle = job.format.label,
                            isUserDeletable = true,
                            isVideo = false
                        )
                    }
                    AudioExportCoordinator.finishSuccess(successMsg, trackItem)
                    postResultNotification(
                        title = getString(R.string.notif_export_complete_title),
                        message = savedResult.fileName
                    )
                }

                is BackgroundExportJob.VideoJob -> {
                    val savedResult = com.example.video.MarkdownVideoExporter.exportMarkdownVideo(
                        context = applicationContext,
                        ttsManager = ttsManager,
                        script = job.script,
                        fallbackVoiceName = job.fallbackVoiceName,
                        speechRate = job.speechRate,
                        speechPitch = job.speechPitch,
                        saveTreeUriString = job.saveTreeUriString,
                        filePrefix = job.filePrefix,
                        onStageProgress = { stageLabel, fraction ->
                            AudioExportCoordinator.updateProgress(stageLabel, fraction)
                            notificationManager.notify(
                                FOREGROUND_NOTIFICATION_ID,
                                buildProgressNotification(stageLabel, (fraction * 100).toInt())
                            )
                        }
                    )

                    val successMsg = getString(R.string.msg_video_saved_successfully, savedResult.fileName)
                    val trackItem = savedResult.uriString?.let { uriStr ->
                        com.example.model.AudioTrackItem(
                            uriString = uriStr,
                            title = savedResult.fileName,
                            subtitle = "MP4",
                            isUserDeletable = true,
                            isVideo = true
                        )
                    }
                    AudioExportCoordinator.finishSuccess(successMsg, trackItem)
                    postResultNotification(
                        title = getString(R.string.notif_video_complete_title),
                        message = savedResult.fileName
                    )
                }
            }
        } catch (t: Throwable) {
            val isVideo = job is BackgroundExportJob.VideoJob
            val errorMsg = getString(
                if (isVideo) R.string.msg_video_save_error else R.string.msg_save_error,
                t.localizedMessage ?: "Bilinmeyen hata"
            )
            AudioExportCoordinator.finishError(errorMsg)
            postResultNotification(
                title = getString(if (isVideo) R.string.notif_video_failed_title else R.string.notif_export_failed_title),
                message = t.localizedMessage ?: "Bilinmeyen hata"
            )
        } finally {
            tempAudioFiles.forEach { it.delete() }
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
