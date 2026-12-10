package com.example.audio

import com.example.model.PodcastTurn

object PodcastScriptParser {

    fun buildPodcastPrompt(topic: String): String {
        val cleanTopic = topic.trim()
        return """
Sen deneyimli bir podcast yapımcısı ve senaryo yazarısın. Aşağıdaki konu hakkında, sesli okuma (Text-to-Speech) motoru tarafından doğal bir şekilde seslendirilecek iki kişilik sürükleyici bir podcast diyaloğu yaz.

Konu: "$cleanTopic"

Roller:
- Sunucu: Meraklı, dinleyicinin aklındaki soruları soran, konuyu akıcı biçimde yönlendiren ve kısa özetler yapan moderatör.
- Konuk: Konuyu derinlemesine bilen; karmaşık kavramları günlük hayattan somut örnekler, benzetmeler ve net açıklamalarla anlatan uzman.

İçerik ve Akış:
1. Sunucu konuyu dikkat çekici bir giriş cümlesiyle açsın ve konuğu kısa bir selamla karşılasın.
2. Diyalog, yüzeysel kalmadan konunun temel mantığını, az bilinen yönlerini, yaygın yanlış anlaşılmaları ve günlük hayattaki etkilerini ele alan 10 ile 14 konuşma turundan oluşsun.
3. Konuşmacılar birbirlerinin söylediklerine doğal tepkiler versin ("Çok yerinde bir tespit", "Peki burada şöyle bir soru akla geliyor" gibi) ve sohbet havasını korusun.
4. Son turda konuk akılda kalıcı ana fikri özetlesin, sunucu kısa ve sıcak bir kapanış yapsın.

Kesin Biçimlendirme Kuralları (Seslendirme Uyumluluğu İçin Çok Önemli):
- Her konuşma satırı YALNIZCA "Sunucu: " veya "Konuk: " etiketiyle başlasın.
- Kalın yazı (**), italik (*), başlık (#), madde işareti (-), numaralı liste, emoji veya parantez içi sahne yönergesi ([güler], (duraklar), *müzik*) KESİNLİKLE kullanma.
- Giriş açıklaması, başlık veya kapanış notu yazma; doğrudan ilk "Sunucu:" satırıyla başla.
- Kısaltmaları ve sembolleri sesli okunuşuyla yaz (örneğin "%25" yerine "yüzde yirmi beş", "vb." yerine "ve benzeri", "2026'da" yerine okunaklı biçimde).
- Cümleleri nefes almayı kolaylaştıracak şekilde nokta ve virgüllerle doğal ritimde kur.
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
