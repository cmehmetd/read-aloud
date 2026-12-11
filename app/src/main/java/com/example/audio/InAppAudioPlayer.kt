package com.example.audio

import android.content.ContentUris
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.SurfaceHolder
import com.example.model.AudioTrackItem
import com.example.model.PlayerPlaybackState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class InAppAudioPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null
    private var activeFocusRequest: AudioFocusRequest? = null
    private var videoSurfaceHolder: SurfaceHolder? = null
    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()
        }
    }

    private val mediaAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val _playbackState = MutableStateFlow(PlayerPlaybackState())
    val playbackState: StateFlow<PlayerPlaybackState> = _playbackState.asStateFlow()

    fun setVideoSurfaceHolder(holder: SurfaceHolder?) {
        videoSurfaceHolder = holder
        val player = mediaPlayer ?: return
        try {
            if (holder != null && holder.surface?.isValid == true) {
                player.setDisplay(holder)
                player.setScreenOnWhilePlaying(true)
            } else {
                player.setDisplay(null)
                player.setScreenOnWhilePlaying(false)
            }
        } catch (_: Exception) {
        }
    }

    fun playTrack(
        track: AudioTrackItem,
        onError: (String) -> Unit
    ) {
        val current = _playbackState.value.currentTrack
        if (current?.uriString == track.uriString && mediaPlayer != null) {
            togglePlayPause()
            return
        }

        releasePlayerInternal()
        val uri = Uri.parse(track.uriString)
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(mediaAttributes)
            if (track.isVideo) {
                val holder = videoSurfaceHolder
                if (holder != null && holder.surface?.isValid == true) {
                    player.setDisplay(holder)
                    player.setScreenOnWhilePlaying(true)
                }
            }
            player.setDataSource(appContext, uri)
            if (track.isVideo) {
                try {
                    player.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                } catch (_: Exception) {
                }
            }
            player.setOnVideoSizeChangedListener { _, vw, vh ->
                if (vw > 0 && vh > 0) {
                    _playbackState.update { it.copy(videoWidth = vw, videoHeight = vh) }
                }
            }
            player.setOnPreparedListener { prepared ->
                val speed = _playbackState.value.playbackSpeed
                applySpeedSafely(prepared, speed)
                requestAudioFocus()
                prepared.start()
                val vw = try { prepared.videoWidth } catch (_: Exception) { 0 }
                val vh = try { prepared.videoHeight } catch (_: Exception) { 0 }
                _playbackState.update {
                    it.copy(
                        currentTrack = track,
                        isPlaying = true,
                        positionMs = 0L,
                        durationMs = prepared.duration.toLong().coerceAtLeast(0L),
                        videoWidth = if (vw > 0) vw else it.videoWidth,
                        videoHeight = if (vh > 0) vh else it.videoHeight
                    )
                }
                startProgressPolling()
            }
            player.setOnCompletionListener {
                progressJob?.cancel()
                abandonAudioFocus()
                _playbackState.update {
                    it.copy(
                        isPlaying = false,
                        positionMs = it.durationMs
                    )
                }
            }
            player.setOnErrorListener { _, _, _ ->
                releasePlayerInternal()
                _playbackState.update {
                    it.copy(isPlaying = false, positionMs = 0L, videoWidth = 0, videoHeight = 0)
                }
                onError("Ses dosyası oynatılamadı")
                true
            }
            mediaPlayer = player
            _playbackState.update {
                it.copy(
                    currentTrack = track,
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = 0L,
                    videoWidth = 0,
                    videoHeight = 0
                )
            }
            player.prepareAsync()
        } catch (t: Throwable) {
            player.release()
            mediaPlayer = null
            onError(t.localizedMessage ?: "Ses dosyası açılamadı")
        }
    }

    fun togglePlayPause() {
        val player = mediaPlayer ?: return
        try {
            if (player.isPlaying) {
                player.pause()
                progressJob?.cancel()
                abandonAudioFocus()
                _playbackState.update {
                    it.copy(
                        isPlaying = false,
                        positionMs = player.currentPosition.toLong().coerceAtLeast(0L)
                    )
                }
            } else {
                requestAudioFocus()
                applySpeedSafely(player, _playbackState.value.playbackSpeed)
                player.start()
                _playbackState.update { it.copy(isPlaying = true) }
                startProgressPolling()
            }
        } catch (_: Exception) {
        }
    }

    fun pause() {
        val player = mediaPlayer ?: return
        try {
            if (player.isPlaying) {
                player.pause()
            }
        } catch (_: Exception) {
        }
        progressJob?.cancel()
        abandonAudioFocus()
        _playbackState.update { it.copy(isPlaying = false) }
    }

    fun seekTo(positionMs: Long) {
        val player = mediaPlayer ?: return
        val duration = _playbackState.value.durationMs.coerceAtLeast(0L)
        val clamped = positionMs.coerceIn(0L, duration)
        try {
            player.seekTo(clamped.toInt())
            _playbackState.update { it.copy(positionMs = clamped) }
        } catch (_: Exception) {
        }
    }

    fun skipBy(deltaMs: Long) {
        val player = mediaPlayer ?: return
        val current = try {
            player.currentPosition.toLong()
        } catch (_: Exception) {
            _playbackState.value.positionMs
        }
        seekTo(current + deltaMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _playbackState.update { it.copy(playbackSpeed = clamped) }
        mediaPlayer?.let { player ->
            applySpeedSafely(player, clamped)
        }
    }

    fun stop() {
        releasePlayerInternal()
        _playbackState.update {
            PlayerPlaybackState(playbackSpeed = it.playbackSpeed)
        }
    }

    fun stopIfVideoLoaded() {
        if (_playbackState.value.currentTrack?.isVideo == true) {
            stop()
        } else {
            pause()
        }
    }

    fun release() {
        releasePlayerInternal()
    }

    private fun applySpeedSafely(player: MediaPlayer, speed: Float) {
        try {
            val wasPlaying = player.isPlaying
            val params = PlaybackParams().setSpeed(speed)
            player.playbackParams = params
            if (!wasPlaying && player.isPlaying) {
                player.pause()
            }
        } catch (_: Exception) {
        }
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val player = mediaPlayer
                if (player != null) {
                    val pos = try {
                        player.currentPosition.toLong().coerceAtLeast(0L)
                    } catch (_: Exception) {
                        0L
                    }
                    val dur = try {
                        player.duration.toLong().coerceAtLeast(0L)
                    } catch (_: Exception) {
                        _playbackState.value.durationMs
                    }
                    _playbackState.update {
                        it.copy(positionMs = pos, durationMs = dur)
                    }
                }
                delay(250L)
            }
        }
    }

    private fun releasePlayerInternal() {
        progressJob?.cancel()
        progressJob = null
        abandonAudioFocus()
        mediaPlayer?.let { player ->
            try {
                player.setDisplay(null)
            } catch (_: Exception) {}
            try {
                if (player.isPlaying) player.stop()
            } catch (_: Exception) {}
            try {
                player.release()
            } catch (_: Exception) {}
        }
        mediaPlayer = null
    }

    private fun requestAudioFocus() {
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(mediaAttributes)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            activeFocusRequest = request
            manager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activeFocusRequest?.let { req ->
                manager.abandonAudioFocusRequest(req)
                activeFocusRequest = null
            }
        } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(focusListener)
        }
    }

    companion object {
        suspend fun loadSavedTracks(
            context: Context,
            saveTreeUriString: String?
        ): List<AudioTrackItem> = withContext(Dispatchers.IO) {
            val items = mutableListOf<AudioTrackItem>()
            val seenUris = HashSet<String>()
            val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())

            // 1. User-selected SAF folder (if set)
            if (!saveTreeUriString.isNullOrBlank()) {
                try {
                    val treeUri = Uri.parse(saveTreeUriString)
                    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                        treeUri,
                        DocumentsContract.getTreeDocumentId(treeUri)
                    )
                    val projection = arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                        DocumentsContract.Document.COLUMN_SIZE
                    )
                    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                        val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                        val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                        val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                        val safItems = mutableListOf<Pair<Long, AudioTrackItem>>()
                        while (cursor.moveToNext()) {
                            val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                            val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                            val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                            val isVideo = mime.startsWith("video/") ||
                                name.endsWith(".mp4", ignoreCase = true)
                            val isAudio = mime.startsWith("audio/") ||
                                name.endsWith(".m4a", ignoreCase = true) ||
                                name.endsWith(".wav", ignoreCase = true) ||
                                name.endsWith(".mp3", ignoreCase = true)
                            if ((!isAudio && !isVideo) || name.isBlank()) continue

                            val modified = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                            val sizeBytes = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val uriStr = docUri.toString()
                            if (seenUris.add(uriStr)) {
                                val ext = name.substringAfterLast('.', "").uppercase()
                                val dateStr = if (modified > 0L) dateFormat.format(Date(modified)) else ""
                                val sizeStr = formatFileSize(sizeBytes)
                                val sub = listOfNotNull(
                                    ext.takeIf { it.isNotBlank() },
                                    sizeStr.takeIf { it.isNotBlank() },
                                    dateStr.takeIf { it.isNotBlank() }
                                ).joinToString(" • ")
                                safItems.add(
                                    modified to AudioTrackItem(
                                        uriString = uriStr,
                                        title = name,
                                        subtitle = sub,
                                        isUserDeletable = true,
                                        isVideo = isVideo
                                    )
                                )
                            }
                        }
                        safItems.sortedByDescending { it.first }.forEach { items.add(it.second) }
                    }
                } catch (_: Exception) {
                }
            }

            // 2. Default Downloads/ReadAloud via MediaStore (API 29+) or app-specific fallback dir (<29)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    val projection = arrayOf(
                        MediaStore.Downloads._ID,
                        MediaStore.Downloads.DISPLAY_NAME,
                        MediaStore.Downloads.DATE_MODIFIED,
                        MediaStore.Downloads.SIZE,
                        MediaStore.Downloads.RELATIVE_PATH
                    )
                    val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
                    val selectionArgs = arrayOf("%ReadAloud%")
                    val sortOrder = "${MediaStore.Downloads.DATE_MODIFIED} DESC"
                    context.contentResolver.query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        projection,
                        selection,
                        selectionArgs,
                        sortOrder
                    )?.use { cursor ->
                        val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                        val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                        val modIdx = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)
                        val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)

                        while (cursor.moveToNext()) {
                            val id = cursor.getLong(idIdx)
                            val name = cursor.getString(nameIdx).orEmpty()
                            if (name.isBlank()) continue
                            val modMs = cursor.getLong(modIdx) * 1000L
                            val sizeBytes = cursor.getLong(sizeIdx)
                            val uri = ContentUris.withAppendedId(
                                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                id
                            )
                            val uriStr = uri.toString()
                            if (seenUris.add(uriStr)) {
                                val ext = name.substringAfterLast('.', "").uppercase()
                                val isVideo = ext == "MP4"
                                val dateStr = if (modMs > 0L) dateFormat.format(Date(modMs)) else ""
                                val sizeStr = formatFileSize(sizeBytes)
                                val sub = listOfNotNull(
                                    ext.takeIf { it.isNotBlank() },
                                    sizeStr.takeIf { it.isNotBlank() },
                                    dateStr.takeIf { it.isNotBlank() }
                                ).joinToString(" • ")
                                items.add(
                                    AudioTrackItem(
                                        uriString = uriStr,
                                        title = name,
                                        subtitle = sub,
                                        isUserDeletable = true,
                                        isVideo = isVideo
                                    )
                                )
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            } else {
                val fallbackDir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_MUSIC),
                    "ReadAloud"
                )
                fallbackDir.listFiles()
                    ?.filter {
                        it.isFile && (
                            it.name.endsWith(".wav", true) ||
                                it.name.endsWith(".m4a", true) ||
                                it.name.endsWith(".mp4", true)
                            )
                    }
                    ?.sortedByDescending { it.lastModified() }
                    ?.forEach { file ->
                        val uriStr = Uri.fromFile(file).toString()
                        if (seenUris.add(uriStr)) {
                            val ext = file.extension.uppercase()
                            val dateStr = dateFormat.format(Date(file.lastModified()))
                            val sizeStr = formatFileSize(file.length())
                            items.add(
                                AudioTrackItem(
                                    uriString = uriStr,
                                    title = file.name,
                                    subtitle = "$ext • $sizeStr • $dateStr",
                                    isUserDeletable = true,
                                    isVideo = ext == "MP4"
                                )
                            )
                        }
                    }
            }

            items
        }

        fun buildTrackFromPickedUri(context: Context, uri: Uri): AudioTrackItem {
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Medya Dosyası"
            var sizeBytes = 0L
            val mime = context.contentResolver.getType(uri).orEmpty()
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) {
                            name = cursor.getString(nameIdx) ?: name
                        }
                        if (sizeIdx >= 0) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
            } catch (_: Exception) {
            }
            val ext = name.substringAfterLast('.', "MEDYA").uppercase()
            val isVideo = mime.startsWith("video/") || ext == "MP4"
            val sizeStr = formatFileSize(sizeBytes)
            val sub = listOfNotNull(
                ext.takeIf { it.isNotBlank() },
                sizeStr.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            return AudioTrackItem(
                uriString = uri.toString(),
                title = name,
                subtitle = sub,
                isUserDeletable = false,
                isVideo = isVideo
            )
        }

        suspend fun deleteTrack(context: Context, track: AudioTrackItem): Boolean = withContext(Dispatchers.IO) {
            try {
                val uri = Uri.parse(track.uriString)
                when (uri.scheme) {
                    "file" -> uri.path?.let { File(it).delete() } ?: false
                    "content" -> {
                        if (DocumentsContract.isDocumentUri(context, uri)) {
                            DocumentsContract.deleteDocument(context.contentResolver, uri)
                        } else {
                            context.contentResolver.delete(uri, null, null) > 0
                        }
                    }
                    else -> false
                }
            } catch (_: Exception) {
                false
            }
        }

        private fun formatFileSize(bytes: Long): String {
            if (bytes <= 0L) return ""
            val kb = bytes / 1024.0
            return if (kb < 1024.0) {
                String.format(Locale.US, "%.0f KB", kb)
            } else {
                String.format(Locale.US, "%.1f MB", kb / 1024.0)
            }
        }
    }
}
