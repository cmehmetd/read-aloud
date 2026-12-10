package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.example.model.AudioFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object OfflineAudioExporter {

    data class SavedAudioResult(
        val fileName: String,
        val uriString: String?
    )

    internal data class WavAudioData(
        val sampleRate: Int,
        val numChannels: Int,
        val bitsPerSample: Int,
        val pcmSamples: ShortArray
    )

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

        onStageProgress("Ses parçaları birleştiriliyor...", 0.72f)
        val parsedSegments = segmentFiles.map { readWavFile(it) }
        val targetSampleRate = parsedSegments.first().sampleRate
        val targetChannels = parsedSegments.first().numChannels

        val combinedPcm = combinePcmSegments(
            segments = parsedSegments,
            targetSampleRate = targetSampleRate,
            targetChannels = targetChannels,
            pauseMs = if (insertPauseBetweenSegments) 280 else 60
        )

        val normalizedPcm = normalizeQuietAudio(combinedPcm)
        if (!hasAudibleSamples(normalizedPcm)) {
            throw IllegalStateException("Seçili ses ile ses verisi üretilemedi. Lütfen başka bir ses seçin.")
        }

        // Add subtle leading/trailing silence so Bluetooth A2DP headphones don't clip the beginning when waking from idle
        val exportPcm = wrapWithLeadTrailSilence(
            samples = normalizedPcm,
            sampleRate = targetSampleRate,
            channels = targetChannels,
            leadMs = 350,
            trailMs = 200
        )

        val tempDir = File(context.cacheDir, "export_tmp").apply { mkdirs() }
        val tempOutputFile = File(tempDir, "export_${System.currentTimeMillis()}.${format.extension}")

        try {
            when (format) {
                AudioFormat.WAV -> {
                    onStageProgress("WAV dosyası hazırlanıyor...", 0.85f)
                    val stereoWav = convertChannels(exportPcm, targetChannels, 2)
                    writeWavFile(
                        file = tempOutputFile,
                        samples = stereoWav,
                        sampleRate = targetSampleRate,
                        numChannels = 2
                    )
                }

                AudioFormat.M4A -> {
                    onStageProgress("M4A formatına dönüştürülüyor...", 0.82f)
                    encodePcmToM4a(
                        outputFile = tempOutputFile,
                        samples = exportPcm,
                        sampleRate = targetSampleRate,
                        numChannels = targetChannels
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

    private fun encodePcmToM4a(
        outputFile: File,
        samples: ShortArray,
        sampleRate: Int,
        numChannels: Int
    ) {
        if (samples.isEmpty()) {
            throw IllegalStateException("Kodlanacak ses verisi boş")
        }

        // Standardize to 44100 Hz Stereo for universal Android AAC-LC encoder & Bluetooth A2DP playback compatibility
        val aacSampleRate = 44100
        val aacChannels = 2
        val stereoSamples = convertChannels(samples, numChannels, aacChannels)
        val aacSamples = resamplePcm(stereoSamples, aacChannels, sampleRate, aacSampleRate)

        val pcmBytes = ByteArray(aacSamples.size * 2)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(aacSamples)

        val bytesPerFrame = aacChannels * 2
        val aacFrameBytes = 1024 * bytesPerFrame

        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            aacSampleRate,
            aacChannels
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxOf(16384, aacFrameBytes * 2))
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        var muxer: MediaMuxer? = null
        var trackIndex = -1
        var muxerStarted = false
        var stopAttempted = false
        var wroteSample = false
        var lastPtsUs = -1L

        val bufferInfo = MediaCodec.BufferInfo()
        val writeBufferInfo = MediaCodec.BufferInfo()
        var inputOffset = 0
        var inputDone = false
        var outputDone = false
        var totalSamplesFed = 0L
        var idleOutputLoopsAfterInputDone = 0

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inputIndex = codec.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                        if (inputBuffer != null) {
                            inputBuffer.clear()
                            if (inputOffset >= pcmBytes.size) {
                                val ptsUs = (totalSamplesFed * 1_000_000L) / aacSampleRate
                                codec.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    0,
                                    ptsUs,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val maxAvail = minOf(
                                    inputBuffer.remaining(),
                                    minOf(aacFrameBytes, pcmBytes.size - inputOffset)
                                )
                                val chunkLen = (maxAvail / bytesPerFrame) * bytesPerFrame
                                if (chunkLen > 0) {
                                    inputBuffer.put(pcmBytes, inputOffset, chunkLen)
                                    val ptsUs = (totalSamplesFed * 1_000_000L) / aacSampleRate
                                    codec.queueInputBuffer(inputIndex, 0, chunkLen, ptsUs, 0)
                                    inputOffset += chunkLen
                                    totalSamplesFed += chunkLen / bytesPerFrame
                                } else {
                                    inputOffset = pcmBytes.size
                                }
                            }
                        }
                    }
                }

                // Drain all currently available encoded frames
                while (true) {
                    val outputIndex = codec.dequeueOutputBuffer(bufferInfo, if (inputDone) 10_000 else 0)
                    if (outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (inputDone) {
                            idleOutputLoopsAfterInputDone++
                            if (idleOutputLoopsAfterInputDone > 500) {
                                outputDone = true
                            }
                        }
                        break
                    } else if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        idleOutputLoopsAfterInputDone = 0
                        if (!muxerStarted) {
                            val newMuxer = MediaMuxer(
                                outputFile.absolutePath,
                                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                            )
                            trackIndex = newMuxer.addTrack(codec.outputFormat)
                            newMuxer.start()
                            muxer = newMuxer
                            muxerStarted = true
                        }
                    } else if (outputIndex >= 0) {
                        idleOutputLoopsAfterInputDone = 0
                        val encodedData = codec.getOutputBuffer(outputIndex)
                        val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0

                        if (encodedData != null && !isCodecConfig && bufferInfo.size > 0 && muxerStarted && muxer != null) {
                            encodedData.position(bufferInfo.offset)
                            encodedData.limit(bufferInfo.offset + bufferInfo.size)
                            val safePts = maxOf(lastPtsUs + 1L, bufferInfo.presentationTimeUs)
                            lastPtsUs = safePts
                            writeBufferInfo.set(
                                bufferInfo.offset,
                                bufferInfo.size,
                                safePts,
                                bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME
                            )
                            muxer.writeSampleData(trackIndex, encodedData, writeBufferInfo)
                            wroteSample = true
                        }

                        codec.releaseOutputBuffer(outputIndex, false)
                        if (isEos) {
                            outputDone = true
                            break
                        }
                    }
                }
            }

            if (!muxerStarted || !wroteSample) {
                throw IllegalStateException("M4A ses parçası yazılamadı")
            }

            stopAttempted = true
            muxer?.stop()
        } finally {
            try {
                codec.stop()
            } catch (_: Exception) {}
            try {
                codec.release()
            } catch (_: Exception) {}
            if (muxerStarted && wroteSample && !stopAttempted) {
                try {
                    muxer?.stop()
                } catch (_: Exception) {}
            }
            try {
                muxer?.release()
            } catch (_: Exception) {}
        }
    }

    private fun saveFileToDestination(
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
