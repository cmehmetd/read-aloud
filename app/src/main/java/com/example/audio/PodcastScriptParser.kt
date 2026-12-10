package com.example.audio

import com.example.model.PodcastTurn

object PodcastScriptParser {

    fun buildPodcastPrompt(topic: String): String {
        val cleanTopic = topic.trim()
        return """
Aşağıdaki konu hakkında iki kişilik doğal, akıcı ve bilgilendirici bir podcast diyaloğu yaz.

Konu: "$cleanTopic"

Kurallar:
1. Yalnızca "Sunucu:" ve "Konuk:" konuşmacı etiketlerini kullan.
2. Her konuşma satırı mutlaka "Sunucu: ..." veya "Konuk: ..." şeklinde başlasın.
3. Kalın yazı (**), madde işareti, başlık, sahne yönergesi ([güler], *müzik* vb.) veya giriş/kapanış açıklaması ekleme.
4. Konuşmalar sesli okunmaya uygun, akıcı ve doğal Türkçe cümlelerden oluşsun.
5. Yaklaşık 8-12 karşılıklı konuşma turu olsun.
        """.trimIndent()
    }

    fun parseDialogue(rawText: String): List<PodcastTurn> {
        val lines = rawText
            .replace("\r\n", "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (lines.isEmpty()) return emptyList()

        val turns = mutableListOf<PodcastTurn>()
        var currentIsHost = true
        val currentBuffer = StringBuilder()

        val hostRegex = Regex("""^(?:\*{0,2})(?:sunucu|host|konuşmacı\s*1)(?:\*{0,2})\s*[:\-]\s*(.*)$""", RegexOption.IGNORE_CASE)
        val guestRegex = Regex("""^(?:\*{0,2})(?:konuk|guest|konuşmacı\s*2)(?:\*{0,2})\s*[:\-]\s*(.*)$""", RegexOption.IGNORE_CASE)

        var foundExplicitPrefix = false

        for (line in lines) {
            val cleanLine = line.replace("**", "").trim()
            val hostMatch = hostRegex.matchEntire(cleanLine)
            val guestMatch = guestRegex.matchEntire(cleanLine)

            when {
                hostMatch != null -> {
                    foundExplicitPrefix = true
                    if (currentBuffer.isNotEmpty()) {
                        turns.add(PodcastTurn(currentIsHost, currentBuffer.toString().trim()))
                        currentBuffer.clear()
                    }
                    currentIsHost = true
                    val spoken = hostMatch.groupValues[1].trim()
                    if (spoken.isNotEmpty()) currentBuffer.append(spoken)
                }

                guestMatch != null -> {
                    foundExplicitPrefix = true
                    if (currentBuffer.isNotEmpty()) {
                        turns.add(PodcastTurn(currentIsHost, currentBuffer.toString().trim()))
                        currentBuffer.clear()
                    }
                    currentIsHost = false
                    val spoken = guestMatch.groupValues[1].trim()
                    if (spoken.isNotEmpty()) currentBuffer.append(spoken)
                }

                else -> {
                    if (!foundExplicitPrefix) {
                        // No explicit speaker tags yet; if user pasted plain paragraphs, alternate speakers
                        turns.add(PodcastTurn(currentIsHost, cleanLine))
                        currentIsHost = !currentIsHost
                    } else {
                        if (currentBuffer.isNotEmpty()) currentBuffer.append(' ')
                        currentBuffer.append(cleanLine)
                    }
                }
            }
        }

        if (currentBuffer.isNotEmpty()) {
            turns.add(PodcastTurn(currentIsHost, currentBuffer.toString().trim()))
        }

        return turns.filter { it.text.isNotBlank() }
    }
}
