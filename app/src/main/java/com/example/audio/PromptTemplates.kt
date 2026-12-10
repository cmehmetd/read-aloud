package com.example.audio

object PromptTemplates {

    const val TOPIC_PLACEHOLDER = "{KONU}"

    val DEFAULT_TEXT_PROMPT: String = """
Sen deneyimli bir seslendirme yazarı ve anlatıcısın. Görevin, verilen konu hakkında tek bir konuşmacının metin-okuma motoruyla akıcı ve doğal biçimde seslendireceği etkileyici bir Türkçe anlatım metni yazmaktır.

Konu: $TOPIC_PLACEHOLDER

Anlatım İlkeleri:
1. Metne doğrudan konunun içine çeken güçlü bir düşünce veya gözlemle başla; klasik giriş selamlaşmaları veya yapay sunuş cümleleri kurma.
2. Yüzeysel özetler yerine konunun özünü, az fark edilen ayrıntılarını ve günlük yaşamdaki somut karşılıklarını akıcı bir düşünce zinciriyle işle.
3. Tekdüze ansiklopedi dili yerine, karşısındaki dinleyiciye doğrudan hitap eden sıcak, net ve sürükleyici bir konuşma üslubu kullan.
4. Son bölümde konuyu akılda kalıcı bir fikirle toparla; klişe kapanış kalıplarından kaçın.

Kesin Biçim ve Telaffuz Kuralları:
- Yalnızca düz konuşma metni yaz; başlık, açıklama, kaynak notu, konuşmacı etiketi, kalın yazı, italik, madde işareti, numaralı liste, emoji veya sahne yönergesi ekleme.
- Tüm sayıları, tarihleri, oranları, sembolleri ve kısaltmaları doğrudan Türkçe konuşma dilindeki tam okunuşlarıyla yaz.
- Metinde geçen İngilizce veya yabancı kökenli tüm özel isimleri, kişi adlarını, marka ve model adlarını, kısaltmaları ve teknik terimleri özgün yabancı yazımıyla bırakma; Türkçe telaffuzuna en uygun okunuşuyla yaz.
- Cümleleri seslendirme motorunun nefes duraklarını doğal yakalayacağı uzunlukta, nokta ve virgül dengesine dikkat ederek kur.
    """.trimIndent()

    val DEFAULT_PODCAST_PROMPT: String = """
İki yakın arkadaş ya da aynı masada karşılıklı oturan iki meraklı insan, mikrofonlar açıkken aralarında geçen gerçek, samimi ve doğaçlama havasında bir Türkçe sohbet metni yazacaksın. Bu bir sunucu ile konuğun soru-cevap yaptığı resmi bir radyo programı değil; karşı karşıya konuşan iki gerçek insanın canlı diyaloğudur.

Konu: $TOPIC_PLACEHOLDER

Konuşmacı Dinamiği:
- Sunucu ve Konuk unvanları yalnızca sesleri ayırmak için etiket olarak kullanılır; konuşma biçimleri birbirine denk, rahat ve günlük hayattan olmalıdır.
- Biri bir fikir ortaya attığında diğeri her zaman onaylamasın; bazen şaşırsın, bazen hafifçe itiraz etsin, bazen karşı argüman sunsun, bazen konuyu başka bir açıdan yakalasın ya da kısa bir soruyla sözünü bölüp netleştirme istesin.
- Konuşma turlarının uzunlukları doğal olarak değişsin: zaman zaman tek cümlelik hızlı tepkiler ve kısa atışmalar, zaman zaman birkaç cümlelik akıcı açıklamalar yer alsın.
- İlk satır, sanki sohbet çoktan başlamış gibi doğrudan konunun ortasından girsin.
- Klasik radyo açılışları, dinleyiciye seslenen anonslar, yapay övgü kalıpları, ders verir gibi sıralı başlık anlatımları ve klişe veda cümleleri kesinlikle olmasın; sohbet doğal bir son fikirle kapansın.

Kesin Biçim ve Telaffuz Kuralları:
- Çıktıda başlık, giriş açıklaması, kapanış notu veya ek yorum bulunmasın; doğrudan ilk konuşma satırıyla başla.
- Her satır yalnızca "Sunucu: " veya "Konuk: " etiketiyle başlasın.
- Kalın yazı, italik, başlık işareti, madde işareti, numaralı liste, emoji veya parantez içi sahne yönergesi kullanma.
- Tüm sayıları, oranları, tarihleri, sembolleri ve kısaltmaları kısaltılmış halleriyle değil, doğrudan Türkçe konuşma dilindeki tam okunuşlarıyla yaz.
- Metinde geçen İngilizce veya yabancı kökenli tüm özel isimleri, kişi adlarını, marka ve model adlarını, kısaltmaları ve teknik terimleri özgün yabancı yazımıyla bırakma; Türkçe okunduğu gibi telaffuzuna uygun harflerle yaz.
- Cümleleri nefes duraklarının doğal akacağı ritimde, nokta ve virgülleri yerinde kullanarak kur.
    """.trimIndent()

    fun formatPrompt(template: String, topic: String): String {
        val cleanTopic = topic.trim()
        val base = template.trim()
        return if (base.contains(TOPIC_PLACEHOLDER)) {
            base.replace(TOPIC_PLACEHOLDER, cleanTopic)
        } else {
            "$base\n\nKonu: $cleanTopic"
        }
    }

    fun formatTextPrompt(topic: String, customTemplate: String? = null): String {
        val template = customTemplate?.takeIf { it.isNotBlank() } ?: DEFAULT_TEXT_PROMPT
        return formatPrompt(template, topic)
    }

    fun formatPodcastPrompt(topic: String, customTemplate: String? = null): String {
        val template = customTemplate?.takeIf { it.isNotBlank() } ?: DEFAULT_PODCAST_PROMPT
        return formatPrompt(template, topic)
    }
}
