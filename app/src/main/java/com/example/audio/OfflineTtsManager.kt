package com.example.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.model.LocalVoiceOption
import com.example.model.PodcastTurn
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class OfflineTtsManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ttsOperationMutex = Mutex()

    private var tts: TextToSpeech? = null
    private var voiceMap: Map<String, Voice> = emptyMap()
    private val utteranceWaiters = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private var playbackJob: Job? = null

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _voices = MutableStateFlow<List<LocalVoiceOption>>(emptyList())
    val voices: StateFlow<List<LocalVoiceOption>> = _voices.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _activeSpeakerLabel = MutableStateFlow<String?>(null)
    val activeSpeakerLabel: StateFlow<String?> = _activeSpeakerLabel.asStateFlow()

    init {
        initializeTts()
    }

    private fun initializeTts() {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                configureListener()
                loadAvailableVoices()
                _isReady.value = true
            } else {
                _isReady.value = false
            }
        }
    }

    private fun configureListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                utteranceId?.let { id ->
                    utteranceWaiters.remove(id)?.complete(true)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                utteranceId?.let { id ->
                    utteranceWaiters.remove(id)?.complete(false)
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                utteranceId?.let { id ->
                    utteranceWaiters.remove(id)?.complete(false)
                }
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                utteranceId?.let { id ->
                    utteranceWaiters.remove(id)?.complete(false)
                }
            }
        })
    }

    fun loadAvailableVoices() {
        val engine = tts ?: return
        val rawVoices = try {
            engine.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        // Prioritize offline local voices first, keeping Turkish and English near the top
        val sortedVoices = rawVoices
            .sortedWith(
                compareBy<Voice>(
                    { it.isNetworkConnectionRequired },
                    {
                        when (it.locale.language) {
                            "tr" -> 0
                            "en" -> 1
                            else -> 2
                        }
                    },
                    { it.locale.displayLanguage },
                    { it.name }
                )
            )

        voiceMap = sortedVoices.associateBy { it.name }
        _voices.value = sortedVoices.mapIndexed { index, voice ->
            val langDisplay = voice.locale.getDisplayLanguage(Locale.forLanguageTag("tr"))
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.forLanguageTag("tr")) else it.toString() }
            val country = voice.locale.country.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            val shortTag = voice.name.substringAfterLast("-").take(10)
            val offlineTag = if (!voice.isNetworkConnectionRequired) "Yerel" else "Ağ"
            LocalVoiceOption(
                name = voice.name,
                displayName = "$langDisplay$country • ${shortTag.ifBlank { "Ses ${index + 1}" }}",
                languageTag = voice.locale.toLanguageTag(),
                localeLabel = "$langDisplay$country ($offlineTag)",
                isOffline = !voice.isNetworkConnectionRequired
            )
        }
    }

    fun speakText(
        text: String,
        voiceName: String?,
        rate: Float,
        pitch: Float,
        onError: (String) -> Unit
    ) {
        if (!_isReady.value || tts == null) {
            onError("Yerel ses motoru hazır değil")
            return
        }
        val chunks = splitIntoTtsChunks(text)
        if (chunks.isEmpty()) return

        stopPlayback()
        playbackJob = scope.launch {
            ttsOperationMutex.withLock {
                _isPlaying.value = true
                _activeSpeakerLabel.value = null
                try {
                    for (chunk in chunks) {
                        if (!_isPlaying.value) break
                        val ok = speakChunkSuspend(chunk, voiceName, rate, pitch)
                        if (!ok) break
                    }
                } finally {
                    _isPlaying.value = false
                    _activeSpeakerLabel.value = null
                }
            }
        }
    }

    fun speakPodcast(
        turns: List<PodcastTurn>,
        hostVoiceName: String?,
        guestVoiceName: String?,
        rate: Float,
        pitch: Float,
        onError: (String) -> Unit
    ) {
        if (!_isReady.value || tts == null) {
            onError("Yerel ses motoru hazır değil")
            return
        }
        if (turns.isEmpty()) return

        stopPlayback()
        playbackJob = scope.launch {
            ttsOperationMutex.withLock {
                _isPlaying.value = true
                try {
                    for (turn in turns) {
                        if (!_isPlaying.value) break
                        _activeSpeakerLabel.value = if (turn.isHost) "Sunucu" else "Konuk"
                        val voiceName = if (turn.isHost) hostVoiceName else guestVoiceName
                        val chunks = splitIntoTtsChunks(turn.text)
                        for (chunk in chunks) {
                            if (!_isPlaying.value) break
                            val ok = speakChunkSuspend(chunk, voiceName, rate, pitch)
                            if (!ok) break
                        }
                    }
                } finally {
                    _isPlaying.value = false
                    _activeSpeakerLabel.value = null
                }
            }
        }
    }

    fun stopPlayback() {
        playbackJob?.cancel()
        playbackJob = null
        _isPlaying.value = false
        _activeSpeakerLabel.value = null
        tts?.stop()
        utteranceWaiters.values.forEach { it.complete(false) }
        utteranceWaiters.clear()
    }

    suspend fun synthesizeSegmentsToWav(
        segments: List<Pair<String?, String>>,
        rate: Float,
        pitch: Float,
        tempDir: File
    ): List<File> = withContext(Dispatchers.IO) {
        if (!_isReady.value || tts == null) {
            throw IllegalStateException("Yerel ses motoru hazır değil")
        }

        ttsOperationMutex.withLock {
            val generatedFiles = mutableListOf<File>()
            try {
                for ((voiceName, rawText) in segments) {
                    val chunks = splitIntoTtsChunks(rawText)
                    for (chunk in chunks) {
                        val outFile = File(tempDir, "tts_seg_${UUID.randomUUID()}.wav")
                        val ok = synthesizeChunkToFile(chunk, voiceName, rate, pitch, outFile)
                        if (!ok || !outFile.exists() || outFile.length() <= 44L) {
                            throw IllegalStateException("TTS ses sentezi başarısız oldu")
                        }
                        generatedFiles.add(outFile)
                    }
                }
                generatedFiles
            } catch (t: Throwable) {
                generatedFiles.forEach { it.delete() }
                throw t
            }
        }
    }

    private suspend fun speakChunkSuspend(
        chunk: String,
        voiceName: String?,
        rate: Float,
        pitch: Float
    ): Boolean {
        val engine = tts ?: return false
        val utteranceId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Boolean>()
        utteranceWaiters[utteranceId] = deferred

        applyVoiceAndProsody(engine, voiceName, rate, pitch)
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }
        val result = engine.speak(chunk, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            utteranceWaiters.remove(utteranceId)
            return false
        }
        return deferred.await()
    }

    private suspend fun synthesizeChunkToFile(
        chunk: String,
        voiceName: String?,
        rate: Float,
        pitch: Float,
        outputFile: File
    ): Boolean {
        val engine = tts ?: return false
        val utteranceId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Boolean>()
        utteranceWaiters[utteranceId] = deferred

        applyVoiceAndProsody(engine, voiceName, rate, pitch)
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }
        val result = engine.synthesizeToFile(chunk, params, outputFile, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            utteranceWaiters.remove(utteranceId)
            return false
        }
        return deferred.await()
    }

    private fun applyVoiceAndProsody(
        engine: TextToSpeech,
        voiceName: String?,
        rate: Float,
        pitch: Float
    ) {
        engine.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
        engine.setPitch(pitch.coerceIn(0.5f, 2.0f))
        val targetVoice = voiceName?.let { voiceMap[it] }
        if (targetVoice != null) {
            engine.voice = targetVoice
        } else {
            val defaultTr = voiceMap.values.firstOrNull {
                it.locale.language == "tr" && !it.isNetworkConnectionRequired
            } ?: engine.defaultVoice
            if (defaultTr != null) {
                engine.voice = defaultTr
            } else {
                engine.language = Locale.forLanguageTag("tr-TR")
            }
        }
    }

    private fun splitIntoTtsChunks(text: String, maxChars: Int = 3000): List<String> {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return emptyList()
        if (cleaned.length <= maxChars) return listOf(cleaned)

        val chunks = mutableListOf<String>()
        var index = 0
        while (index < cleaned.length) {
            val end = (index + maxChars).coerceAtMost(cleaned.length)
            if (end == cleaned.length) {
                chunks.add(cleaned.substring(index).trim())
                break
            }
            var splitPos = cleaned.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'), startIndex = end - 1)
            if (splitPos <= index) {
                splitPos = cleaned.lastIndexOf(' ', startIndex = end - 1)
            }
            if (splitPos <= index) {
                splitPos = end - 1
            }
            chunks.add(cleaned.substring(index, splitPos + 1).trim())
            index = splitPos + 1
        }
        return chunks.filter { it.isNotEmpty() }
    }

    fun release() {
        stopPlayback()
        tts?.shutdown()
        tts = null
    }
}
