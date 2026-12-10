package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class OfflineTtsManager(context: Context) {

    data class TtsTimelineRequest(
        val voiceName: String?,
        val text: String? = null,
        val rate: Float = 1.0f,
        val pitch: Float = 1.0f,
        val pauseMs: Long = 0L,
        val tag: Int = 0
    )

    sealed interface SynthesizedTimelineItem {
        val tag: Int
        val durationMs: Long

        data class AudioSegment(
            val file: File,
            override val durationMs: Long,
            override val tag: Int = 0
        ) : SynthesizedTimelineItem

        data class Silence(
            override val durationMs: Long,
            override val tag: Int = 0
        ) : SynthesizedTimelineItem
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ttsOperationMutex = Mutex()
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var tts: TextToSpeech? = null
    private var voiceMap: Map<String, Voice> = emptyMap()
    private val utteranceWaiters = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private var playbackJob: Job? = null

    @Volatile
    private var activeAudioTrack: AudioTrack? = null
    private var activeFocusRequest: AudioFocusRequest? = null
    private val legacyAudioFocusListener = AudioManager.OnAudioFocusChangeListener { }

    private val speechMediaAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _voices = MutableStateFlow<List<LocalVoiceOption>>(emptyList())
    val voices: StateFlow<List<LocalVoiceOption>> = _voices.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _previewingVoiceName = MutableStateFlow<String?>(null)
    val previewingVoiceName: StateFlow<String?> = _previewingVoiceName.asStateFlow()

    private val _activeSpeakerLabel = MutableStateFlow<String?>(null)
    val activeSpeakerLabel: StateFlow<String?> = _activeSpeakerLabel.asStateFlow()

    init {
        initializeTts()
    }

    private fun initializeTts() {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.setAudioAttributes(speechMediaAttributes)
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

        // Keep installed local offline voices AND network voices (exclude only un-downloaded local packs)
        val usableVoices = rawVoices.filter { voice ->
            val features = voice.features.orEmpty()
            voice.isNetworkConnectionRequired ||
                !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        }.ifEmpty { rawVoices }

        val trLocale = Locale.forLanguageTag("tr")
        val sortedVoices = usableVoices.sortedWith(
            compareBy<Voice>(
                {
                    when (it.locale.language) {
                        "tr" -> 0
                        "en" -> 1
                        else -> 2
                    }
                },
                { it.locale.getDisplayLanguage(trLocale) },
                { it.isNetworkConnectionRequired },
                { it.name }
            )
        )

        voiceMap = sortedVoices.associateBy { it.name }
        _voices.value = sortedVoices.map { voice ->
            val langDisplay = voice.locale.getDisplayLanguage(trLocale)
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(trLocale) else it.toString() }
                .ifBlank { voice.locale.language.uppercase() }
            val country = voice.locale.country.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            val offlineTag = if (!voice.isNetworkConnectionRequired) "Yerel" else "Ağ"

            LocalVoiceOption(
                name = voice.name,
                languageTag = voice.locale.toLanguageTag(),
                languageCode = voice.locale.language.lowercase().ifBlank { "other" },
                languageDisplayName = langDisplay,
                localeLabel = "$langDisplay$country • $offlineTag",
                isOffline = !voice.isNetworkConnectionRequired
            )
        }
    }

    fun previewVoice(
        voiceName: String,
        rate: Float,
        pitch: Float,
        onError: (String) -> Unit
    ) {
        if (!_isReady.value || tts == null) {
            onError("Yerel ses motoru hazır değil")
            return
        }
        if (_previewingVoiceName.value == voiceName) {
            stopPlayback()
            return
        }
        if (!voiceMap.containsKey(voiceName)) {
            loadAvailableVoices()
        }

        val voice = voiceMap[voiceName]
        val sampleText = buildPreviewSentence(voice?.locale)

        cancelActiveJobWithoutEngineStop()
        playbackJob = scope.launch {
            ttsOperationMutex.withLock {
                _previewingVoiceName.value = voiceName
                requestMediaAudioFocus(transient = true)
                try {
                    val preferredBt = findPreferredBluetoothOutputDevice()
                    // Play preview through our own AudioTrack (USAGE_MEDIA + optional BT preferredDevice + pre-roll)
                    // so Bluetooth headphones always receive the preview audio cleanly instead of falling back to speaker.
                    val playedViaTrack = speakViaSynthesizedAudioTrack(
                        chunk = sampleText,
                        voiceName = voiceName,
                        rate = rate,
                        pitch = pitch,
                        preferredDevice = preferredBt,
                        includeBtWakeupPreRoll = true
                    )
                    if (!playedViaTrack && currentCoroutineContext().isActive) {
                        val ok = speakChunkDirectSuspend(sampleText, voiceName, rate, pitch)
                        if (!ok && currentCoroutineContext().isActive) {
                            onError("Bu ses cihazda önizlenemiyor")
                        }
                    }
                } finally {
                    _previewingVoiceName.value = null
                    abandonMediaAudioFocus()
                }
            }
        }
    }

    private fun buildPreviewSentence(locale: Locale?): String {
        return when (locale?.language?.lowercase()) {
            "tr" -> "Merhaba, şu anda bu sesin önizlemesini dinliyorsunuz."
            "en" -> "Hello, you are listening to a preview of this voice."
            "de" -> "Hallo, Sie hören eine Vorschau dieser Stimme."
            "fr" -> "Bonjour, vous écoutez un aperçu de cette voix."
            "es" -> "Hola, estás escuchando una vista previa de esta voz."
            "it" -> "Ciao, stai ascoltando un'anteprima di questa voce."
            "ru" -> "Привет, вы слушаете предпросмотр этого голоса."
            "ar" -> "مرحباً، أنت تستمع الآن إلى معاينة هذا الصوت."
            else -> "Read Aloud: ${locale?.displayLanguage ?: "Ses önizlemesi"}."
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
        val ssmlSegments = SsmlParser.parse(text)
        if (ssmlSegments.isEmpty()) return

        cancelActiveJobWithoutEngineStop()
        playbackJob = scope.launch {
            ttsOperationMutex.withLock {
                _isPlaying.value = true
                _activeSpeakerLabel.value = null
                requestMediaAudioFocus(transient = false)
                var isFirstChunk = true
                try {
                    for (seg in ssmlSegments) {
                        if (!_isPlaying.value || !currentCoroutineContext().isActive) break
                        when (seg) {
                            is SsmlSegment.Pause -> {
                                delay(seg.durationMs)
                            }

                            is SsmlSegment.Speech -> {
                                val effectiveVoice = resolveVoiceName(seg.voiceName, voiceName)
                                val effectiveRate = (rate * seg.rateMultiplier).coerceIn(0.5f, 2.0f)
                                val effectivePitch = (pitch * seg.pitchMultiplier).coerceIn(0.5f, 2.0f)
                                val preferredBt = findPreferredBluetoothOutputDevice()
                                val chunks = splitIntoTtsChunks(
                                    seg.text,
                                    maxChars = if (preferredBt != null) 360 else 3000
                                )
                                for (chunk in chunks) {
                                    if (!_isPlaying.value || !currentCoroutineContext().isActive) break
                                    val btDevice = findPreferredBluetoothOutputDevice()
                                    val ok = if (btDevice != null) {
                                        speakViaSynthesizedAudioTrack(
                                            chunk = chunk,
                                            voiceName = effectiveVoice,
                                            rate = effectiveRate,
                                            pitch = effectivePitch,
                                            preferredDevice = btDevice,
                                            includeBtWakeupPreRoll = isFirstChunk
                                        ) || speakChunkDirectSuspend(chunk, effectiveVoice, effectiveRate, effectivePitch)
                                    } else {
                                        speakChunkDirectSuspend(chunk, effectiveVoice, effectiveRate, effectivePitch)
                                    }
                                    isFirstChunk = false
                                    if (!ok && _isPlaying.value && currentCoroutineContext().isActive) {
                                        onError("Seslendirme başlatılamadı")
                                        break
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    _isPlaying.value = false
                    _activeSpeakerLabel.value = null
                    abandonMediaAudioFocus()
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

        cancelActiveJobWithoutEngineStop()
        playbackJob = scope.launch {
            ttsOperationMutex.withLock {
                _isPlaying.value = true
                requestMediaAudioFocus(transient = false)
                var isFirstChunk = true
                try {
                    for (turn in turns) {
                        if (!_isPlaying.value || !currentCoroutineContext().isActive) break
                        _activeSpeakerLabel.value = if (turn.isHost) "Sunucu" else "Konuk"
                        val turnVoice = if (turn.isHost) hostVoiceName else guestVoiceName
                        val ssmlSegments = SsmlParser.parse(turn.text)
                        for (seg in ssmlSegments) {
                            if (!_isPlaying.value || !currentCoroutineContext().isActive) break
                            when (seg) {
                                is SsmlSegment.Pause -> delay(seg.durationMs)
                                is SsmlSegment.Speech -> {
                                    val effectiveVoice = resolveVoiceName(seg.voiceName, turnVoice)
                                    val effectiveRate = (rate * seg.rateMultiplier).coerceIn(0.5f, 2.0f)
                                    val effectivePitch = (pitch * seg.pitchMultiplier).coerceIn(0.5f, 2.0f)
                                    val preferredBt = findPreferredBluetoothOutputDevice()
                                    val chunks = splitIntoTtsChunks(
                                        seg.text,
                                        maxChars = if (preferredBt != null) 360 else 3000
                                    )
                                    for (chunk in chunks) {
                                        if (!_isPlaying.value || !currentCoroutineContext().isActive) break
                                        val btDevice = findPreferredBluetoothOutputDevice()
                                        val ok = if (btDevice != null) {
                                            speakViaSynthesizedAudioTrack(
                                                chunk = chunk,
                                                voiceName = effectiveVoice,
                                                rate = effectiveRate,
                                                pitch = effectivePitch,
                                                preferredDevice = btDevice,
                                                includeBtWakeupPreRoll = isFirstChunk
                                            ) || speakChunkDirectSuspend(chunk, effectiveVoice, effectiveRate, effectivePitch)
                                        } else {
                                            speakChunkDirectSuspend(chunk, effectiveVoice, effectiveRate, effectivePitch)
                                        }
                                        isFirstChunk = false
                                        if (!ok && _isPlaying.value && currentCoroutineContext().isActive) {
                                            onError("Podcast seslendirmesi başlatılamadı")
                                            break
                                        }
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    _isPlaying.value = false
                    _activeSpeakerLabel.value = null
                    abandonMediaAudioFocus()
                }
            }
        }
    }

    fun speakTimeline(
        items: List<TtsTimelineRequest>,
        onSlideChanged: ((Int) -> Unit)? = null,
        onError: (String) -> Unit
    ) {
        if (!_isReady.value || tts == null) {
            onError("Yerel ses motoru hazır değil")
            return
        }
        if (items.isEmpty()) return

        cancelActiveJobWithoutEngineStop()
        playbackJob = scope.launch {
            ttsOperationMutex.withLock {
                _isPlaying.value = true
                _activeSpeakerLabel.value = null
                requestMediaAudioFocus(transient = false)
                var isFirstChunk = true
                var lastTag = -1
                try {
                    for (item in items) {
                        if (!_isPlaying.value || !currentCoroutineContext().isActive) break
                        if (item.tag != lastTag) {
                            lastTag = item.tag
                            onSlideChanged?.invoke(item.tag)
                        }
                        if (item.pauseMs > 0L) {
                            delay(item.pauseMs)
                            continue
                        }
                        val rawText = item.text ?: continue
                        val ssmlSegments = SsmlParser.parse(rawText)
                        for (seg in ssmlSegments) {
                            if (!_isPlaying.value || !currentCoroutineContext().isActive) break
                            when (seg) {
                                is SsmlSegment.Pause -> delay(seg.durationMs)
                                is SsmlSegment.Speech -> {
                                    val effectiveVoice = resolveVoiceName(seg.voiceName, item.voiceName)
                                    val effectiveRate = (item.rate * seg.rateMultiplier).coerceIn(0.5f, 2.0f)
                                    val effectivePitch = (item.pitch * seg.pitchMultiplier).coerceIn(0.5f, 2.0f)
                                    val preferredBt = findPreferredBluetoothOutputDevice()
                                    val chunks = splitIntoTtsChunks(
                                        seg.text,
                                        maxChars = if (preferredBt != null) 360 else 3000
                                    )
                                    for (chunk in chunks) {
                                        if (!_isPlaying.value || !currentCoroutineContext().isActive) break
                                        val btDevice = findPreferredBluetoothOutputDevice()
                                        val ok = if (btDevice != null) {
                                            speakViaSynthesizedAudioTrack(
                                                chunk = chunk,
                                                voiceName = effectiveVoice,
                                                rate = effectiveRate,
                                                pitch = effectivePitch,
                                                preferredDevice = btDevice,
                                                includeBtWakeupPreRoll = isFirstChunk
                                            ) || speakChunkDirectSuspend(chunk, effectiveVoice, effectiveRate, effectivePitch)
                                        } else {
                                            speakChunkDirectSuspend(chunk, effectiveVoice, effectiveRate, effectivePitch)
                                        }
                                        isFirstChunk = false
                                        if (!ok && _isPlaying.value && currentCoroutineContext().isActive) {
                                            onError("Seslendirme başlatılamadı")
                                            break
                                        }
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    _isPlaying.value = false
                    _activeSpeakerLabel.value = null
                    abandonMediaAudioFocus()
                }
            }
        }
    }

    private fun cancelActiveJobWithoutEngineStop() {
        playbackJob?.cancel()
        playbackJob = null
        _isPlaying.value = false
        _previewingVoiceName.value = null
        _activeSpeakerLabel.value = null
        activeAudioTrack?.let { track ->
            try {
                track.pause()
                track.flush()
            } catch (_: Exception) {}
        }
        utteranceWaiters.values.forEach { it.complete(false) }
        utteranceWaiters.clear()
    }

    fun stopPlayback() {
        cancelActiveJobWithoutEngineStop()
        tts?.stop()
        abandonMediaAudioFocus()
    }

    suspend fun synthesizeSegmentsToWav(
        segments: List<Pair<String?, String>>,
        rate: Float,
        pitch: Float,
        tempDir: File,
        onProgress: (completedChunks: Int, totalChunks: Int) -> Unit = { _, _ -> }
    ): List<File> {
        val requests = segments.map { (voice, text) ->
            TtsTimelineRequest(
                voiceName = voice,
                text = text,
                rate = rate,
                pitch = pitch
            )
        }
        return synthesizeTimelineToWav(
            requests = requests,
            tempDir = tempDir,
            onProgress = onProgress
        ).filterIsInstance<SynthesizedTimelineItem.AudioSegment>()
            .map { it.file }
    }

    suspend fun synthesizeTimelineToWav(
        requests: List<TtsTimelineRequest>,
        tempDir: File,
        onProgress: (completedChunks: Int, totalChunks: Int) -> Unit = { _, _ -> }
    ): List<SynthesizedTimelineItem> = withContext(Dispatchers.IO) {
        if (!_isReady.value || tts == null) {
            throw IllegalStateException("Yerel ses motoru hazır değil")
        }

        data class ExpandedOp(
            val isPause: Boolean,
            val pauseMs: Long = 0L,
            val voiceName: String? = null,
            val chunk: String = "",
            val rate: Float = 1.0f,
            val pitch: Float = 1.0f,
            val tag: Int = 0
        )

        val ops = mutableListOf<ExpandedOp>()
        for (req in requests) {
            if (req.pauseMs > 0L) {
                ops.add(ExpandedOp(isPause = true, pauseMs = req.pauseMs, tag = req.tag))
                continue
            }
            val raw = req.text ?: continue
            val parsed = SsmlParser.parse(raw)
            for (seg in parsed) {
                when (seg) {
                    is SsmlSegment.Pause -> {
                        ops.add(ExpandedOp(isPause = true, pauseMs = seg.durationMs, tag = req.tag))
                    }

                    is SsmlSegment.Speech -> {
                        val effectiveVoice = resolveVoiceName(seg.voiceName, req.voiceName)
                        val effectiveRate = (req.rate * seg.rateMultiplier).coerceIn(0.5f, 2.0f)
                        val effectivePitch = (req.pitch * seg.pitchMultiplier).coerceIn(0.5f, 2.0f)
                        for (chunk in splitIntoTtsChunks(seg.text)) {
                            ops.add(
                                ExpandedOp(
                                    isPause = false,
                                    voiceName = effectiveVoice,
                                    chunk = chunk,
                                    rate = effectiveRate,
                                    pitch = effectivePitch,
                                    tag = req.tag
                                )
                            )
                        }
                    }
                }
            }
        }

        val totalSpeechChunks = ops.count { !it.isPause }
        if (ops.isEmpty()) {
            throw IllegalStateException("Sentezlenecek metin bulunamadı")
        }

        ttsOperationMutex.withLock {
            val result = mutableListOf<SynthesizedTimelineItem>()
            val generatedFiles = mutableListOf<File>()
            try {
                var completedSpeech = 0
                onProgress(0, totalSpeechChunks.coerceAtLeast(1))
                for (op in ops) {
                    if (op.isPause) {
                        result.add(SynthesizedTimelineItem.Silence(durationMs = op.pauseMs, tag = op.tag))
                    } else {
                        val outFile = File(tempDir, "tts_seg_${UUID.randomUUID()}.wav")
                        val ok = synthesizeChunkToFile(op.chunk, op.voiceName, op.rate, op.pitch, outFile)
                        if (!ok || !outFile.exists() || outFile.length() <= 44L) {
                            throw IllegalStateException("TTS ses sentezi başarısız oldu")
                        }
                        generatedFiles.add(outFile)
                        val info = OfflineAudioExporter.readWavStreamInfo(outFile)
                        val durationMs = ((info.totalFrames * 1000L) / info.sampleRate.coerceAtLeast(1)).coerceAtLeast(1L)
                        result.add(
                            SynthesizedTimelineItem.AudioSegment(
                                file = outFile,
                                durationMs = durationMs,
                                tag = op.tag
                            )
                        )
                        completedSpeech++
                        onProgress(completedSpeech, totalSpeechChunks.coerceAtLeast(1))
                    }
                }
                result
            } catch (t: Throwable) {
                generatedFiles.forEach { it.delete() }
                throw t
            }
        }
    }

    fun resolveVoiceName(requestedVoice: String?, fallbackVoice: String?): String? {
        if (requestedVoice.isNullOrBlank()) return fallbackVoice
        if (voiceMap.containsKey(requestedVoice)) return requestedVoice
        val lower = requestedVoice.trim().lowercase(Locale.US)
        val exactIgnoreCase = voiceMap.keys.firstOrNull { it.lowercase(Locale.US) == lower }
        if (exactIgnoreCase != null) return exactIgnoreCase
        val partialMatch = voiceMap.keys.firstOrNull { it.lowercase(Locale.US).contains(lower) }
        return partialMatch ?: fallbackVoice
    }

    private suspend fun speakViaSynthesizedAudioTrack(
        chunk: String,
        voiceName: String?,
        rate: Float,
        pitch: Float,
        preferredDevice: AudioDeviceInfo?,
        includeBtWakeupPreRoll: Boolean
    ): Boolean {
        val tempDir = File(appContext.cacheDir, "tts_preview_tmp").apply { mkdirs() }
        val tempFile = File(tempDir, "preview_${UUID.randomUUID()}.wav")
        return try {
            val synthesized = withContext(Dispatchers.IO) {
                synthesizeChunkToFile(chunk, voiceName, rate, pitch, tempFile)
            }
            if (!synthesized || !tempFile.exists() || tempFile.length() <= 44L) {
                return false
            }
            if (!currentCoroutineContext().isActive) {
                return false
            }
            playWavViaAudioTrack(
                wavFile = tempFile,
                preferredDevice = preferredDevice,
                preRollMs = if (includeBtWakeupPreRoll && preferredDevice != null) 450 else 80
            )
        } catch (_: Exception) {
            false
        } finally {
            tempFile.delete()
        }
    }

    private suspend fun playWavViaAudioTrack(
        wavFile: File,
        preferredDevice: AudioDeviceInfo?,
        preRollMs: Int
    ): Boolean = withContext(Dispatchers.IO) {
        val wav = OfflineAudioExporter.readWavFile(wavFile)
        if (!OfflineAudioExporter.hasAudibleSamples(wav.pcmSamples)) {
            return@withContext false
        }

        val targetSampleRate = 44100
        val targetChannels = 2
        val normalized = OfflineAudioExporter.normalizeQuietAudio(wav.pcmSamples)
        val stereo = OfflineAudioExporter.convertChannels(normalized, wav.numChannels, targetChannels)
        val resampled = OfflineAudioExporter.resamplePcm(
            input = stereo,
            channels = targetChannels,
            srcRate = wav.sampleRate,
            dstRate = targetSampleRate
        )

        val channelConfig = AudioFormat.CHANNEL_OUT_STEREO
        val frameSize = targetChannels * 2
        val rawMinBytes = AudioTrack.getMinBufferSize(
            targetSampleRate,
            channelConfig,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(targetSampleRate * frameSize / 4)
        val bufferSizeInBytes = ((rawMinBytes + frameSize - 1) / frameSize) * frameSize

        val audioFormat = AudioFormat.Builder()
            .setSampleRate(targetSampleRate)
            .setChannelMask(channelConfig)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()

        val track = AudioTrack.Builder()
            .setAudioAttributes(speechMediaAttributes)
            .setAudioFormat(audioFormat)
            .setBufferSizeInBytes(bufferSizeInBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        if (preferredDevice != null) {
            track.setPreferredDevice(preferredDevice)
        }

        activeAudioTrack = track
        try {
            val allSamples = OfflineAudioExporter.wrapWithLeadTrailSilence(
                samples = resampled,
                sampleRate = targetSampleRate,
                channels = targetChannels,
                leadMs = preRollMs,
                trailMs = 150
            )

            track.play()

            var offset = 0
            val writeBlock = 2048
            while (offset < allSamples.size && isActive) {
                val count = minOf(writeBlock, allSamples.size - offset)
                val written = track.write(allSamples, offset, count, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) break
                offset += written
            }

            if (isActive && offset >= allSamples.size) {
                val totalFrames = allSamples.size / targetChannels
                val expectedDurationMs = (totalFrames * 1000L) / targetSampleRate
                val deadlineMs = System.currentTimeMillis() + expectedDurationMs + 1500L
                while (isActive &&
                    track.playState == AudioTrack.PLAYSTATE_PLAYING &&
                    (track.playbackHeadPosition.toLong() and 0xFFFFFFFFL) < totalFrames &&
                    System.currentTimeMillis() < deadlineMs
                ) {
                    delay(25L)
                }
            }
            isActive
        } finally {
            activeAudioTrack = null
            try {
                track.pause()
                track.flush()
                track.stop()
            } catch (_: Exception) {}
            try {
                track.release()
            } catch (_: Exception) {}
        }
    }

    private fun findPreferredBluetoothOutputDevice(): AudioDeviceInfo? {
        val manager = audioManager ?: return null
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                outputs.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                }
            } else {
                null
            }
            ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_BROADCAST }
            } else {
                null
            }
            ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_HEARING_AID }
            } else {
                null
            }
    }

    private fun requestMediaAudioFocus(transient: Boolean) {
        val manager = audioManager ?: return
        val gainType = if (transient) {
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        } else {
            AudioManager.AUDIOFOCUS_GAIN
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(gainType)
                .setAudioAttributes(speechMediaAttributes)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(legacyAudioFocusListener)
                .build()
            activeFocusRequest = request
            manager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(legacyAudioFocusListener, AudioManager.STREAM_MUSIC, gainType)
        }
    }

    private fun abandonMediaAudioFocus() {
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activeFocusRequest?.let { req ->
                manager.abandonAudioFocusRequest(req)
                activeFocusRequest = null
            }
        } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(legacyAudioFocusListener)
        }
    }

    private suspend fun speakChunkDirectSuspend(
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
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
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
            val status = engine.setVoice(targetVoice)
            if (status != TextToSpeech.SUCCESS) {
                engine.language = targetVoice.locale
            }
        } else {
            val defaultLocal = voiceMap.values.firstOrNull {
                it.locale.language == "tr" && !it.isNetworkConnectionRequired
            } ?: voiceMap.values.firstOrNull {
                !it.isNetworkConnectionRequired
            } ?: engine.defaultVoice?.takeIf { !it.isNetworkConnectionRequired }
            if (defaultLocal != null) {
                val status = engine.setVoice(defaultLocal)
                if (status != TextToSpeech.SUCCESS) {
                    engine.language = defaultLocal.locale
                }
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
