package com.example

import com.example.audio.PodcastScriptParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
    }
}
