package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.example.model.AudioFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext

object OfflineAudioExporter {

    private const val STREAM_BUFFER_FRAMES = 4096
    private const val STREAM_WINDOW_FRAMES = 8192
    private const val RAW_READ_BUFFER_BYTES = 65536

    data class SavedAudioResult(
        val fileName: String,
        val uriString: String?
    )

    sealed interface ExportAudioItem {
        data class AudioFile(val file: File) : ExportAudioItem
        data class Silence(val durationMs: Long) : ExportAudioItem
    }

    internal data class EncodedAacStreamResult(
        val outputFormat: MediaFormat,
        val packetCount: Int
    )

    internal data class WavAudioData(
        val sampleRate: Int,
        val numChannels: Int,
        val bitsPerSample: Int,
        val pcmSamples: ShortArray
    )

    internal data class WavStreamInfo(
        val sampleRate: Int,
        val numChannels: Int,
        val bitsPerSample: Int,
        val audioFormat: Int,
        val dataOffset: Long,
        val dataSizeBytes: Long
    ) {
        val bytesPerSample: Int
            get() = (bitsPerSample / 8).coerceAtLeast(1)
        val rawChannels: Int
            get() = numChannels.coerceAtLeast(1)
        val bytesPerFrame: Int
            get() = bytesPerSample * rawChannels
        val totalFrames: Long
            get() = if (bytesPerFrame > 0) dataSizeBytes / bytesPerFrame else 0L
    }

    private interface PcmOutputSink : AutoCloseable {
        fun writeStereoPcm(samples: ShortArray, sampleCount: Int)
        fun writeSilenceFrames(frameCount: Int)
        fun finish()
    }

    suspend fun exportSegments(
        context: Context,
        segmentFiles: List<File>,
        format: AudioFormat,
        saveTreeUriString: String?,
        filePrefix: String,
        insertPauseBetweenSegments: Boolean,
        onStageProgress: (stageLabel: String, fraction: Float) -> Unit = { _, _ -> }
    ): SavedAudioResult = withContext(Dispatchers.IO) {
        if (segmentFiles.isEmpty()) {
            throw IllegalStateException("Dışa aktarılacak ses bulunamadı")
        }

        val tempDir = File(context.cacheDir, "export_tmp").apply { mkdirs() }
        val tempOutputFile = File(tempDir, "export_${System.currentTimeMillis()}.${format.extension}")

        try {
            when (format) {
                AudioFormat.WAV -> {
                    streamSegmentsToWavFile(
                        segmentFiles = segmentFiles,
                        outputFile = tempOutputFile,
                        insertPauseBetweenSegments = insertPauseBetweenSegments,
                        onStageProgress = onStageProgress
                    )
                }

                AudioFormat.M4A -> {
                    streamSegmentsToM4aFile(
                        segmentFiles = segmentFiles,
                        outputFile = tempOutputFile,
                        insertPauseBetweenSegments = insertPauseBetweenSegments,
                        onStageProgress = onStageProgress
                    )
                }
            }

            if (!tempOutputFile.exists() || tempOutputFile.length() == 0L) {
                throw IllegalStateException("Çıktı ses dosyası oluşturulamadı")
            }

            onStageProgress("Cihaza kaydediliyor...", 0.95f)
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safePrefix = filePrefix
                .replace(Regex("[^a-zA-Z0-9_\\-ğüşıöçĞÜŞİÖÇ ]"), "")
                .trim()
                .replace(" ", "_")
                .take(24)
                .ifBlank { "read_aloud" }
            val finalFileName = "${safePrefix}_$timestamp.${format.extension}"

            val savedUriString = saveFileToDestination(
                context = context,
                sourceFile = tempOutputFile,
                fileName = finalFileName,
                mimeType = format.mimeType,
                saveTreeUriString = saveTreeUriString
            )
            onStageProgress("Tamamlandı", 1.0f)
            SavedAudioResult(fileName = finalFileName, uriString = savedUriString)
        } finally {
            tempOutputFile.delete()
        }
    }

    suspend fun exportTimeline(
        context: Context,
        items: List<ExportAudioItem>,
        format: AudioFormat,
        saveTreeUriString: String?,
        filePrefix: String,
        insertPauseBetweenSpeech: Boolean,
        onStageProgress: (stageLabel: String, fraction: Float) -> Unit = { _, _ -> }
    ): SavedAudioResult = withContext(Dispatchers.IO) {
        val hasAnyAudio = items.any { it is ExportAudioItem.AudioFile }
        if (items.isEmpty() || !hasAnyAudio) {
            throw IllegalStateException("Dışa aktarılacak ses bulunamadı")
        }

        val tempDir = File(context.cacheDir, "export_tmp").apply { mkdirs() }
        val tempOutputFile = File(tempDir, "export_${System.currentTimeMillis()}.${format.extension}")

        try {
            when (format) {
                AudioFormat.WAV -> {
                    streamTimelineToWavFile(
                        items = items,
                        outputFile = tempOutputFile,
                        insertPauseBetweenSpeech = insertPauseBetweenSpeech,
                        onStageProgress = onStageProgress
                    )
                }

                AudioFormat.M4A -> {
                    streamTimelineToM4aFile(
                        items = items,
                        outputFile = tempOutputFile,
                        insertPauseBetweenSpeech = insertPauseBetweenSpeech,
                        includeLeadTrailSilence = true,
                        onStageProgress = onStageProgress
                    )
                }
            }

            if (!tempOutputFile.exists() || tempOutputFile.length() == 0L) {
                throw IllegalStateException("Çıktı ses dosyası oluşturulamadı")
            }

            onStageProgress("Cihaza kaydediliyor...", 0.95f)
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safePrefix = filePrefix
                .replace(Regex("[^a-zA-Z0-9_\\-ğüşıöçĞÜŞİÖÇ ]"), "")
                .trim()
                .replace(" ", "_")
                .take(24)
                .ifBlank { "read_aloud" }
            val finalFileName = "${safePrefix}_$timestamp.${format.extension}"

            val savedUriString = saveFileToDestination(
                context = context,
                sourceFile = tempOutputFile,
                fileName = finalFileName,
                mimeType = format.mimeType,
                saveTreeUriString = saveTreeUriString
            )
            onStageProgress("Tamamlandı", 1.0f)
            SavedAudioResult(fileName = finalFileName, uriString = savedUriString)
        } finally {
            tempOutputFile.delete()
        }
    }

