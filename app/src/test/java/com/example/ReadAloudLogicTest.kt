package com.example

import com.example.audio.OfflineAudioExporter
import com.example.audio.PodcastScriptParser
import com.example.audio.PromptTemplates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
}
