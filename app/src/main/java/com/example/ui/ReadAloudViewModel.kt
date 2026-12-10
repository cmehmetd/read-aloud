package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.audio.AudioExportCoordinator
import com.example.audio.AudioExportRequest
import com.example.audio.InAppAudioPlayer
import com.example.audio.PodcastScriptParser
import com.example.audio.PromptTemplates
import com.example.data.DocumentParser
import com.example.data.SettingsRepository
import com.example.data.UnsupportedFileException
import com.example.model.AppSettings
import com.example.model.AppTab
import com.example.model.AudioFormat
import com.example.model.AudioTrackItem
import com.example.model.ExportProgressState
import com.example.model.LocalVoiceOption
import com.example.model.PlayerPlaybackState
import com.example.model.ReadAloudUiState
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ReadAloudViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val settingsRepository = SettingsRepository(appContext)
    private val ttsManager = AudioExportCoordinator.getOrCreateTtsManager(appContext)
    private val inAppPlayer = InAppAudioPlayer(appContext)

    private val _uiState = MutableStateFlow(ReadAloudUiState())
    val uiState: StateFlow<ReadAloudUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                settingsRepository.settingsFlow,
                ttsManager.voices,
                ttsManager.isReady,
                ttsManager.isPlaying,
                ttsManager.previewingVoiceName,
                ttsManager.activeSpeakerLabel,
                AudioExportCoordinator.exportProgress,
                inAppPlayer.playbackState
            ) { values ->
                val settings = values[0] as AppSettings
                @Suppress("UNCHECKED_CAST")
                val voices = values[1] as List<LocalVoiceOption>
                val isReady = values[2] as Boolean
                val isPlaying = values[3] as Boolean
                val previewingVoice = values[4] as String?
                val speakerLabel = values[5] as String?
                val exportProgress = values[6] as ExportProgressState
                val playerState = values[7] as PlayerPlaybackState

                _uiState.value.copy(
                    settings = settings,
                    availableVoices = voices,
                    isTtsReady = isReady,
                    isPlaying = isPlaying,
                    previewingVoiceName = previewingVoice,
                    activeSpeakerLabel = speakerLabel,
                    exportProgress = exportProgress,
                    playerState = playerState
                )
            }.collect { updated ->
                _uiState.value = updated
            }
        }

        viewModelScope.launch {
            settingsRepository.settingsFlow
                .map { it.saveTreeUri }
                .distinctUntilChanged()
                .collect { treeUri ->
                    loadTracksForFolder(treeUri)
                }
        }

        viewModelScope.launch {
            AudioExportCoordinator.exportMessages.collect { msg ->
                _messages.tryEmit(msg)
            }
        }

        viewModelScope.launch {
            AudioExportCoordinator.savedTrackEvents.collect { newTrack ->
                _uiState.update { state ->
                    val deduplicated = listOf(newTrack) + state.savedTracks.filterNot {
                        it.uriString == newTrack.uriString
                    }
                    state.copy(savedTracks = deduplicated)
                }
                loadTracksForFolder(_uiState.value.settings.saveTreeUri)
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == AppTab.PLAYER) {
            refreshSavedTracks()
        }
    }

    fun updateTextTopic(topic: String) {
        _uiState.update { it.copy(textTopic = topic) }
    }

    fun updateInputText(text: String) {
        _uiState.update { it.copy(inputText = text) }
    }

    fun updatePodcastTopic(topic: String) {
        _uiState.update { it.copy(podcastTopic = topic) }
    }

    fun updatePodcastScript(script: String) {
        _uiState.update { it.copy(podcastScript = script) }
    }

    fun clearSelectedFile() {
        ttsManager.stopPlayback()
        _uiState.update {
            it.copy(
                selectedFileName = null,
                extractedFileText = ""
            )
        }
    }

    fun onFilePicked(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isParsingFile = true) }
            try {
                val parsed = DocumentParser.parseUri(appContext, uri)
                if (parsed.extractedText.isBlank()) {
                    _messages.tryEmit(appContext.getString(R.string.msg_file_empty))
                    _uiState.update { it.copy(isParsingFile = false) }
                } else {
                    ttsManager.stopPlayback()
                    _uiState.update {
                        it.copy(
                            selectedFileName = parsed.fileName,
                            extractedFileText = parsed.extractedText,
                            isParsingFile = false
                        )
                    }
                }
            } catch (_: UnsupportedFileException) {
                _uiState.update { it.copy(isParsingFile = false) }
                _messages.tryEmit(appContext.getString(R.string.msg_unsupported_file))
            } catch (t: Throwable) {
                _uiState.update { it.copy(isParsingFile = false) }
                _messages.tryEmit(
                    appContext.getString(
                        R.string.msg_file_parse_error,
                        t.localizedMessage ?: "Bilinmeyen hata"
                    )
                )
            }
        }
    }

    fun previewVoice(voiceName: String) {
        inAppPlayer.pause()
        val settings = _uiState.value.settings
        ttsManager.previewVoice(
            voiceName = voiceName,
            rate = settings.speechRate,
            pitch = settings.speechPitch,
            onError = { msg -> _messages.tryEmit(msg) }
        )
    }

    fun stopVoicePreview() {
        if (_uiState.value.previewingVoiceName != null) {
            ttsManager.stopPlayback()
        }
    }

    fun togglePlayTextTab() {
        val state = _uiState.value
        if (state.isPlaying) {
            ttsManager.stopPlayback()
            return
        }
        val text = state.inputText.trim()
        if (text.isEmpty()) {
            _messages.tryEmit(appContext.getString(R.string.msg_empty_text))
            return
        }
        inAppPlayer.pause()
        ttsManager.speakText(
            text = text,
            voiceName = state.settings.selectedVoiceName,
            rate = state.settings.speechRate,
            pitch = state.settings.speechPitch,
            onError = { msg -> _messages.tryEmit(msg) }
        )
    }

    fun togglePlayDocumentTab() {
        val state = _uiState.value
        if (state.isPlaying) {
            ttsManager.stopPlayback()
            return
        }
        val text = state.extractedFileText.trim()
        if (text.isEmpty()) {
            _messages.tryEmit(appContext.getString(R.string.msg_file_empty))
            return
        }
        inAppPlayer.pause()
        ttsManager.speakText(
            text = text,
            voiceName = state.settings.selectedVoiceName,
            rate = state.settings.speechRate,
            pitch = state.settings.speechPitch,
            onError = { msg -> _messages.tryEmit(msg) }
        )
    }

    fun togglePlayPodcastTab() {
        val state = _uiState.value
        if (state.isPlaying) {
            ttsManager.stopPlayback()
            return
        }
        val script = state.podcastScript.trim()
        if (script.isEmpty()) {
            _messages.tryEmit(appContext.getString(R.string.msg_empty_podcast))
            return
        }
        val turns = PodcastScriptParser.parseDialogue(script)
        if (turns.isEmpty()) {
            _messages.tryEmit(appContext.getString(R.string.msg_empty_podcast))
            return
        }
        inAppPlayer.pause()
        val defaultGuestVoice = state.settings.guestVoiceName ?: state.settings.hostVoiceName
        ttsManager.speakPodcast(
            turns = turns,
            hostVoiceName = state.settings.hostVoiceName,
            guestVoiceName = defaultGuestVoice,
            rate = state.settings.speechRate,
            pitch = state.settings.speechPitch,
            onError = { msg -> _messages.tryEmit(msg) }
        )
    }

    fun copyTextPromptToClipboard() {
        val topic = _uiState.value.textTopic.trim()
        if (topic.isEmpty()) {
            _messages.tryEmit(appContext.getString(R.string.msg_enter_text_topic_first))
            return
        }
        val prompt = PromptTemplates.formatTextPrompt(
            topic = topic,
            customTemplate = _uiState.value.settings.customTextPrompt
        )
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("ReadAloud Text Prompt", prompt))
        _messages.tryEmit(appContext.getString(R.string.msg_prompt_copied))
    }

    fun copyPodcastPromptToClipboard() {
        val topic = _uiState.value.podcastTopic.trim()
        if (topic.isEmpty()) {
            _messages.tryEmit(appContext.getString(R.string.msg_enter_topic_first))
            return
        }
        val prompt = PodcastScriptParser.buildPodcastPrompt(
            topic = topic,
            customTemplate = _uiState.value.settings.customPodcastPrompt
        )
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("ReadAloud Podcast Prompt", prompt))
        _messages.tryEmit(appContext.getString(R.string.msg_prompt_copied))
    }

    fun exportCurrentAudio() {
        val state = _uiState.value
        if (state.exportProgress.isExporting) return

        val isPodcastScreen = state.activeTab == AppTab.VOICE && state.settings.isPodcastModeEnabled
        val isDocumentScreen = state.activeTab == AppTab.DOCUMENT

        val segments: List<Pair<String?, String>>
        val prefix: String
        val isMultiTurn: Boolean

        when {
            isPodcastScreen -> {
                val turns = PodcastScriptParser.parseDialogue(state.podcastScript)
                if (turns.isEmpty()) {
                    _messages.tryEmit(appContext.getString(R.string.msg_empty_podcast))
                    return
                }
                val guestVoice = state.settings.guestVoiceName ?: state.settings.hostVoiceName
                segments = turns.map { turn ->
                    val voice = if (turn.isHost) state.settings.hostVoiceName else guestVoice
                    voice to turn.text
                }
                prefix = state.podcastTopic.ifBlank { "podcast" }
                isMultiTurn = true
            }

            isDocumentScreen -> {
                val docText = state.extractedFileText.trim()
                if (docText.isEmpty()) {
                    _messages.tryEmit(appContext.getString(R.string.msg_file_empty))
                    return
                }
                segments = listOf(state.settings.selectedVoiceName to docText)
                prefix = state.selectedFileName?.substringBeforeLast('.') ?: "belge"
                isMultiTurn = false
            }

            else -> {
                val text = state.inputText.trim()
                if (text.isEmpty()) {
                    _messages.tryEmit(appContext.getString(R.string.msg_empty_text))
                    return
                }
                segments = listOf(state.settings.selectedVoiceName to text)
                prefix = state.textTopic.ifBlank { "seslendirme" }
                isMultiTurn = false
            }
        }

        if (!state.isTtsReady) {
            _messages.tryEmit(appContext.getString(R.string.msg_tts_not_ready))
            return
        }

        ttsManager.stopPlayback()
        val request = AudioExportRequest(
            segments = segments,
            format = state.settings.audioFormat,
            saveTreeUriString = state.settings.saveTreeUri,
            filePrefix = prefix,
            insertPauseBetweenSegments = isMultiTurn,
            speechRate = state.settings.speechRate,
            speechPitch = state.settings.speechPitch
        )
        AudioExportCoordinator.startBackgroundExport(appContext, request)
    }

    fun refreshSavedTracks() {
        loadTracksForFolder(_uiState.value.settings.saveTreeUri)
    }

    private fun loadTracksForFolder(saveTreeUri: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingTracks = true) }
            val loaded = InAppAudioPlayer.loadSavedTracks(appContext, saveTreeUri)
            _uiState.update { state ->
                // Preserve externally picked tracks that aren't in Downloads/SAF
                val externalPicked = state.savedTracks.filter { !it.isUserDeletable }
                val merged = (externalPicked + loaded).distinctBy { it.uriString }
                state.copy(savedTracks = merged, isLoadingTracks = false)
            }
        }
    }

    fun playSavedTrack(track: AudioTrackItem) {
        ttsManager.stopPlayback()
        inAppPlayer.playTrack(track) { err ->
            _messages.tryEmit(err)
        }
    }

    fun onExternalAudioPicked(uri: Uri) {
        val track = InAppAudioPlayer.buildTrackFromPickedUri(appContext, uri)
        _uiState.update { state ->
            val updated = listOf(track) + state.savedTracks.filterNot { it.uriString == track.uriString }
            state.copy(savedTracks = updated)
        }
        playSavedTrack(track)
    }

    fun togglePlayerPlayPause() {
        val current = _uiState.value.playerState.currentTrack
        if (current != null) {
            ttsManager.stopPlayback()
            inAppPlayer.togglePlayPause()
        } else {
            _uiState.value.savedTracks.firstOrNull()?.let { first ->
                playSavedTrack(first)
            }
        }
    }

    fun seekPlayerTo(positionMs: Long) {
        inAppPlayer.seekTo(positionMs)
    }

    fun skipPlayerBy(deltaMs: Long) {
        inAppPlayer.skipBy(deltaMs)
    }

    fun setPlayerSpeed(speed: Float) {
        inAppPlayer.setPlaybackSpeed(speed)
    }

    fun stopPlayer() {
        inAppPlayer.stop()
    }

    fun deleteSavedTrack(track: AudioTrackItem) {
        viewModelScope.launch {
            if (_uiState.value.playerState.currentTrack?.uriString == track.uriString) {
                inAppPlayer.stop()
            }
            val deleted = InAppAudioPlayer.deleteTrack(appContext, track)
            if (deleted) {
                _uiState.update { state ->
                    state.copy(savedTracks = state.savedTracks.filterNot { it.uriString == track.uriString })
                }
                _messages.tryEmit(appContext.getString(R.string.msg_track_deleted))
            } else {
                _messages.tryEmit(appContext.getString(R.string.msg_track_delete_failed))
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun onSaveFolderPicked(treeUri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            appContext.contentResolver.takePersistableUriPermission(treeUri, flags)
        } catch (_: SecurityException) {
        }
        viewModelScope.launch {
            settingsRepository.setSaveLocation(treeUri)
            _messages.tryEmit(appContext.getString(R.string.msg_folder_updated))
        }
    }

    fun setPodcastMode(enabled: Boolean) {
        ttsManager.stopPlayback()
        viewModelScope.launch { settingsRepository.setPodcastMode(enabled) }
    }

    fun setAudioFormat(format: AudioFormat) {
        viewModelScope.launch { settingsRepository.setAudioFormat(format) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { settingsRepository.setSpeechRate(rate) }
    }

    fun setSpeechPitch(pitch: Float) {
        viewModelScope.launch { settingsRepository.setSpeechPitch(pitch) }
    }

    fun setSelectedVoice(voiceName: String?) {
        viewModelScope.launch { settingsRepository.setSelectedVoice(voiceName) }
    }

    fun setHostVoice(voiceName: String?) {
        viewModelScope.launch { settingsRepository.setHostVoice(voiceName) }
    }

    fun setGuestVoice(voiceName: String?) {
        viewModelScope.launch { settingsRepository.setGuestVoice(voiceName) }
    }

    fun setCustomTextPrompt(prompt: String?) {
        viewModelScope.launch {
            settingsRepository.setCustomTextPrompt(prompt)
            _messages.tryEmit(
                appContext.getString(
                    if (prompt == null) R.string.msg_prompt_reset else R.string.msg_prompt_saved
                )
            )
        }
    }

    fun setCustomPodcastPrompt(prompt: String?) {
        viewModelScope.launch {
            settingsRepository.setCustomPodcastPrompt(prompt)
            _messages.tryEmit(
                appContext.getString(
                    if (prompt == null) R.string.msg_prompt_reset else R.string.msg_prompt_saved
                )
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        inAppPlayer.release()
        if (!_uiState.value.exportProgress.isExporting) {
            ttsManager.stopPlayback()
        }
    }
}
