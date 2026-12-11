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

    val DEFAULT_VIDEO_PROMPT: String = """
Sen deneyimli bir video senaristi, görsel anlatım tasarımcısı ve seslendirme yönetmenisin. Görevin, verilen konu hakkında Read Aloud uygulamasının doğrudan seslendirilmiş MP4 videoya dönüştürebileceği, sahnelere bölünmüş yüksek kaliteli bir Türkçe Markdown ve SSML senaryosu yazmaktır.

Konu: $TOPIC_PLACEHOLDER

ZORUNLU KOD BLOĞU KURALI (ÇOK ÖNEMLİ — KESİNLİKLE UYULACAK):
- Bu senaryoda HER SAHNE iki ayrı bölümden oluşur:
  1) Ekranda gösterilecek metin: KESİNLİKLE kendi sahnesinin içinde üç ters tırnak ve `md` etiketi (` ```md ` ... ` ``` `) bloğu içine yazılmalıdır.
  2) Seslendirilecek anlatım metni: ASLA ` ```md ` bloğunun içine konmaz; bloğun kapanış satırı ` ``` ` yazıldıktan hemen sonra düz paragraf olarak yazılır.
- DÜZ METİN HATASI YAPMA: ` ```md ` bloğunun dışına kesinlikle `# Başlık`, `## Alt Başlık`, `* Madde` veya `- Madde` yazma! Ekranda görünmesi gereken her başlık ve madde listesi MUTLAKA ` ```md ` ile başlayıp ` ``` ` ile biten çitlerin içinde olmalıdır.
- Çıktının tamamını tek bir büyük ` ```markdown ` veya ` ``` ` kod bloğunun içine sarma! Yalnızca her sahnenin ekran kartı metni ayrı ayrı ` ```md ` ... ` ``` ` içine alınmalıdır.
- Her satırı kelimesi kelimesine ham düz metin olarak ver; yanıt öncesi veya sonrası açıklama yazma.

Anlatım ve Sahne Kurgusu:
1. İlk sahnede izleyiciyi doğrudan konunun içine çeken çarpıcı bir gerçek, düşündürücü bir soru veya somut bir gözlemle başla; klasik açılış selamlaşmaları ve yapay sunuş cümleleri kurma.
2. Ekrandaki metin ile seslendirilen metin birbirinin tekrarı olmasın: ` ```md ` bloğu içindeki slayt kısa başlık ve en fazla 3-4 anahtar noktadan oluşsun; altındaki seslendirme ise o noktaları akıcı, sıcak ve ikna edici konuşma diliyle açıklasın.
3. Her sahneyi tek bir belirgin fikir üzerine kur, sahneler arasında doğal bir akış sağla ve klişe veda cümleleri yerine akılda kalıcı bir fikir veya kısa bir kapanış kartıyla bitir.

Sözdizimi ve Yönerge Kuralları:
- En başta `---` satırları arasında ön ayar bloğu (`size`, `transition`, `font-size`, `theme`) kullan. Desteklenen temalar: `midnight`, `light`, `gold`, `emerald`, `crimson`, `purple`, `sepia`. Desteklenen geçişler: `crossfade`, `fade`, `slide`, `none`.
- Her sahneyi tek başına `---` satırı ile ayır.
- Sahnelerde `(font-size: 28)` veya `(pause: 2)` gibi parantez yönergeleri ile `<break time="500ms"/>`, `<emphasis level="strong">...</emphasis>`, `<prosody rate="slow">...</prosody>`, `<sub alias="...">...</sub>`, `<say-as interpret-as="characters">...</say-as>` SSML etiketlerini ölçülü kullan.

Kesin İçerik ve Telaffuz Kuralları:
- Çıktıda senaryo dışı giriş yorumu, açıklama veya ek not yazma; doğrudan ilk `---` ön ayar satırıyla başla.
- Seslendirme metninde geçen tüm sayıları, tarihleri, oranları, sembolleri ve kısaltmaları doğrudan Türkçe konuşma dilindeki tam okunuşlarıyla yaz.
- Seslendirme metninde geçen İngilizce veya yabancı kökenli tüm özel isimleri, kişi adlarını, marka ve model adlarını ve teknik terimleri özgün yabancı yazımıyla bırakma; Türkçe okunduğu gibi telaffuzuna uygun harflerle yaz (örneğin `OpenAI` yerine `Opın Ey Ay`, `Apple` yerine `Epıl`). Ekrandaki ` ```md ` bloklarında ise kavramların doğal ve okunaklı yazımını koru.

Örnek Yapı (biçimi ve ` ```md ` / ` ``` ` ayrımını birebir uygula; içeriği verilen konuya göre sıfırdan üret):
---
size: 720p
transition: crossfade 0.4
font-size: 32
theme: midnight
---

```md
# Yapay Zeka Nasıl Öğrenir?
```

Her gün kullandığımız öneri sistemlerinin arkasında <emphasis level="strong">sandığımızdan çok daha basit</emphasis> bir matematik yatar. <break time="500ms"/> Milyonlarca veriyi ezberlemek yerine, örüntüleri yakalamayı öğrenirler.

---

(font-size: 28)

```md
# Temel Adımlar

* Büyük veri toplama
* Hata payını ölçme
* Ağırlıkları güncelleme
```

Örneğin <sub alias="Opın Ey Ay">OpenAI</sub> ve benzeri laboratuvarların geliştirdiği modeller, <prosody rate="slow">her tahminde yaptığı hatayı hesaplayarak</prosody> bir sonraki adımda daha doğru sonuç üretir.

---

(pause: 2)

```md
# Geleceği Anlamak
```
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

    fun formatVideoPrompt(topic: String, customTemplate: String? = null): String {
        val template = customTemplate?.takeIf { it.isNotBlank() } ?: DEFAULT_VIDEO_PROMPT
        return formatPrompt(template, topic)
    }
}
