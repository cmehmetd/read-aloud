package com.example.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Build
import android.view.Surface
import com.example.audio.Mp4BoxMuxer
import com.example.audio.OfflineAudioExporter
import com.example.audio.OfflineTtsManager
import com.example.audio.SsmlSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext

object MarkdownVideoExporter {

    internal const val VIDEO_FPS = 24
    private const val SILENT_SLIDE_DEFAULT_MS = 2500L

    private data class TimedSlideWindow(
        val slide: VideoSlide,
        val startMs: Long,
        val endMs: Long
    )

    suspend fun exportMarkdownVideo(
        context: Context,
        ttsManager: OfflineTtsManager,
        script: MarkdownVideoScript,
        fallbackVoiceName: String?,
        speechRate: Float,
        speechPitch: Float,
        saveTreeUriString: String?,
        filePrefix: String,
        onStageProgress: (stageLabel: String, fraction: Float) -> Unit = { _, _ -> }
    ): OfflineAudioExporter.SavedAudioResult = withContext(Dispatchers.IO) {
        if (script.slides.isEmpty()) {
            throw IllegalStateException("Videoya dönüştürülecek sahne bulunamadı")
        }

        val workDir = File(context.cacheDir, "video_export_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        val tempAacPacketsFile = File(workDir, "audio_packets.bin")
        val tempMuxedFile = File(workDir, "final_video.mp4")

        try {
            val timelineRequests = mutableListOf<OfflineTtsManager.TtsTimelineRequest>()
            val defaultVoice = ttsManager.resolveVoiceName(script.defaultVoice, fallbackVoiceName)

            script.slides.forEach { slide ->
                val slideVoice = ttsManager.resolveVoiceName(slide.voiceOverride, defaultVoice)
                if (slide.pauseBeforeMs > 0L) {
                    timelineRequests.add(
                        OfflineTtsManager.TtsTimelineRequest(
                            voiceName = null,
                            pauseMs = slide.pauseBeforeMs,
                            tag = slide.index
                        )
                    )
                }
                for (seg in slide.spokenSegments) {
                    when (seg) {
                        is SsmlSegment.Pause -> {
                            timelineRequests.add(
                                OfflineTtsManager.TtsTimelineRequest(
                                    voiceName = null,
                                    pauseMs = seg.durationMs,
                                    tag = slide.index
                                )
                            )
                        }

                        is SsmlSegment.Speech -> {
                            val resolvedVoice = ttsManager.resolveVoiceName(seg.voiceName, slideVoice)
                            timelineRequests.add(
                                OfflineTtsManager.TtsTimelineRequest(
                                    voiceName = resolvedVoice,
                                    text = seg.text,
                                    rate = (speechRate * seg.rateMultiplier).coerceIn(0.5f, 2.0f),
                                    pitch = (speechPitch * seg.pitchMultiplier).coerceIn(0.5f, 2.0f),
                                    tag = slide.index
                                )
                            )
                        }
                    }
                }
                if (slide.pauseAfterMs > 0L) {
                    timelineRequests.add(
                        OfflineTtsManager.TtsTimelineRequest(
                            voiceName = null,
                            pauseMs = slide.pauseAfterMs,
                            tag = slide.index
                        )
                    )
                }
            }

            // Synthesize only slides that have speech/pauses; silent slides get timed visuals below
            val hasSpeechRequests = timelineRequests.any { !it.text.isNullOrBlank() }
            val synthesizedItems = if (hasSpeechRequests) {
                ttsManager.synthesizeTimelineToWav(
                    requests = timelineRequests,
                    tempDir = workDir,
                    onProgress = { completed, total ->
                        val frac = (completed.toFloat() / total.coerceAtLeast(1).toFloat()) * 0.42f
                        onStageProgress("Sahne sesleri sentezleniyor ($completed/$total)...", frac.coerceAtLeast(0.05f))
                    }
                )
            } else {
                timelineRequests.map {
                    OfflineTtsManager.SynthesizedTimelineItem.Silence(durationMs = it.pauseMs, tag = it.tag)
                }
            }

            // Build exact slide windows & synchronized audio item list
            val audioExportItems = mutableListOf<OfflineAudioExporter.ExportAudioItem>()
            val slideWindows = mutableListOf<TimedSlideWindow>()
            val itemsBySlide = synthesizedItems.groupBy { it.tag }

            var cursorMs = 0L
            for (slide in script.slides) {
                coroutineContext.ensureActive()
                val startMs = cursorMs
                val slideItems = itemsBySlide[slide.index].orEmpty()
                var slideAudioDurationMs = 0L

                slideItems.forEachIndexed { idx, item ->
                    when (item) {
                        is OfflineTtsManager.SynthesizedTimelineItem.AudioSegment -> {
                            audioExportItems.add(OfflineAudioExporter.ExportAudioItem.AudioFile(item.file))
                            slideAudioDurationMs += item.durationMs
                            val next = slideItems.getOrNull(idx + 1)
                            if (next is OfflineTtsManager.SynthesizedTimelineItem.AudioSegment) {
                                slideAudioDurationMs += 60L
                            }
                        }

                        is OfflineTtsManager.SynthesizedTimelineItem.Silence -> {
                            if (item.durationMs > 0L) {
                                audioExportItems.add(OfflineAudioExporter.ExportAudioItem.Silence(item.durationMs))
                                slideAudioDurationMs += item.durationMs
                            }
                        }
                    }
                }

                // Pad visual slide if shorter than minDurationMs or if it's a silent visual-only slide with no explicit pause
                val targetMinMs = when {
                    slide.minDurationMs > 0L -> slide.minDurationMs
                    slideAudioDurationMs <= 0L -> SILENT_SLIDE_DEFAULT_MS
                    else -> slideAudioDurationMs
                }
                val trailingPadMs = (targetMinMs - slideAudioDurationMs).coerceAtLeast(220L)
                audioExportItems.add(OfflineAudioExporter.ExportAudioItem.Silence(trailingPadMs))
                slideAudioDurationMs += trailingPadMs

                val endMs = startMs + slideAudioDurationMs
                slideWindows.add(TimedSlideWindow(slide = slide, startMs = startMs, endMs = endMs))
                cursorMs = endMs
            }

            val totalDurationMs = cursorMs.coerceAtLeast(1000L)

            // 1. Encode AAC packets first and release the AAC MediaCodec completely before initializing AVC encoder
            onStageProgress("Video ses kanalı hazırlanıyor...", 0.45f)
            val encodedAacResult = OfflineAudioExporter.encodeTimelineToAacPackets(
                items = audioExportItems,
                packetsOutputFile = tempAacPacketsFile,
                insertPauseBetweenSpeech = false,
                includeLeadTrailSilence = false,
                onStageProgress = { _, frac ->
                    onStageProgress("Video ses kanalı hazırlanıyor...", 0.45f + (frac - 0.70f).coerceAtLeast(0f) * 0.35f)
                }
            )

            // 2. Render slides -> H.264 AVC -> interleave with pre-encoded AAC packets inside pure-Kotlin Mp4BoxMuxer
            encodeSlidesAndMuxToMp4(
                script = script,
                windows = slideWindows,
                totalDurationMs = totalDurationMs,
                aacPacketsFile = tempAacPacketsFile,
                aacResult = encodedAacResult,
                outputFile = tempMuxedFile,
                onProgress = { videoFrac ->
                    onStageProgress(
                        "Video kareleri oluşturuluyor (%${(videoFrac * 100).toInt()})...",
                        0.55f + videoFrac * 0.39f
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

    internal fun createConfiguredAvcEncoder(
        width: Int,
        height: Int,
        bitrate: Int
    ): MediaCodec {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, VIDEO_FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                setInteger(MediaFormat.KEY_PRIORITY, 0)
            }
        }

        val candidates = listOf(null, "c2.android.avc.encoder", "OMX.google.h264.encoder")
        var lastError: Throwable? = null
        for (codecName in candidates) {
            var candidate: MediaCodec? = null
            try {
                candidate = if (codecName == null) {
                    MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                } else {
                    MediaCodec.createByCodecName(codecName)
                }
                candidate.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                return candidate
            } catch (t: Throwable) {
                lastError = t
                try {
                    candidate?.release()
                } catch (_: Exception) {}
            }
        }
        throw IllegalStateException("Video kodlayıcı başlatılamadı", lastError)
    }

    internal class AacPacketReader(file: File) : AutoCloseable {
        private val dis = DataInputStream(BufferedInputStream(FileInputStream(file), 65536))
        private var nextPts: Long? = null
        private var nextPayload: ByteArray? = null
        private var closed = false

        init {
            advance()
        }

        fun hasNext(): Boolean = nextPayload != null

        fun peekPtsUs(): Long = nextPts ?: Long.MAX_VALUE

        fun readNext(): Pair<Long, ByteArray>? {
            val pts = nextPts ?: return null
            val payload = nextPayload ?: return null
            advance()
            return pts to payload
        }

        private fun advance() {
            if (closed) {
                nextPts = null
                nextPayload = null
                return
            }
            try {
                val pts = dis.readLong()
                val size = dis.readInt()
                if (size <= 0 || size > 4 * 1024 * 1024) {
                    nextPts = null
                    nextPayload = null
                    return
                }
                val bytes = ByteArray(size)
                dis.readFully(bytes)
                nextPts = pts
                nextPayload = bytes
            } catch (_: EOFException) {
                nextPts = null
                nextPayload = null
            }
        }

        override fun close() {
            if (!closed) {
                closed = true
                try {
                    dis.close()
                } catch (_: Exception) {}
            }
        }
    }

    private suspend fun encodeSlidesAndMuxToMp4(
        script: MarkdownVideoScript,
        windows: List<TimedSlideWindow>,
        totalDurationMs: Long,
        aacPacketsFile: File,
        aacResult: OfflineAudioExporter.EncodedAacStreamResult?,
        outputFile: File,
        onProgress: (Float) -> Unit
    ) {
        val width = align16(script.resolution.width)
        val height = align16(script.resolution.height)
        val bitrate = when {
            width >= 1920 -> 4_500_000
            width >= 1280 -> 2_600_000
            else -> 1_600_000
        }

        val encoder = createConfiguredAvcEncoder(width = width, height = height, bitrate = bitrate)
        var encoderReleased = false
        var inputSurface: Surface? = null
        var eglSurfaceHelper: EglInputSurface? = null
        val muxer = Mp4BoxMuxer(outputFile = outputFile, isAudioOnlyM4a = false)
        val aacReader = if (aacResult != null && aacPacketsFile.exists() && aacPacketsFile.length() > 0L) {
            AacPacketReader(aacPacketsFile)
        } else {
            null
        }
        var videoTrackConfigured = false
        var audioTrackConfigured = false
        var wroteVideoSample = false
        var lastVideoPtsUs = -1L
        var lastAudioPtsUs = -1L

        val prevBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val currBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val compositedBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val transitionPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun ensureTracksConfigured(videoFormat: MediaFormat?) {
            if (!videoTrackConfigured && videoFormat != null) {
                muxer.configureVideoTrack(videoFormat, width, height, VIDEO_FPS)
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
            eglSurfaceHelper = EglInputSurface(inputSurface).also { it.makeCurrent() }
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

            val totalFrames = ((totalDurationMs * VIDEO_FPS) / 1000L).coerceAtLeast(VIDEO_FPS.toLong())
            val transitionMs = if (script.transitionType == VideoTransitionType.NONE) {
                0L
            } else {
                (script.transitionDurationSec * 1000f).toLong().coerceIn(50L, 2000L)
            }

            var currentWindowIdx = -1
            var prevRenderedIdx = -1
            var textureNeedsUpload = true
            val glRenderer = GlQuadTextureRenderer()

            for (frameIdx in 0L until totalFrames) {
                coroutineContext.ensureActive()
                val timeMs = (frameIdx * 1000L) / VIDEO_FPS
                val windowIdx = findWindowIndex(windows, timeMs)
                val window = windows[windowIdx]

                if (windowIdx != currentWindowIdx) {
                    if (currentWindowIdx >= 0) {
                        android.graphics.Canvas(prevBitmap).drawBitmap(currBitmap, 0f, 0f, null)
                        prevRenderedIdx = currentWindowIdx
                    }
                    SlideCanvasRenderer.renderSlideToBitmap(script, window.slide, currBitmap)
                    currentWindowIdx = windowIdx
                    textureNeedsUpload = true
                }

                val elapsedInSlideMs = (timeMs - window.startMs).coerceAtLeast(0L)
                val inTransition = prevRenderedIdx >= 0 &&
                    transitionMs > 0L &&
                    elapsedInSlideMs < transitionMs

                if (inTransition) {
                    val t = elapsedInSlideMs.toFloat() / transitionMs.toFloat()
                    SlideCanvasRenderer.renderTransitionFrame(
                        prevBitmap = prevBitmap,
                        currBitmap = currBitmap,
                        transitionType = script.transitionType,
                        progress = t,
                        outBitmap = compositedBitmap,
                        paint = transitionPaint
                    )
                    glRenderer.uploadBitmap(compositedBitmap)
                    textureNeedsUpload = true // Next static frame will re-upload currBitmap once transition finishes
                } else if (textureNeedsUpload) {
                    glRenderer.uploadBitmap(currBitmap)
                    textureNeedsUpload = false
                }

                glRenderer.drawFrame(width, height)
                val ptsNs = (frameIdx * 1_000_000_000L) / VIDEO_FPS
                eglSurfaceHelper.setPresentationTime(ptsNs)
                eglSurfaceHelper.swapBuffers()

                drainVideoEncoder(endOfStream = false)

                if (frameIdx % VIDEO_FPS == 0L || frameIdx == totalFrames - 1L) {
                    onProgress(((frameIdx + 1).toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f))
                }
            }

            drainVideoEncoder(endOfStream = true)
            glRenderer.release()

            // Flush any trailing audio packets after the last video frame
            interleaveAudioUpTo(Long.MAX_VALUE)

            if (!videoTrackConfigured || !wroteVideoSample) {
                throw IllegalStateException("Video karesi kodlanamadı")
            }

            // Release encoder and surface before finalizing MP4 container
            encoderReleased = true
            try {
                encoder.stop()
            } catch (_: Exception) {}
            try {
                encoder.release()
            } catch (_: Exception) {}
            eglSurfaceHelper.release()
            eglSurfaceHelper = null
            try {
                inputSurface.release()
            } catch (_: Exception) {}
            inputSurface = null

            muxer.finish()
        } finally {
            prevBitmap.recycle()
            currBitmap.recycle()
            compositedBitmap.recycle()
            aacReader?.close()
            if (!encoderReleased) {
                try {
                    encoder.stop()
                } catch (_: Exception) {}
                try {
                    encoder.release()
                } catch (_: Exception) {}
            }
            eglSurfaceHelper?.release()
            try {
                inputSurface?.release()
            } catch (_: Exception) {}
            muxer.close()
        }
    }

    private fun findWindowIndex(windows: List<TimedSlideWindow>, timeMs: Long): Int {
        for (i in windows.indices) {
            if (timeMs < windows[i].endMs) return i
        }
        return windows.lastIndex
    }

    internal fun align16(value: Int): Int {
        val rem = value % 16
        return if (rem == 0) value else value + (16 - rem)
    }

    internal class EglInputSurface(surface: Surface) {
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        init {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
                throw IllegalStateException("EGL display başlatılamadı")
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
                throw IllegalStateException("EGL initialize başarısız")
            }

            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                0x3142, 1, // EGL_RECORDABLE_ANDROID
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0) ||
                configs[0] == null
            ) {
                throw IllegalStateException("EGL config seçilemedi")
            }

            val contextAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
            )
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) {
                throw IllegalStateException("EGL context oluşturulamadı")
            }

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, surfaceAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) {
                throw IllegalStateException("EGL window surface oluşturulamadı")
            }
        }

