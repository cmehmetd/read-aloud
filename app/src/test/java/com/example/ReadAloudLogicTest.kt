package com.example

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.audio.Mp4BoxMuxer
import com.example.audio.OfflineAudioExporter
import com.example.audio.PodcastScriptParser
import com.example.audio.PromptTemplates
import com.example.audio.SsmlParser
import com.example.audio.SsmlSegment
import com.example.ui.components.applySsmlInsertion
import com.example.video.HtmlSceneTiming
import com.example.video.HtmlVideoParser
import com.example.video.MarkdownVideoParser
import com.example.video.MarkdownVisualLine
import com.example.video.VideoResolution
import com.example.video.VideoStyleDefaults
import com.example.video.VideoTheme
import com.example.video.VideoTransitionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ReadAloudLogicTest {

    @Test
    fun parseDialogue_parsesHostAndGuestTurns() {
        val raw = """
            **Sunucu:** Merhaba, bugün yapay zekayı konuşuyoruz.
            Konuk: Hoş bulduk! Harika bir konu.
            Sunucu: İlk soruyla başlayalım.
            Bu süreç nasıl işliyor?
        """.trimIndent()

        val turns = PodcastScriptParser.parseDialogue(raw)
        assertEquals(3, turns.size)
        assertTrue(turns[0].isHost)
        assertEquals("Merhaba, bugün yapay zekayı konuşuyoruz.", turns[0].text)
        assertFalse(turns[1].isHost)
        assertEquals("Hoş bulduk! Harika bir konu.", turns[1].text)
        assertTrue(turns[2].isHost)
        assertEquals("İlk soruyla başlayalım. Bu süreç nasıl işliyor?", turns[2].text)
    }

    @Test
    fun buildPodcastPrompt_containsTopicAndSpeakerRules() {
        val prompt = PodcastScriptParser.buildPodcastPrompt("Kuantum Bilgisayarlar")
        assertTrue(prompt.contains("Kuantum Bilgisayarlar"))
        assertTrue(prompt.contains("Sunucu:"))
        assertTrue(prompt.contains("Konuk:"))
        assertTrue(prompt.contains("İngilizce"))
        assertTrue(prompt.contains("telaffuzuna"))
        assertTrue(prompt.contains("karşı karşıya") || prompt.contains("karşılıklı"))
        assertFalse(prompt.contains("örneğin"))
        assertFalse(prompt.contains(PromptTemplates.TOPIC_PLACEHOLDER))
    }

    @Test
    fun promptTemplates_supportsTextPromptAndCustomOverrides() {
        val textPrompt = PromptTemplates.formatTextPrompt("Yapay Zeka Etiği")
        assertTrue(textPrompt.contains("Yapay Zeka Etiği"))
        assertTrue(textPrompt.contains("telaffuzuna"))
        assertFalse(textPrompt.contains(PromptTemplates.TOPIC_PLACEHOLDER))

        val customWithPlaceholder = PromptTemplates.formatPodcastPrompt(
            topic = "Uzay Madenciliği",
            customTemplate = "Özel şablon {KONU} hakkında yaz."
        )
        assertEquals("Özel şablon Uzay Madenciliği hakkında yaz.", customWithPlaceholder)

        val customWithoutPlaceholder = PromptTemplates.formatTextPrompt(
            topic = "Derin Denizler",
            customTemplate = "Kısa anlatım yaz."
        )
        assertTrue(customWithoutPlaceholder.contains("Kısa anlatım yaz."))
        assertTrue(customWithoutPlaceholder.contains("Konu: Derin Denizler"))
    }

    @Test
    fun wavRoundTripAndCombine_preservesAudioSamples() {
        val tempFile = File.createTempFile("readaloud_test_", ".wav")
        try {
            val samples = shortArrayOf(1200, -1200, 3400, -3400, 500, -500)
            OfflineAudioExporter.writeWavFile(
                file = tempFile,
                samples = samples,
                sampleRate = 22050,
                numChannels = 1
            )

            val parsed = OfflineAudioExporter.readWavFile(tempFile)
            assertEquals(22050, parsed.sampleRate)
            assertEquals(1, parsed.numChannels)
            assertEquals(samples.toList(), parsed.pcmSamples.toList())

            val combined = OfflineAudioExporter.combinePcmSegments(
                segments = listOf(parsed, parsed),
                targetSampleRate = 22050,
                targetChannels = 1,
                pauseMs = 10
            )
            assertTrue(combined.size > samples.size * 2)
            assertTrue(OfflineAudioExporter.hasAudibleSamples(combined))
            assertFalse(OfflineAudioExporter.hasAudibleSamples(ShortArray(100)))

            val quiet = shortArrayOf(1000, -1000)
            val normalized = OfflineAudioExporter.normalizeQuietAudio(quiet)
            assertTrue(normalized[0] > quiet[0])
            val stereo = OfflineAudioExporter.convertChannels(normalized, 1, 2)
            assertEquals(4, stereo.size)
            assertEquals(stereo[0], stereo[1])
            val wrapped = OfflineAudioExporter.wrapWithLeadTrailSilence(stereo, 44100, 2, 100, 50)
            assertTrue(wrapped.size > stereo.size)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun streamSegmentsToWavFile_handlesManySegmentsWithMixedRatesAndExactHeader() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "readaloud_stream_test_${System.nanoTime()}").apply {
            mkdirs()
        }
        val segmentFiles = mutableListOf<File>()
        val outputWav = File(tempDir, "merged_stream.wav")

        try {
            val monoWave = ShortArray(2205) { i -> ((i % 40) * 120).toShort() }
            val stereoWave = ShortArray(4800) { i -> ((i % 50) * 100).toShort() }

            for (idx in 0 until 75) {
                val segFile = File(tempDir, "seg_$idx.wav")
                if (idx % 2 == 0) {
                    OfflineAudioExporter.writeWavFile(
                        file = segFile,
                        samples = monoWave,
                        sampleRate = 22050,
                        numChannels = 1
                    )
                } else {
                    OfflineAudioExporter.writeWavFile(
                        file = segFile,
                        samples = stereoWave,
                        sampleRate = 24000,
                        numChannels = 2
                    )
                }
                segmentFiles.add(segFile)
            }

            kotlinx.coroutines.runBlocking {
                OfflineAudioExporter.streamSegmentsToWavFile(
                    segmentFiles = segmentFiles,
                    outputFile = outputWav,
                    insertPauseBetweenSegments = true
                )
            }

            assertTrue(outputWav.exists())
            assertTrue(outputWav.length() > 44L)

            val streamInfo = OfflineAudioExporter.readWavStreamInfo(outputWav)
            assertEquals(22050, streamInfo.sampleRate)
            assertEquals(2, streamInfo.numChannels)
            assertEquals(16, streamInfo.bitsPerSample)
            assertEquals(outputWav.length() - 44L, streamInfo.dataSizeBytes)

            val parsedOutput = OfflineAudioExporter.readWavFile(outputWav)
            assertTrue(OfflineAudioExporter.hasAudibleSamples(parsedOutput.pcmSamples))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun ssmlParser_parsesBreaksProsodySubSayAsAndVoice() {
        val ssml = """
            <speak>
                <p>Merhaba <sub alias="yapay zeka">AI</sub> dünyası!</p>
                <break time="1.5s"/>
                <prosody rate="slow" pitch="+10%">Yavaş ve net okuma.</prosody>
                <break strength="weak"/>
                <voice name="tr-tr-x-mfm-local"><say-as interpret-as="characters">TTS</say-as></voice>
            </speak>
        """.trimIndent()

        assertTrue(SsmlParser.containsSsml(ssml))
        assertFalse(SsmlParser.containsSsml("Düz bir metin örneği."))

        val segments = SsmlParser.parse(ssml)
        val speeches = segments.filterIsInstance<SsmlSegment.Speech>()
        val pauses = segments.filterIsInstance<SsmlSegment.Pause>()

        assertTrue(speeches.any { it.text.contains("Merhaba yapay zeka dünyası!") })
        assertTrue(speeches.any { it.text == "Yavaş ve net okuma." && it.rateMultiplier < 1.0f && it.pitchMultiplier > 1.0f })
        assertTrue(speeches.any { it.text == "T T S" && it.voiceName == "tr-tr-x-mfm-local" })
        // <p> end (420ms) + <break time="1.5s"/> (1500ms) = 1920ms merged pause, plus 300ms weak break
        assertTrue(pauses.any { it.durationMs == 1920L })
        assertTrue(pauses.any { it.durationMs == 300L })
    }

    @Test
    fun applySsmlInsertion_insertsAtCursorAndWrapsSelectionCleanly() {
        val atCursor = applySsmlInsertion(
            current = TextFieldValue(text = "Merhaba dünya", selection = TextRange(7))
        ) { """<break time="1s"/>""" }
        assertEquals("""Merhaba <break time="1s"/> dünya""", atCursor.text)

        val wrapped = applySsmlInsertion(
            current = TextFieldValue(text = "Merhaba dünya", selection = TextRange(8, 13))
        ) { selected -> "<emphasis level=\"strong\">${selected.orEmpty()}</emphasis>" }
        assertEquals("""Merhaba <emphasis level="strong">dünya</emphasis>""", wrapped.text)
    }

    @Test
    fun markdownVideoParser_parsesNarakeetStyleScriptAccurately() {
        val narakeetSample = """
            ---
            background: ukulele-1 0.5 fade-in fade-out
            voice: rodney
            size: 720p
            transition: crossfade 0.1
            ---

            Welcome to Narakeet!

            (pause: 1)

            ```
            Welcome to Narakeet!
            ```

            ---

            (font-size: 30)

            ```
            Create narrated videos quickly!
            ```

            Upload your images, audio or video files, and Narakeet will turn them into a video.

            ---

            ```md
            # It's great for

            * screencasts
            * tutorials
            * demos
            * announcements
            ```

            Narakeet automates all the dull video editing tasks,
            so you can focus on the content.

            ---

            (pause: 3)

            ```md
            # www.narakeet.com
            ```
        """.trimIndent()

        val parsed = MarkdownVideoParser.parse(narakeetSample)
        assertEquals(VideoResolution.HD_720P, parsed.resolution)
        assertEquals("rodney", parsed.defaultVoice)
        assertEquals(VideoTransitionType.CROSSFADE, parsed.transitionType)
        assertEquals(0.1f, parsed.transitionDurationSec, 0.001f)
        assertEquals(4, parsed.slides.size)

        val slide0 = parsed.slides[0]
        assertEquals(1000L, slide0.pauseAfterMs)
        assertEquals(listOf(MarkdownVisualLine.Paragraph("Welcome to Narakeet!")), slide0.visualLines)
        assertTrue(slide0.spokenSegments.filterIsInstance<SsmlSegment.Speech>().first().text.contains("Welcome to Narakeet!"))

        val slide1 = parsed.slides[1]
        assertEquals(30f, slide1.fontSizeSp ?: 0f, 0.01f)
        assertEquals(listOf(MarkdownVisualLine.Paragraph("Create narrated videos quickly!")), slide1.visualLines)

        val slide2 = parsed.slides[2]
        assertEquals(5, slide2.visualLines.size)
        assertTrue(slide2.visualLines[0] is MarkdownVisualLine.Heading)
        assertEquals(4, slide2.visualLines.drop(1).count { it is MarkdownVisualLine.Bullet })

        val slide3 = parsed.slides[3]
        assertEquals(3000L, slide3.pauseBeforeMs)
        assertTrue(slide3.spokenSegments.none { it is SsmlSegment.Speech })
        assertEquals(listOf(MarkdownVisualLine.Heading(1, "www.narakeet.com")), slide3.visualLines)
    }

    @Test
    fun formatVideoPrompt_enforcesSingleFileHtmlCssJsAndSsml() {
        val prompt = PromptTemplates.formatVideoPrompt("Güneş Enerjisi")
        assertTrue(prompt.contains("Güneş Enerjisi"))
        assertTrue(prompt.contains("PowerPoint"))
        assertTrue(prompt.contains("<!DOCTYPE html>"))
        assertTrue(prompt.contains("<style>"))
        assertTrue(prompt.contains("<script>"))
        assertTrue(prompt.contains("data-narration"))
        assertTrue(prompt.contains("onVideoFrame"))
        assertTrue(prompt.contains("--ra-accent"))
        assertTrue(prompt.contains("SSML"))
        assertTrue(prompt.contains("okunuşuyla"))
        assertFalse(prompt.contains(PromptTemplates.TOPIC_PLACEHOLDER))

        val promptWithScenes = PromptTemplates.formatVideoPrompt(
            topic = "Güneş Enerjisi",
            sceneCount = 7
        )
        assertTrue(promptWithScenes.contains("Tam olarak 7 adet <section class=\"scene\">"))
        assertFalse(promptWithScenes.contains(PromptTemplates.SCENE_COUNT_PLACEHOLDER))

        val custom = PromptTemplates.formatVideoPrompt(
            topic = "Kuantum",
            customTemplate = "Konu={KONU} için animasyonlu HTML üret.",
            sceneCount = 9
        )
        assertTrue(custom.startsWith("Konu=Kuantum için animasyonlu HTML üret."))
        assertTrue(custom.contains("Tam olarak 9 adet <section class=\"scene\">"))
    }

    @Test
    fun htmlVideoParser_unwrapsCodeFenceAndExtractsScenesAndSsml() {
        val wrappedHtml = """
            ```html
            <!DOCTYPE html>
            <html lang="tr">
            <head>
              <meta name="video-size" content="1080p" />
              <meta name="video-theme" content="emerald" />
              <meta name="video-transition" content="slide 0.6" />
              <meta name="video-font-size" content="36" />
              <style>.scene { color: var(--ra-text); }</style>
            </head>
            <body>
              <section class="scene" id="intro" data-pause-before="0.5" data-narration="Merhaba <break time="400ms"/> dünya!">
                <h1>Giriş</h1>
              </section>
              <section class="scene" data-pause-after="1.2" data-narration="<sub alias='Opın Ey Ay'>OpenAI</sub> ile animasyon &lt;emphasis level='strong'&gt;harika&lt;/emphasis&gt;.">
                <h2>Detay</h2>
              </section>
            </body>
            </html>
            ```
        """.trimIndent()

        val parsed = HtmlVideoParser.parse(wrappedHtml)
        assertEquals(VideoResolution.FULL_HD_1080P, parsed.resolution)
        assertEquals(VideoTheme.EMERALD.id, parsed.themeName)
        assertEquals(VideoTransitionType.SLIDE, parsed.transitionType)
        assertEquals(0.6f, parsed.transitionDurationSec, 0.01f)
        assertEquals(36f, parsed.defaultFontSizeSp, 0.01f)
        assertEquals(2, parsed.scenes.size)

        val scene0 = parsed.scenes[0]
        assertEquals("intro", scene0.id)
        assertEquals(500L, scene0.pauseBeforeMs)
        val speech0 = scene0.spokenSegments.filterIsInstance<SsmlSegment.Speech>().joinToString(" ") { it.text }
        assertTrue(speech0.contains("Merhaba"))
        assertTrue(speech0.contains("dünya!"))
        assertTrue(scene0.spokenSegments.any { it is SsmlSegment.Pause && it.durationMs == 400L })

        val scene1 = parsed.scenes[1]
        assertEquals(1200L, scene1.pauseAfterMs)
        val speech1 = scene1.spokenSegments.filterIsInstance<SsmlSegment.Speech>().joinToString(" ") { it.text }
        assertTrue(speech1.contains("Opın Ey Ay"))
        assertTrue(speech1.contains("harika"))
    }

    @Test
    fun htmlVideoParser_applyStyleToScriptAndBuildRuntimeHtml() {
        val style = VideoStyleDefaults(
            resolution = VideoResolution.PORTRAIT_720,
            transitionType = VideoTransitionType.FADE,
            transitionDurationSec = 0.7f,
            defaultFontSizeSp = 40f,
            theme = VideoTheme.GOLD,
            showCounter = false,
            showProgressBar = true
        )
        val styled = HtmlVideoParser.applyStyleToScript(HtmlVideoParser.SAMPLE_HTML_SCRIPT, style)
        val parsed = HtmlVideoParser.parse(styled)
        assertEquals(VideoResolution.PORTRAIT_720, parsed.resolution)
        assertEquals(VideoTransitionType.FADE, parsed.transitionType)
        assertEquals(0.7f, parsed.transitionDurationSec, 0.01f)
        assertEquals(40f, parsed.defaultFontSizeSp, 0.01f)
        assertEquals(VideoTheme.GOLD.id, parsed.themeName)
        assertFalse(parsed.showCounter)
        assertTrue(parsed.showProgressBar)
        assertEquals(3, parsed.scenes.size)

        val runtime = HtmlVideoParser.buildRuntimeHtml(
            script = parsed,
            sceneTimings = listOf(
                HtmlSceneTiming(0, 0L, 3000L),
                HtmlSceneTiming(1, 3000L, 6000L),
                HtmlSceneTiming(2, 6000L, 9000L)
            ),
            width = parsed.resolution.width,
            height = parsed.resolution.height,
            exportMode = true
        )
        assertTrue(runtime.contains("window.__readAloudSeekTo"))
        assertTrue(runtime.contains("--ra-accent: #F59E0B"))
        assertTrue(runtime.contains("EXPORT_MODE = true"))

        val withExtraViewport = """
            <!DOCTYPE html><html><head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0" />
            </head><body><section class="scene" data-narration="Test"></section></body></html>
        """.trimIndent()
        val parsedLandscape = HtmlVideoParser.parse(withExtraViewport)
        val exportRuntime720 = HtmlVideoParser.buildRuntimeHtml(
            script = parsedLandscape,
            sceneTimings = listOf(HtmlSceneTiming(0, 0L, 3000L)),
            width = 1280,
            height = 720,
            exportMode = true,
            deviceDensity = 2.625f
        )
        assertTrue(exportRuntime720.contains("""<meta name="viewport" content="width=1280, height=720, initial-scale=0.380952"""))
        assertFalse(exportRuntime720.contains("width=device-width"))
        assertTrue(exportRuntime720.contains("-webkit-text-size-adjust: 100%"))
        assertTrue(exportRuntime720.contains("ensureViewportFit()"))

        val exportRuntime480 = HtmlVideoParser.buildRuntimeHtml(
            script = parsedLandscape,
            sceneTimings = listOf(HtmlSceneTiming(0, 0L, 3000L)),
            width = 864,
            height = 480,
            exportMode = true,
            deviceDensity = 2.0f
        )
        assertTrue(exportRuntime480.contains("""content="width=864, height=480, initial-scale=0.500000"""))
        assertTrue(exportRuntime480.contains("var TARGET_WIDTH = 864;"))
        assertTrue(exportRuntime480.contains("var TARGET_HEIGHT = 480;"))

        val exportRuntimePortrait = HtmlVideoParser.buildRuntimeHtml(
            script = parsedLandscape,
            sceneTimings = listOf(HtmlSceneTiming(0, 0L, 3000L)),
            width = 720,
            height = 1280,
            exportMode = true,
            deviceDensity = 3.0f
        )
        assertTrue(exportRuntimePortrait.contains("""content="width=720, height=1280, initial-scale=0.333333"""))
        assertTrue(exportRuntimePortrait.contains("var TARGET_WIDTH = 720;"))
        assertTrue(exportRuntimePortrait.contains("var TARGET_HEIGHT = 1280;"))

        val previewRuntime = HtmlVideoParser.buildRuntimeHtml(
            script = parsedLandscape,
            sceneTimings = listOf(HtmlSceneTiming(0, 0L, 3000L)),
            width = 640,
            height = 360,
            exportMode = false
        )
        assertTrue(previewRuntime.contains("width=640"))
        assertFalse(previewRuntime.contains("width=device-width"))
        assertTrue(previewRuntime.contains("--ra-font-size: 16px"))
    }

    @Test
    fun htmlVideoParser_convertsLegacyMarkdownScriptCleanly() {
        val legacyMd = """
            ---
            size: 720p
            theme: crimson
            ---

            ```md
            # Eski Biçim
            ```

            Bu eski senaryo da HTML motorunda çalışır.
        """.trimIndent()

        val parsed = HtmlVideoParser.parse(legacyMd)
        assertEquals(VideoTheme.CRIMSON.id, parsed.themeName)
        assertEquals(1, parsed.scenes.size)
        assertTrue(parsed.rawHtml.contains("<!DOCTYPE html>"))
        assertTrue(parsed.rawHtml.contains("Eski Biçim"))
    }

    @Test
    fun markdownVideoParser_recoversUnfencedMarkdownAndOuterScriptFence() {
        val wrappedAndUnfencedByAi = """
            ```markdown
            ---
            size: 1080p
            theme: emerald
            transition: slide 0.5
            ---

            # İlk Sahne Başlığı
            * Birinci madde
            * İkinci madde

            Bu sahnenin seslendirme metni yalnızca konuşma cümlesi olmalıdır.

            ---

            ```md
            # İkinci Sahne
            ```

            İkinci sahnenin konuşma metni.
            ```
        """.trimIndent()

        val parsed = MarkdownVideoParser.parse(wrappedAndUnfencedByAi)
        assertEquals(VideoResolution.FULL_HD_1080P, parsed.resolution)
        assertEquals(VideoTheme.EMERALD.id, parsed.themeName)
        assertEquals(VideoTransitionType.SLIDE, parsed.transitionType)
        assertEquals(0.5f, parsed.transitionDurationSec, 0.01f)
        assertEquals(2, parsed.slides.size)

        val slide0 = parsed.slides[0]
        assertTrue(slide0.visualLines[0] is MarkdownVisualLine.Heading)
        assertEquals(2, slide0.visualLines.count { it is MarkdownVisualLine.Bullet })
        val speech0 = slide0.spokenSegments.filterIsInstance<SsmlSegment.Speech>().joinToString(" ") { it.text }
        assertTrue(speech0.contains("seslendirme metni"))
        assertFalse(speech0.contains("Birinci madde"))
    }

    @Test
    fun markdownVideoParser_applyStyleToScriptAndDefaultsSync() {
        val plainBodyOnly = """
            ```md
            # Başlık
            ```

            Kısa anlatım.
        """.trimIndent()

        val style = VideoStyleDefaults(
            resolution = VideoResolution.PORTRAIT_720,
            transitionType = VideoTransitionType.FADE,
            transitionDurationSec = 0.7f,
            defaultFontSizeSp = 38f,
            theme = VideoTheme.GOLD,
            showCounter = false,
            showProgressBar = false
        )

        // Parsing without frontmatter picks up defaults
        val parsedWithDefaults = MarkdownVideoParser.parse(plainBodyOnly, style)
        assertEquals(VideoResolution.PORTRAIT_720, parsedWithDefaults.resolution)
        assertEquals(VideoTransitionType.FADE, parsedWithDefaults.transitionType)
        assertEquals(0.7f, parsedWithDefaults.transitionDurationSec, 0.01f)
        assertEquals(38f, parsedWithDefaults.defaultFontSizeSp, 0.01f)
        assertEquals(VideoTheme.GOLD.id, parsedWithDefaults.themeName)
        assertFalse(parsedWithDefaults.showCounter)
        assertFalse(parsedWithDefaults.showProgressBar)

        // Applying style writes updated frontmatter while keeping slide body intact
        val updatedScript = MarkdownVideoParser.applyStyleToScript(plainBodyOnly, style)
        assertTrue(updatedScript.contains("theme: gold"))
        assertTrue(updatedScript.contains("transition: fade 0.7"))
        assertTrue(updatedScript.contains("size: portrait"))
        assertTrue(updatedScript.contains("counter: false"))
        assertTrue(updatedScript.contains("progress: false"))

        val reparsed = MarkdownVideoParser.parse(updatedScript)
        assertEquals(VideoTheme.GOLD.id, reparsed.themeName)
        assertEquals(VideoTransitionType.FADE, reparsed.transitionType)
        assertEquals(VideoResolution.PORTRAIT_720, reparsed.resolution)
        assertEquals(1, reparsed.slides.size)
        assertEquals(listOf(MarkdownVisualLine.Heading(1, "Başlık")), reparsed.slides[0].visualLines)
    }

    @Test
    fun mp4BoxMuxer_convertsAnnexBAndWritesValidM4aAndMp4Boxes() {
        val annexB = byteArrayOf(
            0, 0, 0, 1, 0x67, 0x42, 0xC0.toByte(), 0x1F, // SPS
            0, 0, 0, 1, 0x68, 0xCE.toByte(), 0x3C, 0x80.toByte(), // PPS
            0, 0, 0, 1, 0x65, 0x88.toByte(), 0x84.toByte(), 0x21 // IDR slice
        )
        val nalus = Mp4BoxMuxer.splitAnnexBNalUnits(annexB)
        assertEquals(3, nalus.size)
        assertEquals(7, nalus[0][0].toInt() and 0x1F)
        assertEquals(8, nalus[1][0].toInt() and 0x1F)
        assertEquals(5, nalus[2][0].toInt() and 0x1F)

        val avcc = Mp4BoxMuxer.annexBToAvcc(annexB)
        // Strips SPS+PPS and keeps 4-byte length + 4-byte IDR slice
        assertEquals(8, avcc.size)
        assertEquals(4, ByteBuffer.wrap(avcc, 0, 4).order(ByteOrder.BIG_ENDIAN).int)

        val m4aFile = File.createTempFile("readaloud_muxer_", ".m4a")
        val mp4File = File.createTempFile("readaloud_muxer_", ".mp4")
        try {
            Mp4BoxMuxer(m4aFile, isAudioOnlyM4a = true).use { muxer ->
                muxer.configureAudioParams(sampleRate = 44100, channelCount = 2, bitrate = 128_000)
                muxer.writeAudioSample(byteArrayOf(0x21, 0x10, 0x05, 0x20), 0L)
                muxer.writeAudioSample(byteArrayOf(0x21, 0x10, 0x05, 0x21), 23_219L)
                muxer.finish()
            }
            val m4aBytes = m4aFile.readBytes()
            val m4aAscii = String(m4aBytes, Charsets.ISO_8859_1)
            assertTrue(m4aAscii.contains("ftypM4A "))
            assertTrue(m4aAscii.contains("mdat"))
            assertTrue(m4aAscii.contains("moov"))
            assertTrue(m4aAscii.contains("mp4a"))
            assertTrue(m4aAscii.contains("esds"))

            Mp4BoxMuxer(mp4File, isAudioOnlyM4a = false).use { muxer ->
                muxer.configureVideoParams(width = 1280, height = 720, fps = 24)
                muxer.configureAudioParams(sampleRate = 44100, channelCount = 2, bitrate = 128_000)
                muxer.writeAudioSample(byteArrayOf(0x21, 0x10, 0x05, 0x20), 0L)
                muxer.writeVideoSample(annexB, 0L, 1 /* KEY_FRAME */)
                muxer.writeVideoSample(byteArrayOf(0, 0, 0, 1, 0x41, 0x9A.toByte(), 0x24), 41_666L, 0)
                muxer.finish()
            }
            val mp4Bytes = mp4File.readBytes()
            val mp4Ascii = String(mp4Bytes, Charsets.ISO_8859_1)
            assertTrue(mp4Ascii.contains("ftypisom"))
            assertTrue(mp4Ascii.contains("mdat"))
            assertTrue(mp4Ascii.contains("moov"))
            assertTrue(mp4Ascii.contains("avc1"))
            assertTrue(mp4Ascii.contains("avcC"))
            assertTrue(mp4Ascii.contains("mp4a"))
            assertTrue(mp4Ascii.contains("stss"))

            // Top-level boxes walk cleanly: ftyp -> mdat -> moov == total file size
            val buf = ByteBuffer.wrap(mp4Bytes).order(ByteOrder.BIG_ENDIAN)
            val ftypSize = buf.getInt(0)
            val mdatSize = buf.getInt(ftypSize)
            val moovSize = buf.getInt(ftypSize + mdatSize)
            assertEquals(mp4Bytes.size, ftypSize + mdatSize + moovSize)
        } finally {
            m4aFile.delete()
            mp4File.delete()
        }
    }
}