    internal suspend fun streamSegmentsToWavFile(
        segmentFiles: List<File>,
        outputFile: File,
        insertPauseBetweenSegments: Boolean,
        onStageProgress: (stageLabel: String, fraction: Float) -> Unit = { _, _ -> }
    ) {
        val items = segmentFiles.map { ExportAudioItem.AudioFile(it) }
        streamTimelineToWavFile(
            items = items,
            outputFile = outputFile,
            insertPauseBetweenSpeech = insertPauseBetweenSegments,
            onStageProgress = onStageProgress
        )
    }

    internal suspend fun streamTimelineToWavFile(
        items: List<ExportAudioItem>,
        outputFile: File,
        insertPauseBetweenSpeech: Boolean,
        onStageProgress: (stageLabel: String, fraction: Float) -> Unit = { _, _ -> }
    ) {
        val audioFiles = items.filterIsInstance<ExportAudioItem.AudioFile>().map { it.file }
        if (audioFiles.isEmpty()) {
            throw IllegalStateException("Dışa aktarılacak ses bulunamadı")
        }
        onStageProgress("Ses parçaları analiz ediliyor...", 0.71f)
        val (infoMap, gain) = inspectFilesAndComputeGain(audioFiles)
        val targetSampleRate = infoMap.getValue(audioFiles.first()).sampleRate

        onStageProgress("WAV dosyası oluşturuluyor...", 0.74f)
        StreamingWavSink(outputFile = outputFile, sampleRate = targetSampleRate).use { sink ->
            streamTimelineIntoSink(
                items = items,
                infoMap = infoMap,
                gain = gain,
                targetSampleRate = targetSampleRate,
                insertPauseBetweenSpeech = insertPauseBetweenSpeech,
                includeLeadTrailSilence = true,
                sink = sink,
                progressLabel = "WAV dosyası oluşturuluyor",
                onStageProgress = onStageProgress
            )
        }
    }

    internal suspend fun streamSegmentsToM4aFile(
        segmentFiles: List<File>,
        outputFile: File,
        insertPauseBetweenSegments: Boolean,
        onStageProgress: (stageLabel: String, fraction: Float) -> Unit = { _, _ -> }
    ) {
        val items = segmentFiles.map { ExportAudioItem.AudioFile(it) }
        streamTimelineToM4aFile(
            items = items,
            outputFile = outputFile,
            insertPauseBetweenSpeech = insertPauseBetweenSegments,
            includeLeadTrailSilence = true,
            onStageProgress = onStageProgress
        )
    }

    internal suspend fun streamTimelineToM4aFile(
        items: List<ExportAudioItem>,
        outputFile: File,
        insertPauseBetweenSpeech: Boolean,
        includeLeadTrailSilence: Boolean = true,
        onStageProgress: (stageLabel: String, fraction: Float) -> Unit = { _, _ -> }
    ) {
        val audioFiles = items.filterIsInstance<ExportAudioItem.AudioFile>().map { it.file }
        val gain: Double
        val infoMap: Map<File, WavStreamInfo>
        if (audioFiles.isEmpty()) {
            infoMap = emptyMap()
            gain = 1.0
        } else {
            onStageProgress("Ses parçaları analiz ediliyor...", 0.71f)
            val inspected = inspectFilesAndComputeGain(audioFiles)
            infoMap = inspected.first
            gain = inspected.second
        }

        // Standardize to 44100 Hz Stereo for universal Android AAC-LC encoder & Bluetooth A2DP playback compatibility
        val aacSampleRate = 44100

        onStageProgress("M4A formatına dönüştürülüyor...", 0.74f)
        StreamingM4aSink(outputFile = outputFile, sampleRate = aacSampleRate).use { sink ->
            streamTimelineIntoSink(
                items = items,
                infoMap = infoMap,
                gain = gain,
                targetSampleRate = aacSampleRate,
                insertPauseBetweenSpeech = insertPauseBetweenSpeech,
                includeLeadTrailSilence = includeLeadTrailSilence,
                sink = sink,
                progressLabel = "M4A oluşturuluyor",
                onStageProgress = onStageProgress
            )
        }
    }

    internal suspend fun encodeTimelineToAacPackets(
        items: List<ExportAudioItem>,
        packetsOutputFile: File,
        insertPauseBetweenSpeech: Boolean = false,
        includeLeadTrailSilence: Boolean = false,
        onStageProgress: (stageLabel: String, fraction: Float) -> Unit = { _, _ -> }
    ): EncodedAacStreamResult? {
        val audioFiles = items.filterIsInstance<ExportAudioItem.AudioFile>().map { it.file }
        val gain: Double
        val infoMap: Map<File, WavStreamInfo>
        if (audioFiles.isEmpty()) {
            infoMap = emptyMap()
            gain = 1.0
        } else {
            val inspected = inspectFilesAndComputeGain(audioFiles)
            infoMap = inspected.first
            gain = inspected.second
        }

        val aacSampleRate = 44100
        AacPacketSink(outputFile = packetsOutputFile, sampleRate = aacSampleRate).use { sink ->
            streamTimelineIntoSink(
                items = items,
                infoMap = infoMap,
                gain = gain,
                targetSampleRate = aacSampleRate,
                insertPauseBetweenSpeech = insertPauseBetweenSpeech,
                includeLeadTrailSilence = includeLeadTrailSilence,
                sink = sink,
                progressLabel = "Video sesi kodlanıyor",
                onStageProgress = onStageProgress
            )
            return sink.buildResult()
        }
    }

