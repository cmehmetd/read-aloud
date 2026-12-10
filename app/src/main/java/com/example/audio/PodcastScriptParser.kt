package com.example.audio

import com.example.model.PodcastTurn

object PodcastScriptParser {

    fun buildPodcastPrompt(topic: String): String {
        val cleanTopic = topic.trim()
        return """
Sen deneyimli bir podcast yapımcısı ve seslendirme senaristisin. Görevin, aşağıda verilen konu hakkında metin-okuma motoru tarafından tek seferde ve doğal biçimde seslendirilecek iki kişilik Türkçe bir podcast diyaloğu üretmektir.

Konu: $cleanTopic

Roller:
- Sunucu: Konuyu merakla açan, dinleyicinin aklındaki kritik soruları yönelten, akışı diri tutan ve kısa özetlerle geçiş yapan moderatör.
- Konuk: Konuyu derinlemesine bilen, karmaşık noktaları günlük yaşamdan somut bağlantılarla sade ve anlaşılır kılan uzman.

Akış ve İçerik İlkeleri:
1. İlk konuşma doğrudan dikkat çekici bir girişle başlasın ve konuyu net biçimde çerçevelesin.
2. Diyalog yüzeysel kalmasın; konunun temel mantığını, az bilinen boyutlarını, yaygın yanılgıları ve pratik yansımalarını işleyen 10 ile 14 konuşma turundan oluşsun.
3. Konuşmacılar birbirlerinin ifadelerine doğal tepkiler vererek karşılıklı sohbet ritmini korusun.
4. Son iki turda konuk ana çıkarımı netleştirsin, sunucu akıcı bir kapanışla yayını bitirsin.

Kesin Biçim ve Telaffuz Kuralları:
- Çıktıda başlık, giriş açıklaması, kapanış notu veya ek yorum bulunmasın; doğrudan ilk konuşma satırıyla başla.
- Her konuşma turu yalnızca "Sunucu: " veya "Konuk: " ön ekiyle başlasın.
- Kalın yazı, italik, başlık işareti, madde işareti, numaralı liste, emoji veya parantez içi sahne yönergesi kullanma.
- Tüm sayıları, oranları, tarihleri, sembolleri ve kısaltmaları kısaltılmış halleriyle değil, doğrudan Türkçe konuşma dilindeki tam okunuşlarıyla yaz.
- Metinde geçen İngilizce veya yabancı kökenli tüm özel isimleri, kişi adlarını, marka ve model adlarını, kısaltmaları ve teknik terimleri özgün yabancı yazımıyla bırakma; Türkçe okunduğu gibi telaffuzuna uygun harflerle yaz.
- Tüm cümleleri seslendirme motorunun nefes duraklarını doğru yakalayacağı doğal uzunlukta ve nokta ile virgül dengesine dikkat ederek kur.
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
