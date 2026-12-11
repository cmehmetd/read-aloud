package com.example.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import com.example.audio.Mp4BoxMuxer
import com.example.audio.OfflineAudioExporter
import com.example.audio.OfflineTtsManager
import com.example.audio.SsmlSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext

object HtmlVideoExporter {

    private const val SILENT_SCENE_DEFAULT_MS = 3000L
    private const val HTML_VIDEO_FPS = 20

    suspend fun exportHtmlVideo(
        context: Context,
        ttsManager: OfflineTtsManager,
        script: HtmlVideoScript,
        fallbackVoiceName: String?,
        speechRate: Float,
        speechPitch: Float,
        saveTreeUriString: String?,
        filePrefix: String,
        onStageProgress: (stageLabel: String, fraction: Float) -> Unit = { _, _ -> }
    ): OfflineAudioExporter.SavedAudioResult = withContext(Dispatchers.IO) {
        if (script.scenes.isEmpty()) {
            throw IllegalStateException("Videoya dönüştürülecek sahne bulunamadı")
        }

        val workDir = File(context.cacheDir, "html_video_export_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        val tempAacPacketsFile = File(workDir, "audio_packets.bin")
        val tempMuxedFile = File(workDir, "final_video.mp4")

        try {
            val timelineRequests = mutableListOf<OfflineTtsManager.TtsTimelineRequest>()
            val defaultVoice = ttsManager.resolveVoiceName(script.defaultVoice, fallbackVoiceName)

            script.scenes.forEach { scene ->
                val sceneVoice = ttsManager.resolveVoiceName(scene.voiceOverride, defaultVoice)
                if (scene.pauseBeforeMs > 0L) {
                    timelineRequests.add(
                        OfflineTtsManager.TtsTimelineRequest(
                            voiceName = null,
                            pauseMs = scene.pauseBeforeMs,
                            tag = scene.index
                        )
                    )
                }
                for (seg in scene.spokenSegments) {
                    when (seg) {
                        is SsmlSegment.Pause -> {
                            timelineRequests.add(
                                OfflineTtsManager.TtsTimelineRequest(
                                    voiceName = null,
                                    pauseMs = seg.durationMs,
                                    tag = scene.index
                                )
                            )
                        }

                        is SsmlSegment.Speech -> {
                            val resolvedVoice = ttsManager.resolveVoiceName(seg.voiceName, sceneVoice)
                            timelineRequests.add(
                                OfflineTtsManager.TtsTimelineRequest(
                                    voiceName = resolvedVoice,
                                    text = seg.text,
                                    rate = (speechRate * seg.rateMultiplier).coerceIn(0.5f, 2.0f),
                                    pitch = (speechPitch * seg.pitchMultiplier).coerceIn(0.5f, 2.0f),
                                    tag = scene.index
                                )
                            )
                        }
                    }
                }
                if (scene.pauseAfterMs > 0L) {
                    timelineRequests.add(
                        OfflineTtsManager.TtsTimelineRequest(
                            voiceName = null,
                            pauseMs = scene.pauseAfterMs,
                            tag = scene.index
                        )
                    )
                }
            }

            val hasSpeechRequests = timelineRequests.any { !it.text.isNullOrBlank() }
            val synthesizedItems = if (hasSpeechRequests) {
                ttsManager.synthesizeTimelineToWav(
                    requests = timelineRequests,
                    tempDir = workDir,
                    onProgress = { completed, total ->
                        val frac = (completed.toFloat() / total.coerceAtLeast(1).toFloat()) * 0.35f
                        onStageProgress("Sahne sesleri sentezleniyor ($completed/$total)...", frac.coerceAtLeast(0.05f))
                    }
                )
            } else {
                timelineRequests.map {
                    OfflineTtsManager.SynthesizedTimelineItem.Silence(durationMs = it.pauseMs, tag = it.tag)
                }
            }

            val audioExportItems = mutableListOf<OfflineAudioExporter.ExportAudioItem>()
            val sceneTimings = mutableListOf<HtmlSceneTiming>()
            val itemsByScene = synthesizedItems.groupBy { it.tag }

            var cursorMs = 0L
            for (scene in script.scenes) {
                coroutineContext.ensureActive()
                val startMs = cursorMs
                val sceneItems = itemsByScene[scene.index].orEmpty()
                var sceneAudioDurationMs = 0L

                sceneItems.forEachIndexed { idx, item ->
                    when (item) {
                        is OfflineTtsManager.SynthesizedTimelineItem.AudioSegment -> {
                            audioExportItems.add(OfflineAudioExporter.ExportAudioItem.AudioFile(item.file))
                            sceneAudioDurationMs += item.durationMs
                            val next = sceneItems.getOrNull(idx + 1)
                            if (next is OfflineTtsManager.SynthesizedTimelineItem.AudioSegment) {
                                sceneAudioDurationMs += 60L
                            }
                        }

                        is OfflineTtsManager.SynthesizedTimelineItem.Silence -> {
                            if (item.durationMs > 0L) {
                                audioExportItems.add(OfflineAudioExporter.ExportAudioItem.Silence(item.durationMs))
                                sceneAudioDurationMs += item.durationMs
                            }
                        }
                    }
                }

                val targetMinMs = when {
                    scene.minDurationMs > 0L -> scene.minDurationMs
                    sceneAudioDurationMs <= 0L -> SILENT_SCENE_DEFAULT_MS
                    else -> sceneAudioDurationMs
                }
                val trailingPadMs = (targetMinMs - sceneAudioDurationMs).coerceAtLeast(240L)
                audioExportItems.add(OfflineAudioExporter.ExportAudioItem.Silence(trailingPadMs))
                sceneAudioDurationMs += trailingPadMs

                val endMs = startMs + sceneAudioDurationMs
                sceneTimings.add(HtmlSceneTiming(sceneIndex = scene.index, startMs = startMs, endMs = endMs))
                cursorMs = endMs
            }

            val totalDurationMs = cursorMs.coerceAtLeast(1000L)

            // 1. Encode AAC packets first so AAC & AVC codecs never overlap in resource allocation
            onStageProgress("Video ses kanalı hazırlanıyor...", 0.38f)
            val encodedAacResult = OfflineAudioExporter.encodeTimelineToAacPackets(
                items = audioExportItems,
                packetsOutputFile = tempAacPacketsFile,
                insertPauseBetweenSpeech = false,
                includeLeadTrailSilence = false,
                onStageProgress = { _, frac ->
                    onStageProgress("Video ses kanalı hazırlanıyor...", 0.38f + (frac - 0.70f).coerceAtLeast(0f) * 0.25f)
                }
            )

            // Delete intermediate WAV segment files before spinning up WebView + H.264 encoder to free pagecache/RAM.
            synthesizedItems.forEach { item ->
                if (item is OfflineTtsManager.SynthesizedTimelineItem.AudioSegment) {
                    try {
                        item.file.delete()
                    } catch (_: Throwable) {
                    }
                }
            }

            // 2. Render HTML+CSS+JS frames via WebView -> H.264 AVC -> pure-Kotlin Mp4BoxMuxer
            encodeWebViewFramesAndMuxToMp4(
                context = context,
                script = script,
                timings = sceneTimings,
                totalDurationMs = totalDurationMs,
                aacPacketsFile = tempAacPacketsFile,
                aacResult = encodedAacResult,
                outputFile = tempMuxedFile,
                onProgress = { videoFrac ->
                    onStageProgress(
                        "HTML sahneleri işleniyor (%${(videoFrac * 100).toInt()})...",
                        0.45f + videoFrac * 0.49f
                    )
                }
            )

            if (!tempMuxedFile.exists() || tempMuxedFile.length() == 0L) {
                throw IllegalStateException("MP4 video dosyası oluşturulamadı")
            }

            onStageProgress("Cihaza kaydediliyor...", 0.96f)
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safePrefix = filePrefix
                .replace(Regex("[^a-zA-Z0-9_\\-ğüşıöçĞÜŞİÖÇ ]"), "")
                .trim()
                .replace(" ", "_")
                .take(24)
                .ifBlank { "read_aloud_video" }
            val finalFileName = "${safePrefix}_$timestamp.mp4"

            val savedUriString = OfflineAudioExporter.saveFileToDestination(
                context = context,
                sourceFile = tempMuxedFile,
                fileName = finalFileName,
                mimeType = "video/mp4",
                saveTreeUriString = saveTreeUriString
            )

            onStageProgress("Tamamlandı", 1.0f)
            OfflineAudioExporter.SavedAudioResult(fileName = finalFileName, uriString = savedUriString)
        } finally {
            workDir.deleteRecursively()
        }
    }

    private suspend fun encodeWebViewFramesAndMuxToMp4(
        context: Context,
        script: HtmlVideoScript,
        timings: List<HtmlSceneTiming>,
        totalDurationMs: Long,
        aacPacketsFile: File,
        aacResult: OfflineAudioExporter.EncodedAacStreamResult?,
        outputFile: File,
        onProgress: (Float) -> Unit
    ) {
        val width = MarkdownVideoExporter.align16(script.resolution.width)
        val height = MarkdownVideoExporter.align16(script.resolution.height)
        // Cap offscreen WebView raster size at 960x540 (16:9) / 540x960 (9:16) to nearly halve renderer RAM
        // on low-memory emulators while density-compensated viewport + GL_LINEAR keeps framing exact & crisp.
        val (renderWidth, renderHeight) = when {
            width > height && width >= 1280 -> 960 to 540
            height > width && height >= 1280 -> 540 to 960
            else -> width to height
        }
        val bitrate = when {
            width >= 1920 -> 4_500_000
            width >= 1280 -> 2_800_000
            else -> 1_600_000
        }

        val deviceDensity = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val runtimeHtml = HtmlVideoParser.buildRuntimeHtml(
            script = script,
            sceneTimings = timings,
            width = renderWidth,
            height = renderHeight,
            exportMode = true,
            initialSceneIndex = 0,
            deviceDensity = deviceDensity
        )

        // Allow any just-unmounted preview WebView renderer teardown to finish cleanly before binding export WebView.
        delay(180L)

        val fps = HTML_VIDEO_FPS
        val webRenderer = HtmlWebViewFrameRenderer.createAndLoad(
            context = context,
            runtimeHtml = runtimeHtml,
            width = renderWidth,
            height = renderHeight
        )

        // Dedicated single-thread executor preserves OpenGL ES / EGL thread affinity across Dispatchers.Main suspends!
        val glExecutor = Executors.newSingleThreadExecutor()
        val glDispatcher = glExecutor.asCoroutineDispatcher()

        try {
            withContext(glDispatcher) {
                val encoder = MarkdownVideoExporter.createConfiguredAvcEncoder(
                    width = width,
                    height = height,
                    bitrate = bitrate
                )
                var encoderReleased = false
                var inputSurface: Surface? = null
                var eglSurfaceHelper: MarkdownVideoExporter.EglInputSurface? = null
                val muxer = Mp4BoxMuxer(outputFile = outputFile, isAudioOnlyM4a = false)
                val aacReader = if (aacResult != null && aacPacketsFile.exists() && aacPacketsFile.length() > 0L) {
                    MarkdownVideoExporter.AacPacketReader(aacPacketsFile)
                } else {
                    null
                }
                var videoTrackConfigured = false
                var audioTrackConfigured = false
                var wroteVideoSample = false
                var lastVideoPtsUs = -1L
                var lastAudioPtsUs = -1L
                var frontBitmap = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888)
                var backBitmap = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888)

                fun ensureTracksConfigured(videoFormat: MediaFormat?) {
                    if (!videoTrackConfigured && videoFormat != null) {
                        muxer.configureVideoTrack(videoFormat, width, height, fps)
                        videoTrackConfigured = true
                    }
                    if (!audioTrackConfigured && aacResult != null) {
                        muxer.configureAudioTrack(
                            format = aacResult.outputFormat,
                            fallbackSampleRate = 44100,
                            fallbackChannels = 2
                        )
                        audioTrackConfigured = true
                    }
                }

                fun interleaveAudioUpTo(limitPtsUs: Long) {
                    val reader = aacReader ?: return
                    while (reader.hasNext() && reader.peekPtsUs() <= limitPtsUs) {
                        val (aPts, aBytes) = reader.readNext() ?: break
                        val safeAudioPts = maxOf(lastAudioPtsUs + 1L, aPts)
                        lastAudioPtsUs = safeAudioPts
                        muxer.writeAudioSample(aBytes, safeAudioPts)
                    }
                }

                try {
                    inputSurface = encoder.createInputSurface()
                    eglSurfaceHelper = MarkdownVideoExporter.EglInputSurface(inputSurface).also { it.makeCurrent() }
                    encoder.start()

                    val bufferInfo = MediaCodec.BufferInfo()

                    fun drainVideoEncoder(endOfStream: Boolean) {
                        if (endOfStream) {
                            encoder.signalEndOfInputStream()
                        }
                        var idleLoops = 0
                        while (true) {
                            val outputIndex = encoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000 else 0)
                            if (outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                                if (!endOfStream) break
                                idleLoops++
                                if (idleLoops > 400) break
                            } else if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                                idleLoops = 0
                                ensureTracksConfigured(encoder.outputFormat)
                            } else if (outputIndex >= 0) {
                                idleLoops = 0
                                val encodedData = encoder.getOutputBuffer(outputIndex)
                                val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                                val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0

                                if (encodedData != null && bufferInfo.size > 0) {
                                    val packetBytes = ByteArray(bufferInfo.size)
                                    encodedData.position(bufferInfo.offset)
                                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                    encodedData.get(packetBytes)

                                    if (isCodecConfig) {
                                        muxer.ingestAvcConfigBytes(packetBytes)
                                    } else {
                                        if (!videoTrackConfigured) {
                                            ensureTracksConfigured(encoder.outputFormat)
                                        }
                                        val safePts = maxOf(lastVideoPtsUs + 1L, bufferInfo.presentationTimeUs)
                                        lastVideoPtsUs = safePts
                                        interleaveAudioUpTo(safePts)
                                        muxer.writeVideoSample(packetBytes, safePts, bufferInfo.flags)
                                        wroteVideoSample = true
                                    }
                                }
                                encoder.releaseOutputBuffer(outputIndex, false)
                                if (isEos) break
                            }
                        }
                    }

                    val totalFrames = ((totalDurationMs * fps) / 1000L).coerceAtLeast(fps.toLong())
                    val glRenderer = MarkdownVideoExporter.GlQuadTextureRenderer()

                    suspend fun renderFrameInto(idx: Long, targetBitmap: Bitmap) {
                        val tMs = (idx * 1000L) / fps
                        val timingIdx = findTimingIndex(timings, tMs)
                        val timing = timings[timingIdx]
                        val sceneElapsedMs = (tMs - timing.startMs).coerceAtLeast(0L)
                        val sceneProgress = (sceneElapsedMs.toFloat() / timing.durationMs.toFloat()).coerceIn(0f, 1f)
                        webRenderer.renderFrame(
                            timeMs = tMs,
                            sceneIndex = timing.sceneIndex,
                            sceneElapsedMs = sceneElapsedMs,
                            sceneDurationMs = timing.durationMs,
                            sceneProgress = sceneProgress,
                            outBitmap = targetBitmap
                        )
                    }

                    // Pre-render frame 0 before starting double-buffered GL/WebView overlap loop
                    renderFrameInto(0L, frontBitmap)

                    for (frameIdx in 0L until totalFrames) {
                        coroutineContext.ensureActive()

                        val nextIdx = frameIdx + 1L
                        val nextRenderDeferred = if (nextIdx < totalFrames) {
                            async(Dispatchers.Main) {
                                renderFrameInto(nextIdx, backBitmap)
                            }
                        } else {
                            null
                        }

                        glRenderer.uploadBitmap(frontBitmap)
                        glRenderer.drawFrame(width, height)
                        val ptsNs = (frameIdx * 1_000_000_000L) / fps
                        eglSurfaceHelper.setPresentationTime(ptsNs)
                        eglSurfaceHelper.swapBuffers()

                        drainVideoEncoder(endOfStream = false)

                        nextRenderDeferred?.await()
                        val swap = frontBitmap
                        frontBitmap = backBitmap
                        backBitmap = swap

                        if (frameIdx % (fps / 2).coerceAtLeast(1) == 0L || frameIdx == totalFrames - 1L) {
                            onProgress(((frameIdx + 1).toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f))
                        }
                    }

                    drainVideoEncoder(endOfStream = true)
                    glRenderer.release()

                    interleaveAudioUpTo(Long.MAX_VALUE)

                    if (!videoTrackConfigured || !wroteVideoSample) {
                        throw IllegalStateException("Video karesi kodlanamadı")
                    }

                    encoderReleased = true
                    try { encoder.stop() } catch (_: Exception) {}
                    try { encoder.release() } catch (_: Exception) {}
                    eglSurfaceHelper.release()
                    eglSurfaceHelper = null
                    try { inputSurface.release() } catch (_: Exception) {}
                    inputSurface = null

                    muxer.finish()
                } finally {
                    frontBitmap.recycle()
                    backBitmap.recycle()
                    aacReader?.close()
                    if (!encoderReleased) {
                        try { encoder.stop() } catch (_: Exception) {}
                        try { encoder.release() } catch (_: Exception) {}
                    }
                    eglSurfaceHelper?.release()
                    try { inputSurface?.release() } catch (_: Exception) {}
                    muxer.close()
                }
            }
        } finally {
            webRenderer.closeAsync()
            glDispatcher.close()
            glExecutor.shutdownNow()
        }
    }

    private fun findTimingIndex(timings: List<HtmlSceneTiming>, timeMs: Long): Int {
        for (i in timings.indices) {
            if (timeMs < timings[i].endMs) return i
        }
        return timings.lastIndex
    }
}