    private suspend fun inspectFilesAndComputeGain(
        segmentFiles: List<File>
    ): Pair<Map<File, WavStreamInfo>, Double> {
        val rawBuffer = ByteArray(RAW_READ_BUFFER_BYTES)
        val infoMap = LinkedHashMap<File, WavStreamInfo>(segmentFiles.size)
        var maxPeak = 0

        for (file in segmentFiles) {
            coroutineContext.ensureActive()
            val info = readWavStreamInfo(file)
            infoMap[file] = info
            val filePeak = scanSegmentPeak(file, info, rawBuffer)
            if (filePeak > maxPeak) {
                maxPeak = filePeak
            }
        }

        if (maxPeak == 0) {
            throw IllegalStateException("Seçili ses ile ses verisi üretilemedi. Lütfen başka bir ses seçin.")
        }

        val gain = if (maxPeak < 18_000) {
            (24_000.0 / maxPeak.toDouble()).coerceIn(1.0, 3.0)
        } else {
            1.0
        }
        return infoMap to gain
    }

    internal fun readWavStreamInfo(file: File): WavStreamInfo {
        val fileLength = file.length()
        if (fileLength < 44L) {
            throw IllegalStateException("Geçersiz WAV dosyası")
        }

        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(12)
            raf.readFully(header)
            if (String(header, 0, 4) != "RIFF") {
                throw IllegalStateException("RIFF başlığı bulunamadı")
            }
            if (String(header, 8, 4) != "WAVE") {
                throw IllegalStateException("WAVE başlığı bulunamadı")
            }

            var audioFormat = 1
            var sampleRate = 22050
            var numChannels = 1
            var bitsPerSample = 16
            var foundFmt = false
            var dataOffset = -1L
            var dataSizeBytes = 0L

            val chunkHeader = ByteArray(8)
            val fmtBytes = ByteArray(16)

            while (raf.filePointer + 8L <= fileLength) {
                raf.readFully(chunkHeader)
                val chunkId = String(chunkHeader, 0, 4)
                val rawChunkSize = ByteBuffer.wrap(chunkHeader, 4, 4)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .int
                    .toLong() and 0xFFFFFFFFL
                val chunkStart = raf.filePointer
                val remaining = (fileLength - chunkStart).coerceAtLeast(0L)
                val safeSize = minOf(rawChunkSize, remaining)

                when (chunkId) {
                    "fmt " -> {
                        if (safeSize >= 16L) {
                            raf.readFully(fmtBytes)
                            val fmtBuf = ByteBuffer.wrap(fmtBytes).order(ByteOrder.LITTLE_ENDIAN)
                            audioFormat = fmtBuf.short.toInt() and 0xFFFF
                            numChannels = fmtBuf.short.toInt() and 0xFFFF
                            sampleRate = fmtBuf.int
                            fmtBuf.int // byteRate
                            fmtBuf.short // blockAlign
                            bitsPerSample = fmtBuf.short.toInt() and 0xFFFF
                            foundFmt = true
                        }
                        val nextPos = chunkStart + safeSize + (safeSize % 2L)
                        raf.seek(minOf(nextPos, fileLength))
                    }

                    "data" -> {
                        val effectiveDataSize = if (rawChunkSize == 0L && remaining > 0L) {
                            remaining
                        } else {
                            safeSize
                        }
                        dataOffset = chunkStart
                        dataSizeBytes = effectiveDataSize
                        val nextPos = chunkStart + effectiveDataSize + (effectiveDataSize % 2L)
                        raf.seek(minOf(nextPos, fileLength))
                    }

                    else -> {
                        val nextPos = chunkStart + safeSize + (safeSize % 2L)
                        raf.seek(minOf(nextPos, fileLength))
                    }
                }
            }

            if (!foundFmt || dataOffset < 0L || dataSizeBytes <= 0L || sampleRate <= 0 || numChannels <= 0) {
                throw IllegalStateException("TTS ses çıktısı boş")
            }
            if (!(audioFormat == 1 && bitsPerSample == 16) && !(audioFormat == 3 && bitsPerSample == 32)) {
                throw IllegalStateException("Desteklenmeyen WAV formatı: format=$audioFormat bit=$bitsPerSample")
            }

            return WavStreamInfo(
                sampleRate = sampleRate,
                numChannels = numChannels,
                bitsPerSample = bitsPerSample,
                audioFormat = audioFormat,
                dataOffset = dataOffset,
                dataSizeBytes = dataSizeBytes
            )
        }
    }

    private fun scanSegmentPeak(
        file: File,
        info: WavStreamInfo,
        rawBuffer: ByteArray
    ): Int {
        var peak = 0
        val sampleSize = info.bytesPerSample
        val maxAlignedBytes = (rawBuffer.size / sampleSize) * sampleSize
        if (maxAlignedBytes <= 0) return 0

        FileInputStream(file).use { fis ->
            skipExact(fis, info.dataOffset)
            val bis = BufferedInputStream(fis, RAW_READ_BUFFER_BYTES)
            var bytesRemaining = info.dataSizeBytes
            val isFloat32 = info.audioFormat == 3 && info.bitsPerSample == 32

            while (bytesRemaining >= sampleSize) {
                val want = minOf(maxAlignedBytes.toLong(), bytesRemaining).toInt()
                val alignedWant = (want / sampleSize) * sampleSize
                if (alignedWant <= 0) break
                val bytesRead = readUpToAligned(bis, rawBuffer, alignedWant, sampleSize)
                if (bytesRead <= 0) break
                bytesRemaining -= bytesRead

                val bb = ByteBuffer.wrap(rawBuffer, 0, bytesRead).order(ByteOrder.LITTLE_ENDIAN)
                if (isFloat32) {
                    val count = bytesRead / 4
                    for (i in 0 until count) {
                        val s = (bb.float.coerceIn(-1.0f, 1.0f) * 32767f).toInt()
                        val absVal = kotlin.math.abs(s)
                        if (absVal > peak) peak = absVal
                    }
                } else {
                    val count = bytesRead / 2
                    for (i in 0 until count) {
                        val absVal = kotlin.math.abs(bb.short.toInt())
                        if (absVal > peak) peak = absVal
                    }
                }
            }
        }
        return peak
    }

    private suspend fun streamTimelineIntoSink(
        items: List<ExportAudioItem>,
        infoMap: Map<File, WavStreamInfo>,
        gain: Double,
        targetSampleRate: Int,
        insertPauseBetweenSpeech: Boolean,
        includeLeadTrailSilence: Boolean,
        sink: PcmOutputSink,
        progressLabel: String,
        onStageProgress: (String, Float) -> Unit
    ) {
        val rawReadBuffer = ByteArray(RAW_READ_BUFFER_BYTES)
        val srcStereoWindow = ShortArray(STREAM_WINDOW_FRAMES * 2)
        val outStereoBuffer = ShortArray(STREAM_BUFFER_FRAMES * 2)

        if (includeLeadTrailSilence) {
            val leadFrames = ((targetSampleRate.toLong() * 350L) / 1000L).toInt()
            if (leadFrames > 0) sink.writeSilenceFrames(leadFrames)
        }

        val pauseMs = if (insertPauseBetweenSpeech) 280L else 60L
        val betweenSpeechPauseFrames = ((targetSampleRate.toLong() * pauseMs) / 1000L).toInt()

        val total = items.size.coerceAtLeast(1)
        for (index in items.indices) {
            coroutineContext.ensureActive()
            when (val item = items[index]) {
                is ExportAudioItem.Silence -> {
                    val silenceFrames = ((targetSampleRate.toLong() * item.durationMs.coerceAtLeast(0L)) / 1000L).toInt()
                    if (silenceFrames > 0) {
                        sink.writeSilenceFrames(silenceFrames)
                    }
                }

                is ExportAudioItem.AudioFile -> {
                    val info = infoMap.getValue(item.file)
                    streamSingleSegment(
                        file = item.file,
                        info = info,
                        gain = gain,
                        targetSampleRate = targetSampleRate,
                        rawReadBuffer = rawReadBuffer,
                        srcStereoWindow = srcStereoWindow,
                        outStereoBuffer = outStereoBuffer,
                        sink = sink
                    )
                    val nextItem = items.getOrNull(index + 1)
                    if (nextItem is ExportAudioItem.AudioFile && betweenSpeechPauseFrames > 0) {
                        sink.writeSilenceFrames(betweenSpeechPauseFrames)
                    }
                }
            }
            val fraction = 0.74f + (0.20f * (index + 1).toFloat() / total.toFloat())
            onStageProgress("$progressLabel (${index + 1}/$total)...", fraction)
        }

        if (includeLeadTrailSilence) {
            val trailFrames = ((targetSampleRate.toLong() * 200L) / 1000L).toInt()
            if (trailFrames > 0) sink.writeSilenceFrames(trailFrames)
        }
        sink.finish()
    }

    private fun streamSingleSegment(
        file: File,
        info: WavStreamInfo,
        gain: Double,
        targetSampleRate: Int,
        rawReadBuffer: ByteArray,
        srcStereoWindow: ShortArray,
        outStereoBuffer: ShortArray,
        sink: PcmOutputSink
    ) {
        val totalSrcFrames = info.totalFrames
        if (totalSrcFrames <= 0L) return

        val bytesPerFrame = info.bytesPerFrame
        val isFloat32 = info.audioFormat == 3 && info.bitsPerSample == 32
        val rawChannels = info.rawChannels

        FileInputStream(file).use { fis ->
            skipExact(fis, info.dataOffset)
            val bis = BufferedInputStream(fis, RAW_READ_BUFFER_BYTES)

            if (info.sampleRate == targetSampleRate) {
                var framesRemaining = totalSrcFrames
                while (framesRemaining > 0L) {
                    val maxFramesThisRead = minOf(
                        STREAM_BUFFER_FRAMES.toLong(),
                        minOf(framesRemaining, (rawReadBuffer.size / bytesPerFrame).toLong())
                    ).toInt()
                    if (maxFramesThisRead <= 0) break
                    val wantBytes = maxFramesThisRead * bytesPerFrame
                    val bytesRead = readUpToAligned(bis, rawReadBuffer, wantBytes, bytesPerFrame)
                    if (bytesRead <= 0) break
                    val framesRead = bytesRead / bytesPerFrame
                    framesRemaining -= framesRead

                    decodeFramesToStereo(
                        rawBytes = rawReadBuffer,
                        framesCount = framesRead,
                        rawChannels = rawChannels,
                        isFloat32 = isFloat32,
                        gain = gain,
                        dstStereo = outStereoBuffer,
                        dstFrameOffset = 0
                    )
                    sink.writeStereoPcm(outStereoBuffer, framesRead * 2)
                }
                return
            }

            // Streaming linear resampling with sliding frame window so chunk boundaries never click
            val totalDstFrames = ((totalSrcFrames * targetSampleRate.toDouble()) / info.sampleRate.toDouble())
                .toLong()
                .coerceAtLeast(1L)
            val ratio = info.sampleRate.toDouble() / targetSampleRate.toDouble()

            var windowStartFrame = 0L
            var windowFrameCount = 0
            var srcFramesReadFromFile = 0L

            fun fillWindowFromFile() {
                while (windowFrameCount < STREAM_WINDOW_FRAMES && srcFramesReadFromFile < totalSrcFrames) {
                    val spaceFrames = STREAM_WINDOW_FRAMES - windowFrameCount
                    val fileFramesLeft = (totalSrcFrames - srcFramesReadFromFile).toInt()
                    val maxByRaw = rawReadBuffer.size / bytesPerFrame
                    val framesToRead = minOf(spaceFrames, minOf(fileFramesLeft, maxByRaw))
                    if (framesToRead <= 0) break

                    val wantBytes = framesToRead * bytesPerFrame
                    val bytesRead = readUpToAligned(bis, rawReadBuffer, wantBytes, bytesPerFrame)
                    if (bytesRead <= 0) {
                        srcFramesReadFromFile = totalSrcFrames
                        break
                    }
                    val framesRead = bytesRead / bytesPerFrame
                    decodeFramesToStereo(
                        rawBytes = rawReadBuffer,
                        framesCount = framesRead,
                        rawChannels = rawChannels,
                        isFloat32 = isFloat32,
                        gain = gain,
                        dstStereo = srcStereoWindow,
                        dstFrameOffset = windowFrameCount
                    )
                    windowFrameCount += framesRead
                    srcFramesReadFromFile += framesRead
                }
            }

            fillWindowFromFile()
            if (windowFrameCount <= 0) return

            var outFrameCount = 0
            for (dstFrame in 0L until totalDstFrames) {
                val srcPos = dstFrame.toDouble() * ratio
                val idx0 = srcPos.toLong().coerceIn(0L, totalSrcFrames - 1L)
                val idx1 = (idx0 + 1L).coerceIn(0L, totalSrcFrames - 1L)
                val frac = srcPos - idx0.toDouble()

                while (idx1 >= windowStartFrame + windowFrameCount && srcFramesReadFromFile < totalSrcFrames) {
                    val keepFrom = (idx0 - windowStartFrame).toInt().coerceIn(0, windowFrameCount)
                    val keepCount = windowFrameCount - keepFrom
                    if (keepFrom > 0 && keepCount > 0) {
                        System.arraycopy(
                            srcStereoWindow,
                            keepFrom * 2,
                            srcStereoWindow,
                            0,
                            keepCount * 2
                        )
                    }
                    windowStartFrame += keepFrom
                    windowFrameCount = keepCount
                    fillWindowFromFile()
                    if (windowFrameCount <= 0) break
                }
                if (windowFrameCount <= 0) break

                val local0 = (idx0 - windowStartFrame).toInt().coerceIn(0, windowFrameCount - 1)
                val local1 = (idx1 - windowStartFrame).toInt().coerceIn(0, windowFrameCount - 1)

                val l0 = srcStereoWindow[local0 * 2].toDouble()
                val l1 = srcStereoWindow[local1 * 2].toDouble()
                val r0 = srcStereoWindow[local0 * 2 + 1].toDouble()
                val r1 = srcStereoWindow[local1 * 2 + 1].toDouble()

                outStereoBuffer[outFrameCount * 2] = (l0 + (l1 - l0) * frac)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
                outStereoBuffer[outFrameCount * 2 + 1] = (r0 + (r1 - r0) * frac)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
                outFrameCount++

                if (outFrameCount == STREAM_BUFFER_FRAMES) {
                    sink.writeStereoPcm(outStereoBuffer, outFrameCount * 2)
                    outFrameCount = 0
                }
            }

            if (outFrameCount > 0) {
                sink.writeStereoPcm(outStereoBuffer, outFrameCount * 2)
            }
        }
    }

    private fun decodeFramesToStereo(
        rawBytes: ByteArray,
        framesCount: Int,
        rawChannels: Int,
        isFloat32: Boolean,
        gain: Double,
        dstStereo: ShortArray,
        dstFrameOffset: Int
    ) {
        val bb = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)
        val applyGain = gain != 1.0

        fun readSampleAsShort(): Short {
            val baseSample = if (isFloat32) {
                (bb.float.coerceIn(-1.0f, 1.0f) * 32767f).toDouble()
            } else {
                bb.short.toDouble()
            }
            return if (applyGain) {
                (baseSample * gain)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            } else {
                baseSample
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
        }

        for (i in 0 until framesCount) {
            val outIdx = (dstFrameOffset + i) * 2
            if (rawChannels == 1) {
                val s = readSampleAsShort()
                dstStereo[outIdx] = s
                dstStereo[outIdx + 1] = s
            } else {
                dstStereo[outIdx] = readSampleAsShort()
                dstStereo[outIdx + 1] = readSampleAsShort()
                for (ch in 2 until rawChannels) {
                    if (isFloat32) bb.float else bb.short
                }
            }
        }
    }

    private fun skipExact(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                if (input.read() == -1) break
                remaining--
            }
        }
    }

    private fun readUpToAligned(
        input: InputStream,
        buffer: ByteArray,
        maxBytes: Int,
        alignment: Int
    ): Int {
        var totalRead = 0
        while (totalRead < maxBytes) {
            val read = input.read(buffer, totalRead, maxBytes - totalRead)
            if (read <= 0) break
            totalRead += read
        }
        return (totalRead / alignment) * alignment
    }

    private class StreamingWavSink(
        private val outputFile: File,
        sampleRate: Int
    ) : PcmOutputSink {

        private val numChannels = 2
        private val byteRate = sampleRate * numChannels * 2
        private val blockAlign = numChannels * 2
        private val bos = BufferedOutputStream(FileOutputStream(outputFile), RAW_READ_BUFFER_BYTES)
        private val byteScratch = ByteArray(STREAM_BUFFER_FRAMES * 2 * 2)
        private val silenceShorts = ShortArray(STREAM_BUFFER_FRAMES * 2)
        private var totalDataBytes = 0L
        private var finished = false
        private var closed = false

        init {
            val placeholderHeader = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray())
                putInt(36)
                put("WAVE".toByteArray())
                put("fmt ".toByteArray())
                putInt(16)
                putShort(1)
                putShort(numChannels.toShort())
                putInt(sampleRate)
                putInt(byteRate)
                putShort(blockAlign.toShort())
                putShort(16)
                put("data".toByteArray())
                putInt(0)
            }.array()
            bos.write(placeholderHeader)
        }

        override fun writeStereoPcm(samples: ShortArray, sampleCount: Int) {
            var offset = 0
            while (offset < sampleCount) {
                val chunkSamples = minOf(STREAM_BUFFER_FRAMES * 2, sampleCount - offset)
                val bb = ByteBuffer.wrap(byteScratch, 0, chunkSamples * 2).order(ByteOrder.LITTLE_ENDIAN)
                bb.asShortBuffer().put(samples, offset, chunkSamples)
                val bytesToWrite = chunkSamples * 2
                bos.write(byteScratch, 0, bytesToWrite)
                totalDataBytes += bytesToWrite
                offset += chunkSamples
            }
        }

        override fun writeSilenceFrames(frameCount: Int) {
            var remaining = frameCount
            while (remaining > 0) {
                val chunkFrames = minOf(STREAM_BUFFER_FRAMES, remaining)
                writeStereoPcm(silenceShorts, chunkFrames * 2)
                remaining -= chunkFrames
            }
        }

        override fun finish() {
            if (finished) return
            finished = true
            bos.flush()
            bos.close()
            closed = true

            val clampedDataSize = totalDataBytes.coerceAtMost(0xFFFFFFFFL).toInt()
            val clampedRiffSize = (36L + totalDataBytes).coerceAtMost(0xFFFFFFFFL).toInt()
            val sizeBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)

            RandomAccessFile(outputFile, "rw").use { raf ->
                raf.seek(4L)
                sizeBuf.clear()
                sizeBuf.putInt(clampedRiffSize)
                raf.write(sizeBuf.array())

                raf.seek(40L)
                sizeBuf.clear()
                sizeBuf.putInt(clampedDataSize)
                raf.write(sizeBuf.array())
            }
        }

        override fun close() {
            if (!closed) {
                closed = true
                try {
                    bos.close()
                } catch (_: Exception) {}
            }
        }
    }

    private fun createConfiguredAacEncoder(format: MediaFormat): MediaCodec {
        val candidates = listOf(null, "c2.android.aac.encoder", "OMX.google.aac.encoder")
        var lastError: Throwable? = null
        for (name in candidates) {
            var candidate: MediaCodec? = null
            try {
                candidate = if (name == null) {
                    MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                } else {
                    MediaCodec.createByCodecName(name)
                }
                candidate.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                candidate.start()
                return candidate
            } catch (t: Throwable) {
                lastError = t
                try {
                    candidate?.release()
                } catch (_: Exception) {}
            }
        }
        throw IllegalStateException("AAC kodlayıcı başlatılamadı: ${lastError?.localizedMessage}", lastError)
    }

    private open class BaseAacEncoderSink(
        protected val sampleRate: Int
    ) : PcmOutputSink {

        private val aacChannels = 2
        private val bytesPerFrame = aacChannels * 2
        private val aacFrameBytes = 1024 * bytesPerFrame

        private val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            sampleRate,
            aacChannels
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxOf(16384, aacFrameBytes * 2))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                setInteger(MediaFormat.KEY_PRIORITY, 0)
            }
        }

        private var codec: MediaCodec? = createConfiguredAacEncoder(format)
        private val byteScratch = ByteArray(STREAM_BUFFER_FRAMES * 2 * 2)
        private val silenceShorts = ShortArray(STREAM_BUFFER_FRAMES * 2)
        private val bufferInfo = MediaCodec.BufferInfo()
        private var lastPtsUs = -1L
        private var totalSamplesFed = 0L
        protected var capturedOutputFormat: MediaFormat? = null
        protected var wroteSample = false
        private var finished = false
        private var closed = false

        protected open fun onOutputFormatReady(outputFormat: MediaFormat) {}
        protected open fun onEncodedSample(bytes: ByteArray, ptsUs: Long) {}
        protected open fun onFinishContainer() {}
        protected open fun onCloseContainer() {}

        override fun writeStereoPcm(samples: ShortArray, sampleCount: Int) {
            var sampleOffset = 0
            while (sampleOffset < sampleCount) {
                val chunkSamples = minOf(STREAM_BUFFER_FRAMES * 2, sampleCount - sampleOffset)
                val bb = ByteBuffer.wrap(byteScratch, 0, chunkSamples * 2).order(ByteOrder.LITTLE_ENDIAN)
                bb.asShortBuffer().put(samples, sampleOffset, chunkSamples)
                feedRawBytes(byteScratch, chunkSamples * 2)
                sampleOffset += chunkSamples
            }
        }

        override fun writeSilenceFrames(frameCount: Int) {
            var remaining = frameCount
            while (remaining > 0) {
                val chunkFrames = minOf(STREAM_BUFFER_FRAMES, remaining)
                writeStereoPcm(silenceShorts, chunkFrames * 2)
                remaining -= chunkFrames
            }
        }

        private fun feedRawBytes(bytes: ByteArray, byteCount: Int) {
            val activeCodec = codec ?: throw IllegalStateException("AAC kodlayıcı kapalı")
            var offset = 0
            while (offset < byteCount) {
                val inputIndex = activeCodec.dequeueInputBuffer(10_000)
                if (inputIndex >= 0) {
                    val inputBuffer = activeCodec.getInputBuffer(inputIndex)
                    if (inputBuffer != null) {
                        inputBuffer.clear()
                        val maxAvail = minOf(
                            inputBuffer.remaining(),
                            minOf(aacFrameBytes, byteCount - offset)
                        )
                        val chunkLen = (maxAvail / bytesPerFrame) * bytesPerFrame
                        if (chunkLen > 0) {
                            inputBuffer.put(bytes, offset, chunkLen)
                            val ptsUs = (totalSamplesFed * 1_000_000L) / sampleRate
                            activeCodec.queueInputBuffer(inputIndex, 0, chunkLen, ptsUs, 0)
                            offset += chunkLen
                            totalSamplesFed += chunkLen / bytesPerFrame
                        } else {
                            break
                        }
                    }
                }
                drainEncoder(activeCodec, endOfStream = false)
            }
        }

        private fun drainEncoder(activeCodec: MediaCodec, endOfStream: Boolean) {
            var idleOutputLoopsAfterInputDone = 0
            while (true) {
                val outputIndex = activeCodec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000 else 0)
                if (outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!endOfStream) break
                    idleOutputLoopsAfterInputDone++
                    if (idleOutputLoopsAfterInputDone > 500) break
                } else if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    idleOutputLoopsAfterInputDone = 0
                    val fmt = activeCodec.outputFormat
                    capturedOutputFormat = fmt
                    onOutputFormatReady(fmt)
                } else if (outputIndex >= 0) {
                    idleOutputLoopsAfterInputDone = 0
                    val encodedData = activeCodec.getOutputBuffer(outputIndex)
                    val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0

                    if (encodedData != null && !isCodecConfig && bufferInfo.size > 0) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        val payload = ByteArray(bufferInfo.size)
                        encodedData.get(payload)
                        val safePts = maxOf(lastPtsUs + 1L, bufferInfo.presentationTimeUs)
                        lastPtsUs = safePts
                        onEncodedSample(payload, safePts)
                        wroteSample = true
                    }

                    activeCodec.releaseOutputBuffer(outputIndex, false)
                    if (isEos) break
                }
            }
        }

        override fun finish() {
            if (finished) return
            finished = true

            val activeCodec = codec
            if (activeCodec != null) {
                try {
                    var eosQueued = false
                    for (attempt in 0 until 200) {
                        val inputIndex = activeCodec.dequeueInputBuffer(10_000)
                        if (inputIndex >= 0) {
                            val ptsUs = (totalSamplesFed * 1_000_000L) / sampleRate
                            activeCodec.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                ptsUs,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            eosQueued = true
                            break
                        }
                        drainEncoder(activeCodec, endOfStream = false)
                    }
                    if (eosQueued) {
                        drainEncoder(activeCodec, endOfStream = true)
                    }
                } finally {
                    releaseCodecSafely()
                }
            }

            if (capturedOutputFormat == null || !wroteSample) {
                throw IllegalStateException("AAC ses parçası kodlanamadı")
            }
            onFinishContainer()
        }

        private fun releaseCodecSafely() {
            val activeCodec = codec ?: return
            codec = null
            try {
                activeCodec.stop()
            } catch (_: Exception) {}
            try {
                activeCodec.release()
            } catch (_: Exception) {}
        }

        override fun close() {
            if (closed) return
            closed = true
            releaseCodecSafely()
            onCloseContainer()
        }
    }

    private class StreamingM4aSink(
        outputFile: File,
        sampleRate: Int
    ) : BaseAacEncoderSink(sampleRate) {

        private val muxer = Mp4BoxMuxer(outputFile = outputFile, isAudioOnlyM4a = true)

        override fun onOutputFormatReady(outputFormat: MediaFormat) {
            muxer.configureAudioTrack(
                format = outputFormat,
                fallbackSampleRate = sampleRate,
                fallbackChannels = 2
            )
        }

        override fun onEncodedSample(bytes: ByteArray, ptsUs: Long) {
            muxer.writeAudioSample(bytes, ptsUs)
        }

        override fun onFinishContainer() {
            muxer.finish()
        }

        override fun onCloseContainer() {
            muxer.close()
        }
    }

    private class AacPacketSink(
        outputFile: File,
        sampleRate: Int
    ) : BaseAacEncoderSink(sampleRate) {

        private val dos = DataOutputStream(BufferedOutputStream(FileOutputStream(outputFile), RAW_READ_BUFFER_BYTES))
        private var packetCount = 0
        private var streamClosed = false

        override fun onEncodedSample(bytes: ByteArray, ptsUs: Long) {
            dos.writeLong(ptsUs)
            dos.writeInt(bytes.size)
            dos.write(bytes)
            packetCount++
        }

        override fun onFinishContainer() {
            if (!streamClosed) {
                streamClosed = true
                dos.flush()
                dos.close()
            }
        }

        override fun onCloseContainer() {
            if (!streamClosed) {
                streamClosed = true
                try {
                    dos.close()
                } catch (_: Exception) {}
            }
        }

        fun buildResult(): EncodedAacStreamResult? {
            val fmt = capturedOutputFormat ?: return null
            if (packetCount <= 0) return null
            return EncodedAacStreamResult(outputFormat = fmt, packetCount = packetCount)
        }
    }

    internal fun hasAudibleSamples(samples: ShortArray): Boolean {
        if (samples.isEmpty()) return false
        for (sample in samples) {
            if (sample != 0.toShort()) return true
        }
        return false
    }

    internal fun readWavFile(file: File): WavAudioData {
        val bytes = file.readBytes()
        if (bytes.size < 44) {
            throw IllegalStateException("Geçersiz WAV dosyası")
        }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val riff = ByteArray(4)
        buffer.get(riff)
        if (String(riff) != "RIFF") {
            throw IllegalStateException("RIFF başlığı bulunamadı")
        }
        buffer.int
        val wave = ByteArray(4)
        buffer.get(wave)
        if (String(wave) != "WAVE") {
            throw IllegalStateException("WAVE başlığı bulunamadı")
        }

        var audioFormat = 1
        var sampleRate = 22050
        var numChannels = 1
        var bitsPerSample = 16
        var pcmBytes = ByteArray(0)

        while (buffer.remaining() >= 8) {
            val chunkIdBytes = ByteArray(4)
            buffer.get(chunkIdBytes)
            val chunkId = String(chunkIdBytes)
            val rawChunkSize = buffer.int.toLong() and 0xFFFFFFFFL
            val remaining = buffer.remaining().toLong()
            val safeSize = minOf(rawChunkSize, remaining).toInt()

            when (chunkId) {
                "fmt " -> {
                    if (safeSize < 16) break
                    val startPos = buffer.position()
                    audioFormat = buffer.short.toInt() and 0xFFFF
                    numChannels = buffer.short.toInt() and 0xFFFF
                    sampleRate = buffer.int
                    buffer.int
                    buffer.short
                    bitsPerSample = buffer.short.toInt() and 0xFFFF
                    buffer.position(startPos + safeSize)
                }

                "data" -> {
                    val dataSize = if (rawChunkSize == 0L && remaining > 0L) {
                        remaining.toInt()
                    } else {
                        safeSize
                    }
                    pcmBytes = ByteArray(dataSize)
                    buffer.get(pcmBytes)
                }

                else -> {
                    buffer.position(buffer.position() + safeSize)
                }
            }
            if (safeSize % 2 != 0 && buffer.hasRemaining()) {
                buffer.get()
            }
        }

        val shorts = when {
            audioFormat == 3 && bitsPerSample == 32 -> {
                val floatCount = pcmBytes.size / 4
                val floats = FloatArray(floatCount)
                ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(floats)
                ShortArray(floatCount) { idx ->
                    (floats[idx].coerceIn(-1.0f, 1.0f) * 32767f).toInt().toShort()
                }
            }

            else -> {
                val shortCount = pcmBytes.size / 2
                ShortArray(shortCount).also {
                    ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it)
                }
            }
        }

        if (shorts.isEmpty()) {
            throw IllegalStateException("TTS ses çıktısı boş")
        }

        return WavAudioData(
            sampleRate = sampleRate,
            numChannels = numChannels.coerceIn(1, 2),
            bitsPerSample = bitsPerSample,
            pcmSamples = shorts
        )
    }

    internal fun combinePcmSegments(
        segments: List<WavAudioData>,
        targetSampleRate: Int,
        targetChannels: Int,
        pauseMs: Int
    ): ShortArray {
        val totalOut = ByteArrayOutputStream()
        val pauseSamples = ((targetSampleRate * pauseMs) / 1000) * targetChannels
        val silenceBytes = ByteArray(pauseSamples * 2)

        segments.forEachIndexed { index, seg ->
            val channelNormalized = convertChannels(seg.pcmSamples, seg.numChannels, targetChannels)
            val resampled = resamplePcm(
                input = channelNormalized,
                channels = targetChannels,
                srcRate = seg.sampleRate,
                dstRate = targetSampleRate
            )
            val segByteBuffer = ByteBuffer.allocate(resampled.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            segByteBuffer.asShortBuffer().put(resampled)
            totalOut.write(segByteBuffer.array())

            if (index < segments.lastIndex && silenceBytes.isNotEmpty()) {
                totalOut.write(silenceBytes)
            }
        }

        val mergedBytes = totalOut.toByteArray()
        val result = ShortArray(mergedBytes.size / 2)
        ByteBuffer.wrap(mergedBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(result)
        return result
    }

    internal fun normalizeQuietAudio(samples: ShortArray): ShortArray {
        if (samples.isEmpty()) return samples
        var peak = 0
        for (sample in samples) {
            val absSample = kotlin.math.abs(sample.toInt())
            if (absSample > peak) peak = absSample
        }
        if (peak == 0 || peak >= 18_000) return samples

        val targetPeak = 24_000.0
        val gain = (targetPeak / peak.toDouble()).coerceIn(1.0, 3.0)
        return ShortArray(samples.size) { index ->
            (samples[index].toDouble() * gain)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
    }

    internal fun wrapWithLeadTrailSilence(
        samples: ShortArray,
        sampleRate: Int,
        channels: Int,
        leadMs: Int,
        trailMs: Int
    ): ShortArray {
        val leadSamples = ((sampleRate * leadMs) / 1000) * channels
        val trailSamples = ((sampleRate * trailMs) / 1000) * channels
        val out = ShortArray(leadSamples + samples.size + trailSamples)
        System.arraycopy(samples, 0, out, leadSamples, samples.size)
        return out
    }

    internal fun convertChannels(input: ShortArray, srcChannels: Int, dstChannels: Int): ShortArray {
        if (srcChannels == dstChannels) return input
        return if (srcChannels == 1 && dstChannels == 2) {
            ShortArray(input.size * 2).also { out ->
                for (i in input.indices) {
                    out[i * 2] = input[i]
                    out[i * 2 + 1] = input[i]
                }
            }
        } else {
            val frames = input.size / 2
            ShortArray(frames).also { out ->
                for (i in 0 until frames) {
                    val avg = (input[i * 2].toInt() + input[i * 2 + 1].toInt()) / 2
                    out[i] = avg.toShort()
                }
            }
        }
    }

    internal fun resamplePcm(
        input: ShortArray,
        channels: Int,
        srcRate: Int,
        dstRate: Int
    ): ShortArray {
        if (srcRate == dstRate || input.isEmpty()) return input
        val srcFrames = input.size / channels
        val dstFrames = ((srcFrames.toLong() * dstRate) / srcRate).toInt().coerceAtLeast(1)
        val output = ShortArray(dstFrames * channels)
        val ratio = srcRate.toDouble() / dstRate.toDouble()

        for (dstFrame in 0 until dstFrames) {
            val srcPos = dstFrame * ratio
            val idx0 = srcPos.toInt().coerceIn(0, srcFrames - 1)
            val idx1 = (idx0 + 1).coerceIn(0, srcFrames - 1)
            val frac = srcPos - idx0
            for (ch in 0 until channels) {
                val s0 = input[idx0 * channels + ch].toDouble()
                val s1 = input[idx1 * channels + ch].toDouble()
                output[dstFrame * channels + ch] = (s0 + (s1 - s0) * frac).toInt().toShort()
            }
        }
        return output
    }

    internal fun writeWavFile(
        file: File,
        samples: ShortArray,
        sampleRate: Int,
        numChannels: Int
    ) {
        val dataSize = samples.size * 2
        val byteRate = sampleRate * numChannels * 2
        val blockAlign = numChannels * 2

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(numChannels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(16)
            put("data".toByteArray())
            putInt(dataSize)
        }.array()

        val pcmBuffer = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        pcmBuffer.asShortBuffer().put(samples)

        FileOutputStream(file).use { out ->
            out.write(header)
            out.write(pcmBuffer.array())
        }
    }

    internal fun saveFileToDestination(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String,
        saveTreeUriString: String?
    ): String? {
        val resolver = context.contentResolver

        if (!saveTreeUriString.isNullOrBlank()) {
            val treeUri = Uri.parse(saveTreeUriString)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
            )
            val targetDocUri = DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                mimeType,
                fileName
            ) ?: throw IllegalStateException("Seçili klasörde dosya oluşturulamadı")

            resolver.openOutputStream(targetDocUri)?.use { out ->
                copyFileToStream(sourceFile, out)
            } ?: throw IllegalStateException("Hedef dosya akışı açılamadı")
            return targetDocUri.toString()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ReadAloud")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("İndirilenler klasörüne yazılamadı")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    copyFileToStream(sourceFile, out)
                } ?: throw IllegalStateException("Çıktı akışı açılamadı")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return uri.toString()
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
        } else {
            val fallbackDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_MUSIC),
                "ReadAloud"
            ).apply { mkdirs() }
            val dest = File(fallbackDir, fileName)
            FileOutputStream(dest).use { out ->
                copyFileToStream(sourceFile, out)
            }
            return Uri.fromFile(dest).toString()
        }
    }

    private fun copyFileToStream(source: File, outputStream: OutputStream) {
        FileInputStream(source).use { input ->
            input.copyTo(outputStream)
            outputStream.flush()
        }
    }
}
