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

    private data class WavAudioData(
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
        insertPauseBetweenSegments: Boolean
    ): String = withContext(Dispatchers.IO) {
        if (segmentFiles.isEmpty()) {
            throw IllegalStateException("Dışa aktarılacak ses bulunamadı")
        }

        val parsedSegments = segmentFiles.map { readWavFile(it) }
        val targetSampleRate = parsedSegments.first().sampleRate
        val targetChannels = parsedSegments.first().numChannels

        val combinedPcm = combinePcmSegments(
            segments = parsedSegments,
            targetSampleRate = targetSampleRate,
            targetChannels = targetChannels,
            pauseMs = if (insertPauseBetweenSegments) 280 else 60
        )

        val tempDir = File(context.cacheDir, "export_tmp").apply { mkdirs() }
        val tempOutputFile = File(tempDir, "export_${System.currentTimeMillis()}.${format.extension}")

        try {
            when (format) {
                AudioFormat.WAV -> writeWavFile(
                    file = tempOutputFile,
                    samples = combinedPcm,
                    sampleRate = targetSampleRate,
                    numChannels = targetChannels
                )

                AudioFormat.M4A -> encodePcmToM4a(
                    outputFile = tempOutputFile,
                    samples = combinedPcm,
                    sampleRate = targetSampleRate,
                    numChannels = targetChannels
                )
            }

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safePrefix = filePrefix
                .replace(Regex("[^a-zA-Z0-9_\\-ğüşıöçĞÜŞİÖÇ ]"), "")
                .trim()
                .replace(" ", "_")
                .take(24)
                .ifBlank { "read_aloud" }
            val finalFileName = "${safePrefix}_$timestamp.${format.extension}"

            saveFileToDestination(
                context = context,
                sourceFile = tempOutputFile,
                fileName = finalFileName,
                mimeType = format.mimeType,
                saveTreeUriString = saveTreeUriString
            )
            finalFileName
        } finally {
            tempOutputFile.delete()
        }
    }

    private fun readWavFile(file: File): WavAudioData {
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
        buffer.int // chunkSize
        val wave = ByteArray(4)
        buffer.get(wave)
        if (String(wave) != "WAVE") {
            throw IllegalStateException("WAVE başlığı bulunamadı")
        }

        var sampleRate = 22050
        var numChannels = 1
        var bitsPerSample = 16
        var pcmBytes = ByteArray(0)

        while (buffer.remaining() >= 8) {
            val chunkIdBytes = ByteArray(4)
            buffer.get(chunkIdBytes)
            val chunkId = String(chunkIdBytes)
            val chunkSize = buffer.int
            if (chunkSize < 0 || chunkSize > buffer.remaining()) break

            when (chunkId) {
                "fmt " -> {
                    val startPos = buffer.position()
                    buffer.short // audioFormat
                    numChannels = buffer.short.toInt() and 0xFFFF
                    sampleRate = buffer.int
                    buffer.int // byteRate
                    buffer.short // blockAlign
                    bitsPerSample = buffer.short.toInt() and 0xFFFF
                    buffer.position(startPos + chunkSize)
                }

                "data" -> {
                    pcmBytes = ByteArray(chunkSize)
                    buffer.get(pcmBytes)
                }

                else -> {
                    buffer.position(buffer.position() + chunkSize)
                }
            }
            if (chunkSize % 2 != 0 && buffer.hasRemaining()) {
                buffer.get() // pad byte
            }
        }

        val shortCount = pcmBytes.size / 2
        val shorts = ShortArray(shortCount)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)

        return WavAudioData(
            sampleRate = sampleRate,
            numChannels = numChannels.coerceIn(1, 2),
            bitsPerSample = bitsPerSample,
            pcmSamples = shorts
        )
    }

    private fun combinePcmSegments(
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

    private fun convertChannels(input: ShortArray, srcChannels: Int, dstChannels: Int): ShortArray {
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

    private fun resamplePcm(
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

    private fun writeWavFile(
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
            putInt(16) // Subchunk1Size for PCM
            putShort(1) // PCM format
            putShort(numChannels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(16) // bits per sample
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
        val pcmBytes = ByteArray(samples.size * 2)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples)

        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            sampleRate,
            numChannels
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false

        val bufferInfo = MediaCodec.BufferInfo()
        var inputOffset = 0
        var inputDone = false
        var outputDone = false
        var totalSamplesFed = 0L
        val bytesPerFrame = numChannels * 2

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inputIndex = codec.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                        if (inputBuffer != null) {
                            inputBuffer.clear()
                            if (inputOffset >= pcmBytes.size) {
                                val ptsUs = (totalSamplesFed * 1_000_000L) / sampleRate
                                codec.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    0,
                                    ptsUs,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val chunkLen = minOf(inputBuffer.remaining(), pcmBytes.size - inputOffset)
                                inputBuffer.put(pcmBytes, inputOffset, chunkLen)
                                val ptsUs = (totalSamplesFed * 1_000_000L) / sampleRate
                                codec.queueInputBuffer(inputIndex, 0, chunkLen, ptsUs, 0)
                                inputOffset += chunkLen
                                totalSamplesFed += chunkLen / bytesPerFrame
                            }
                        }
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }

                    outputIndex >= 0 -> {
                        val encodedData = codec.getOutputBuffer(outputIndex)
                        if (encodedData != null) {
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                bufferInfo.size = 0
                            }
                            if (bufferInfo.size > 0 && muxerStarted) {
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                            }
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            try {
                codec.stop()
            } catch (_: Exception) {}
            codec.release()
            if (muxerStarted) {
                try {
                    muxer.stop()
                } catch (_: Exception) {}
            }
            muxer.release()
        }
    }

    private fun saveFileToDestination(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String,
        saveTreeUriString: String?
    ) {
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
            return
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
        }
    }

    private fun copyFileToStream(source: File, outputStream: OutputStream) {
        FileInputStream(source).use { input ->
            input.copyTo(outputStream)
            outputStream.flush()
        }
    }
}
