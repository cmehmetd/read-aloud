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
import com.example.audio.OfflineAudioExporter
import com.example.audio.OfflineTtsManager
import com.example.audio.PodcastScriptParser
import com.example.data.DocumentParser
import com.example.data.SettingsRepository
import com.example.data.UnsupportedFileException
import com.example.model.AppTab
import com.example.model.AudioFormat
import com.example.model.ReadAloudUiState
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class ReadAloudViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val settingsRepository = SettingsRepository(appContext)
    private val ttsManager = OfflineTtsManager(appContext)

    private val _uiState = MutableStateFlow(ReadAloudUiState())
    val uiState: StateFlow<ReadAloudUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                settingsRepository.settingsFlow,
                ttsManager.voices,
                ttsManager.isReady,
                ttsManager.isPlaying,
                ttsManager.activeSpeakerLabel
            ) { settings, voices, isReady, isPlaying, speakerLabel ->
                _uiState.value.copy(
                    settings = settings,
                    availableVoices = voices,
                    isTtsReady = isReady,
                    isPlaying = isPlaying,
                    activeSpeakerLabel = speakerLabel
                )
            }.collect { updated ->
                _uiState.value = updated
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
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
        ttsManager.speakText(
            text = text,
            voiceName = state.settings.selectedVoiceName,
            rate = state.settings.speechRate,
            pitch = state.settings.speechPitch,
            onError = { _messages.tryEmit(appContext.getString(R.string.msg_tts_not_ready)) }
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
        ttsManager.speakText(
            text = text,
            voiceName = state.settings.selectedVoiceName,
            rate = state.settings.speechRate,
            pitch = state.settings.speechPitch,
            onError = { _messages.tryEmit(appContext.getString(R.string.msg_tts_not_ready)) }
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
        val defaultGuestVoice = state.settings.guestVoiceName ?: state.settings.hostVoiceName
        ttsManager.speakPodcast(
            turns = turns,
            hostVoiceName = state.settings.hostVoiceName,
            guestVoiceName = defaultGuestVoice,
            rate = state.settings.speechRate,
            pitch = state.settings.speechPitch,
            onError = { _messages.tryEmit(appContext.getString(R.string.msg_tts_not_ready)) }
        )
    }

    fun copyPodcastPromptToClipboard() {
        val topic = _uiState.value.podcastTopic.trim()
        if (topic.isEmpty()) {
            _messages.tryEmit(appContext.getString(R.string.msg_enter_topic_first))
            return
        }
        val prompt = PodcastScriptParser.buildPodcastPrompt(topic)
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("ReadAloud Podcast Prompt", prompt))
        _messages.tryEmit(appContext.getString(R.string.msg_prompt_copied))
    }

    fun exportCurrentAudio() {
        val state = _uiState.value
        if (state.isExporting) return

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
                prefix = "seslendirme"
                isMultiTurn = false
            }
        }

        if (!state.isTtsReady) {
            _messages.tryEmit(appContext.getString(R.string.msg_tts_not_ready))
            return
        }

        ttsManager.stopPlayback()
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            val tempDir = File(appContext.cacheDir, "tts_segments_${System.currentTimeMillis()}").apply {
                mkdirs()
            }
            var segmentFiles: List<File> = emptyList()
            try {
                segmentFiles = ttsManager.synthesizeSegmentsToWav(
                    segments = segments,
                    rate = state.settings.speechRate,
                    pitch = state.settings.speechPitch,
                    tempDir = tempDir
                )
                val savedFileName = OfflineAudioExporter.exportSegments(
                    context = appContext,
                    segmentFiles = segmentFiles,
                    format = state.settings.audioFormat,
                    saveTreeUriString = state.settings.saveTreeUri,
                    filePrefix = prefix,
                    insertPauseBetweenSegments = isMultiTurn
                )
                _messages.tryEmit(appContext.getString(R.string.msg_saved_successfully, savedFileName))
            } catch (t: Throwable) {
                _messages.tryEmit(
                    appContext.getString(
                        R.string.msg_save_error,
                        t.localizedMessage ?: "Bilinmeyen hata"
                    )
                )
            } finally {
                segmentFiles.forEach { it.delete() }
                tempDir.deleteRecursively()
                _uiState.update { it.copy(isExporting = false) }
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
            // Some providers may not support persistable permissions; still store URI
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

    override fun onCleared() {
        super.onCleared()
        ttsManager.release()
    }
}
