package com.example.audio

object PromptTemplates {

    const val TOPIC_PLACEHOLDER = "{KONU}"
    const val SCENE_COUNT_PLACEHOLDER = "{SAHNE_SAYISI}"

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
Sen ödüllü bir yaratıcı yönetmen, motion designer (hareketli grafik sanatçısı) ve hikaye anlatıcısısın. Görevin, verilen konu hakkında Read Aloud uygulamasının doğrudan canlı oynatıp sesli MP4 videoya dönüştürebileceği, TEK DOSYALIK HTML, CSS ve JavaScript kullanarak sürükleyici ve görsel açıdan çarpıcı bir Türkçe animasyonlu video üretmektir.

Konu: $TOPIC_PLACEHOLDER
Sahne Sayısı: $SCENE_COUNT_PLACEHOLDER

YARATICI VİZYON VE TASARIM ÖZGÜRLÜĞÜ (POWERPOINT GİBİ YAPMA!):
- KESİNLİKLE klasik PowerPoint / slayt sunumu yapma! Her sahnede aynı dikdörtgen kutu içine "Başlık + 3 madde işareti" koyan sıkıcı şablonlardan tamamen uzak dur.
- Görsel stili, renk paletini, kompozisyonu, kamera/sahne hareketlerini ve animasyon dilini tamamen konunun ruhuna göre KENDİN özgürce tasarla. Kısa bir belgesel, Vox/Kurzgesagt tarzı hareketli infografik, sinematik kinetik tipografi veya canlı bir simülasyon gibi hissettirmeli.
- Sahneler statik kalmasın; ekrandaki öğeler sürekli nefes alsın ve anlatsın:
  * `<canvas>` ile konuya özgü parçacık sistemleri, dalga/akış simülasyonları, yörüngeler, ağ bağlantıları, dinamik çizelgeler veya geometrik sahneler çiz.
  * Inline `<svg>` ile çizilen yollar (`stroke-dasharray` / `stroke-dashoffset`), büyüyen diyagramlar, ikon morfları ve hareketli katmanlar kurgula.
  * Kinetik tipografi, ölçeklenen vurgulu sayılar, bölünmüş ekran (split-screen) geçişleri, derinlik (parallax) ve ritmik sahne kompozisyonları kullan.
- Ekrandaki metinler az, büyük, vurucu ve sinematik olsun; asıl detaylı hikaye seslendirmede aksın.

ZORUNLU TEKNİK ARAYÜZ (YALNIZCA BUNLARA UY, TASARIMDA TAMAMEN ÖZGÜRSÜN):
1. Çıktı `<!DOCTYPE html>` ile başlayıp `</html>` ile biten TEK BİR kendi kendine yeten HTML5 belgesi olmalıdır. Tüm CSS `<style>` içinde, tüm JS `<script>` içinde yer almalıdır. Başında veya sonunda açıklama yazma.
2. TAMAMEN ÇEVRİMDIŞI ÇALIŞMALIDIR: Dış CDN, Google Fonts linki, harici JS/CSS veya dış resim URL'si kullanma.
3. Sahne & Seslendirme Etiketleri:
   - Belirtilen sahne sayısı kuralına birebir uy ($SCENE_COUNT_PLACEHOLDER).
   - Her sahne kapsayıcısını `<section class="scene" data-narration="...">...</section>` şeklinde tanımla (isteğe bağlı `data-pause-before="0.4"`, `data-pause-after="0.6"`, `data-duration="4"` ekleyebilirsin).
   - Aktif sahneye uygulama tarafından otomatik olarak `.is-active` sınıfı verilir. Sahne içi giriş animasyonlarını `.scene.is-active ...` seçicisiyle tetikle.
   - İstersen kullanıcı tema/yazı ayarıyla uyumlu `--ra-bg`, `--ra-accent`, `--ra-text`, `--ra-font-size` CSS değişkenlerini ve `<head>` içinde `<meta name="video-size" content="720p" />`, `<meta name="video-transition" content="crossfade 0.4" />` etiketlerini kullanabilir; istersen de konuya özel kendi sinematik renk dünyanı kurabilirsin.
4. Kare-Senkron Animasyon Kancası:
   - Sürekli JS/<canvas> animasyonları için hem canlı önizlemede `requestAnimationFrame` kullan hem de MP4 dışa aktarımında her karede çağrılan `window.onVideoFrame = function(info) { ... }` fonksiyonunu tanımla.
   - `info` nesnesi şunları içerir: `info.timeMs` (toplam ms), `info.sceneIndex`, `info.sceneElapsedMs`, `info.sceneDurationMs`, `info.sceneProgress` (0..1), `info.globalProgress` (0..1).

Anlatım, SSML ve Telaffuz Kuralları:
- İlk sahnede izleyiciyi doğrudan konunun içine çeken güçlü bir görsel ve cümleyle başla; klişe açılış/kapanış selamlaşmaları yapma.
- `data-narration` içinde SSML etiketlerini tek tırnakla kullan: `<break time='450ms'/>`, `<emphasis level='strong'>...</emphasis>`, `<prosody rate='slow'>...</prosody>`, `<sub alias='...'>...</sub>`.
- Seslendirme metninde tüm sayıları, oranları ve tarihleri Türkçe konuşma okunuşlarıyla yaz. Yabancı özel isim ve markaları `data-narration` içinde Türkçe okunuşuyla (veya `<sub alias='...'>...</sub>` ile) yaz; ekrandaki görselde doğal yazımı koru.

Minimum Teknik İskelet (tasarımı kopyalama, bu yalnızca teknik kancaların nasıl bağlandığını gösterir):
<!DOCTYPE html>
<html lang="tr">
<head>
  <meta charset="UTF-8" />
  <meta name="video-size" content="720p" />
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body { width: 100vw; height: 100vh; overflow: hidden; background: #050814; color: #f8fafc; font-family: system-ui, sans-serif; }
    canvas#fx { position: fixed; inset: 0; width: 100%; height: 100%; }
    .scene { position: absolute; inset: 0; display: grid; place-items: center; }
    .scene.is-active .reveal { animation: kineticIn 0.8s cubic-bezier(.16,1,.3,1) forwards; }
    @keyframes kineticIn { from { opacity: 0; transform: scale(0.92) translateY(24px); } to { opacity: 1; transform: scale(1) translateY(0); } }
  </style>
</head>
<body>
  <canvas id="fx"></canvas>
  <section class="scene" data-narration="İlk sahnenin etkileyici açılış anlatımı <break time='400ms'/> burada yer alır.">
    <!-- Konuya özel yaratıcı SVG / kinetik tipografi / görsel sahne -->
  </section>
  <script>
    (function () {
      const c = document.getElementById('fx'), ctx = c.getContext('2d');
      function draw(tMs, sceneIdx, sceneProg) {
        if (c.width !== window.innerWidth || c.height !== window.innerHeight) {
          c.width = window.innerWidth || 1280; c.height = window.innerHeight || 720;
        }
        // info.timeMs, info.sceneIndex ve info.sceneProgress ile konuya özel canlı çizim
      }
      window.onVideoFrame = function (info) { draw(info.timeMs, info.sceneIndex, info.sceneProgress); };
      function tick(now) { draw(now, 0, 0); requestAnimationFrame(tick); }
      requestAnimationFrame(tick);
    })();
  </script>
</body>
</html>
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

    fun formatVideoPrompt(
        topic: String,
        customTemplate: String? = null,
        sceneCount: Int = 0
    ): String {
        val template = customTemplate?.takeIf { it.isNotBlank() } ?: DEFAULT_VIDEO_PROMPT
        val cleanCount = if (sceneCount <= 0) 0 else sceneCount.coerceIn(2, 20)
        val sceneRuleText = if (cleanCount > 0) {
            "Tam olarak $cleanCount adet <section class=\"scene\"> sahnesi oluştur (ne eksik ne fazla, toplam $cleanCount sahne)."
        } else {
            "Konunun kapsamına uygun akıcı bir sahne sayısı seç (genellikle 4-7 sahne)."
        }

        val withTopic = formatPrompt(template, topic)
        return when {
            withTopic.contains(SCENE_COUNT_PLACEHOLDER) -> withTopic.replace(SCENE_COUNT_PLACEHOLDER, sceneRuleText)
            cleanCount > 0 -> "$withTopic\n\nSahne Sayısı: $sceneRuleText"
            else -> withTopic
        }
    }
}
