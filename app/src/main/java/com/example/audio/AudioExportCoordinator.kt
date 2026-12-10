package com.example.audio

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.model.AudioFormat
import com.example.model.ExportProgressState
import com.example.video.MarkdownVideoScript
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface BackgroundExportJob {
    data class AudioJob(
        val segments: List<Pair<String?, String>>,
        val format: AudioFormat,
        val saveTreeUriString: String?,
        val filePrefix: String,
        val insertPauseBetweenSegments: Boolean,
        val speechRate: Float,
        val speechPitch: Float
    ) : BackgroundExportJob

    data class VideoJob(
        val script: MarkdownVideoScript,
        val fallbackVoiceName: String?,
        val saveTreeUriString: String?,
        val filePrefix: String,
        val speechRate: Float,
        val speechPitch: Float
    ) : BackgroundExportJob
}

data class AudioExportRequest(
    val segments: List<Pair<String?, String>>,
    val format: AudioFormat,
    val saveTreeUriString: String?,
    val filePrefix: String,
    val insertPauseBetweenSegments: Boolean,
    val speechRate: Float,
    val speechPitch: Float
)

object AudioExportCoordinator {

    @Volatile
    private var ttsManagerInstance: OfflineTtsManager? = null

    @Volatile
    private var pendingJob: BackgroundExportJob? = null

    private val _exportProgress = MutableStateFlow(ExportProgressState())
    val exportProgress: StateFlow<ExportProgressState> = _exportProgress.asStateFlow()

    private val _exportMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val exportMessages: SharedFlow<String> = _exportMessages.asSharedFlow()

    private val _savedTrackEvents = MutableSharedFlow<com.example.model.AudioTrackItem>(extraBufferCapacity = 4)
    val savedTrackEvents: SharedFlow<com.example.model.AudioTrackItem> = _savedTrackEvents.asSharedFlow()

    fun getOrCreateTtsManager(context: Context): OfflineTtsManager {
        return ttsManagerInstance ?: synchronized(this) {
            ttsManagerInstance ?: OfflineTtsManager(context.applicationContext).also {
                ttsManagerInstance = it
            }
        }
    }

    fun startBackgroundExport(context: Context, request: AudioExportRequest): Boolean {
        return startBackgroundJob(
            context = context,
            job = BackgroundExportJob.AudioJob(
                segments = request.segments,
                format = request.format,
                saveTreeUriString = request.saveTreeUriString,
                filePrefix = request.filePrefix,
                insertPauseBetweenSegments = request.insertPauseBetweenSegments,
                speechRate = request.speechRate,
                speechPitch = request.speechPitch
            ),
            initialStatus = "Arka planda ses hazırlanıyor..."
        )
    }

    fun startBackgroundVideoExport(context: Context, job: BackgroundExportJob.VideoJob): Boolean {
        return startBackgroundJob(
            context = context,
            job = job,
            initialStatus = "Arka planda video hazırlanıyor..."
        )
    }

    private fun startBackgroundJob(
        context: Context,
        job: BackgroundExportJob,
        initialStatus: String
    ): Boolean {
        if (_exportProgress.value.isExporting) {
            return false
        }
        pendingJob = job
        _exportProgress.value = ExportProgressState(
            isExporting = true,
            statusText = initialStatus,
            progress = 0.05f
        )
        val intent = Intent(context.applicationContext, AudioExportService::class.java)
        ContextCompat.startForegroundService(context.applicationContext, intent)
        return true
    }

    internal fun consumePendingJob(): BackgroundExportJob? {
        val job = pendingJob
        pendingJob = null
        return job
    }

    internal fun updateProgress(statusText: String, progress: Float) {
        _exportProgress.value = ExportProgressState(
            isExporting = true,
            statusText = statusText,
            progress = progress.coerceIn(0f, 1f)
        )
    }

    internal fun finishSuccess(
        message: String,
        savedTrack: com.example.model.AudioTrackItem? = null
    ) {
        _exportProgress.value = ExportProgressState(isExporting = false)
        _exportMessages.tryEmit(message)
        if (savedTrack != null) {
            _savedTrackEvents.tryEmit(savedTrack)
        }
    }

    internal fun finishError(message: String) {
        _exportProgress.value = ExportProgressState(isExporting = false)
        _exportMessages.tryEmit(message)
    }
}