        fun makeCurrent() {
            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                throw IllegalStateException("EGL makeCurrent başarısız")
            }
        }

        fun setPresentationTime(nsecs: Long) {
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, nsecs)
        }

        fun swapBuffers() {
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        }

        fun release() {
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglReleaseThread()
                EGL14.eglTerminate(eglDisplay)
            }
            eglDisplay = EGL14.EGL_NO_DISPLAY
            eglContext = EGL14.EGL_NO_CONTEXT
            eglSurface = EGL14.EGL_NO_SURFACE
        }
    }

    internal class GlQuadTextureRenderer {
        private val vertexData: FloatBuffer
        private val programId: Int
        private val textureId: Int
        private val positionHandle: Int
        private val texCoordHandle: Int
        private val texUniformHandle: Int

        init {
            // (x, y, u, v): top of Android Bitmap is v=0, mapped to GL top y=+1
            val coords = floatArrayOf(
                -1f, -1f, 0f, 1f,
                 1f, -1f, 1f, 1f,
                -1f,  1f, 0f, 0f,
                 1f,  1f, 1f, 0f
            )
            vertexData = ByteBuffer.allocateDirect(coords.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .put(coords)
            vertexData.position(0)

            val vertexShaderSrc = """
                attribute vec4 aPosition;
                attribute vec2 aTexCoord;
                varying vec2 vTexCoord;
                void main() {
                    gl_Position = aPosition;
                    vTexCoord = aTexCoord;
                }
            """.trimIndent()

            val fragmentShaderSrc = """
                precision mediump float;
                varying vec2 vTexCoord;
                uniform sampler2D uTexture;
                void main() {
                    gl_FragColor = texture2D(uTexture, vTexCoord);
                }
            """.trimIndent()

            val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexShaderSrc)
            val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentShaderSrc)
            programId = GLES20.glCreateProgram().also { prog ->
                GLES20.glAttachShader(prog, vShader)
                GLES20.glAttachShader(prog, fShader)
                GLES20.glLinkProgram(prog)
            }
            GLES20.glDeleteShader(vShader)
            GLES20.glDeleteShader(fShader)

            positionHandle = GLES20.glGetAttribLocation(programId, "aPosition")
            texCoordHandle = GLES20.glGetAttribLocation(programId, "aTexCoord")
            texUniformHandle = GLES20.glGetUniformLocation(programId, "uTexture")

            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            textureId = textures[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }

        fun uploadBitmap(bitmap: Bitmap) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        }

        fun drawFrame(width: Int, height: Int) {
            GLES20.glViewport(0, 0, width, height)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            GLES20.glUseProgram(programId)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            GLES20.glUniform1i(texUniformHandle, 0)

            vertexData.position(0)
            GLES20.glEnableVertexAttribArray(positionHandle)
            GLES20.glVertexAttribPointer(positionHandle, 2, GLES20.GL_FLOAT, false, 16, vertexData)

            vertexData.position(2)
            GLES20.glEnableVertexAttribArray(texCoordHandle)
            GLES20.glVertexAttribPointer(texCoordHandle, 2, GLES20.GL_FLOAT, false, 16, vertexData)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            GLES20.glDisableVertexAttribArray(positionHandle)
            GLES20.glDisableVertexAttribArray(texCoordHandle)
        }

        fun release() {
            GLES20.glDeleteTextures(1, intArrayOf(textureId), 0)
            GLES20.glDeleteProgram(programId)
        }

        private fun compileShader(type: Int, src: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
            return shader
        }
    }
}
