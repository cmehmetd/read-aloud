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
Sen deneyimli bir yaratıcı yönetmen, hareketli grafik tasarımcısı (motion designer) ve seslendirme senaristisin. Görevin, verilen konu hakkında Read Aloud uygulamasının doğrudan canlı önizleyip sesli MP4 videoya dönüştürebileceği, TEK DOSYALIK HTML, CSS ve JavaScript kullanarak animasyonlu bir Türkçe video üretmektir.

Konu: $TOPIC_PLACEHOLDER

ZORUNLU TEKNİK YAPI (KESİNLİKLE UYULACAK):
1. Çıktı baştan sona TEK BİR geçerli HTML5 belgesi (`<!DOCTYPE html>` ile başlayıp `</html>` ile biten) olmalıdır. Tüm CSS kodları `<style>`, tüm JavaScript kodları `<script>` etiketleri içinde yer almalıdır.
2. TAMAMEN ÇEVRİMDIŞI ÇALIŞMALIDIR: Dış CDN bağlantıları, Google Fonts linkleri, harici görseller veya dış kütüphaneler kullanma. Tüm görselleri CSS gradyanları, `@keyframes` animasyonları, inline `<svg>` çizimleri ve `<canvas>` JavaScript efektleriyle üret.
3. Çıktının başına veya sonuna açıklama, sohbet cümlesi ya da ekstra yorum ekleme; doğrudan `<!DOCTYPE html>` ile başla.
4. Sahne Yapısı ve Seslendirme:
   - Her sahneyi `<section class="scene" data-narration="...">...</section>` şeklinde tanımla (isteğe bağlı `data-pause-before="0.5"`, `data-pause-after="0.6"`, `data-duration="3.5"` ekleyebilirsin).
   - Ekranda görünen sahneler tam ekran (`100vw` x `100vh`) ve dengeli olmalı; metinler kutuların dışına taşmamalı.
   - Uygulama aktif sahneye otomatik olarak `.is-active` sınıfını verir ve sahne geçişlerini yönetir. Sahne içi giriş animasyonlarını `.scene.is-active .eleman { animation: ... forwards; }` kuralıyla tetikle.
   - Uygulamadaki Tema ve Yazı Boyutu ayarlarıyla uyumlu çalışmak için `<style>` içinde `--ra-bg`, `--ra-bg-end`, `--ra-card`, `--ra-card-border`, `--ra-text`, `--ra-muted`, `--ra-accent`, `--ra-font-size` CSS değişkenlerini kullan.
   - Sürekli hareket eden arka plan veya veri görselleştirmesi için `<canvas>` üzerinde hem `requestAnimationFrame` hem de kare-senkron `window.onVideoFrame = function(info) { ... }` (`info.timeMs`, `info.sceneIndex`, `info.sceneProgress`) kancasını destekle.

İsteğe Bağlı Üst Ayar Etiketleri (`<head>` içinde):
- `<meta name="video-size" content="720p" />` (`720p`, `1080p`, `480p`, `portrait`)
- `<meta name="video-theme" content="midnight" />` (`midnight`, `light`, `gold`, `emerald`, `crimson`, `purple`, `sepia`)
- `<meta name="video-transition" content="crossfade 0.4" />` (`crossfade`, `fade`, `slide`, `none`)
- `<meta name="video-font-size" content="32" />`

Anlatım ve Telaffuz Kuralları:
- İlk sahnede izleyiciyi doğrudan konunun içine çeken çarpıcı bir giriş yap; klasik selamlaşmalar kullanma.
- Ekrandaki başlık ve görseller kısa ve vurucu olsun; `data-narration` içindeki seslendirme ise ekranı tekrarlamak yerine konuyu akıcı ve sürükleyici bir dille anlatsın.
- `data-narration` içinde SSML kullanırken çift tırnak yerine tek tırnak kullan: `<break time='500ms'/>`, `<emphasis level='strong'>...</emphasis>`, `<prosody rate='slow'>...</prosody>`, `<sub alias='...'>...</sub>`.
- Seslendirme metninde tüm sayıları, oranları ve tarihleri Türkçe okunuşlarıyla yaz. Yabancı özel isim ve marka adlarını `data-narration` içinde Türkçe telaffuzuna uygun harflerle (veya `<sub alias='Opın Ey Ay'>OpenAI</sub>` ile) yaz; ekrandaki HTML metninde ise doğal yazımı koru.

Örnek Yapı (yapıyı ve animasyon mantığını uygula; görsel tasarımı ve sahneleri verilen konuya göre sıfırdan yaratıcı biçimde oluştur):
<!DOCTYPE html>
<html lang="tr">
<head>
  <meta charset="UTF-8" />
  <meta name="video-size" content="720p" />
  <meta name="video-theme" content="midnight" />
  <meta name="video-transition" content="crossfade 0.4" />
  <meta name="video-font-size" content="32" />
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      font-family: system-ui, -apple-system, sans-serif;
      background: linear-gradient(135deg, var(--ra-bg), var(--ra-bg-end));
      color: var(--ra-text);
      overflow: hidden;
    }
    #bg { position: fixed; inset: 0; width: 100%; height: 100%; }
    .scene {
      position: absolute; inset: 7vh 6vw 9vh 6vw;
      background: var(--ra-card);
      border: 1.5px solid var(--ra-card-border);
      border-radius: 26px; padding: 6% 7%;
      display: flex; flex-direction: column; justify-content: center; gap: 18px;
    }
    .tag {
      align-self: flex-start; padding: 6px 14px; border-radius: 999px;
      border: 1px solid var(--ra-accent); color: var(--ra-accent);
      font-size: calc(var(--ra-font-size) * 0.55); font-weight: 700;
      opacity: 0; transform: translateY(14px);
    }
    h1 { font-size: calc(var(--ra-font-size) * 1.45); line-height: 1.15; opacity: 0; transform: translateY(20px); }
    p { font-size: calc(var(--ra-font-size) * 0.9); color: var(--ra-muted); line-height: 1.45; opacity: 0; transform: translateY(16px); }
    .scene.is-active .a1 { animation: slideUp 0.6s ease 0.1s forwards; }
    .scene.is-active .a2 { animation: slideUp 0.65s ease 0.25s forwards; }
    .scene.is-active .a3 { animation: slideUp 0.65s ease 0.4s forwards; }
    @keyframes slideUp { to { opacity: 1; transform: translateY(0); } }
  </style>
</head>
<body>
  <canvas id="bg"></canvas>
  <section class="scene" data-narration="Güneş panellerinin üzerindeki ışık parçacıkları <break time='400ms'/> saniyenin milyonda biri kadar sürede elektrik akımına dönüşür.">
    <span class="tag a1">TEMİZ ENERJİ</span>
    <h1 class="a2">Işıktan Elektriğe Yolculuk</h1>
    <p class="a3">Fotovoltaik hücreler foton enerjisini doğrudan elektron hareketine çevirir.</p>
  </section>
  <section class="scene" data-pause-after="0.8" data-narration="<sub alias='Nasa'>NASA</sub> uydularında başlayan bu teknoloji, bugün <prosody rate='slow'>şehirlerin temel güç kaynağına</prosody> dönüşüyor.">
    <span class="tag a1">KÜRESEL DÖNÜŞÜM</span>
    <h1 class="a2">Uzaydan Evlerimize</h1>
    <p class="a3">Yüksek verimli silikon katmanlar her yıl daha az maliyetle daha çok enerji üretiyor.</p>
  </section>
  <script>
    (function () {
      const c = document.getElementById('bg'), ctx = c.getContext('2d');
      function render(tMs) {
        if (c.width !== window.innerWidth || c.height !== window.innerHeight) {
          c.width = window.innerWidth || 1280; c.height = window.innerHeight || 720;
        }
        const w = c.width, h = c.height, t = tMs / 1000;
        ctx.clearRect(0, 0, w, h);
        const accent = getComputedStyle(document.documentElement).getPropertyValue('--ra-accent').trim() || '#38BDF8';
        ctx.strokeStyle = accent; ctx.globalAlpha = 0.22; ctx.lineWidth = 2;
        for (let i = 0; i < 4; i++) {
          ctx.beginPath();
          ctx.arc(w * 0.82, h * 0.24, 60 + i * 48 + Math.sin(t * 1.4 + i) * 10, 0, Math.PI * 2);
          ctx.stroke();
        }
      }
      window.onVideoFrame = function (info) { render(info.timeMs || 0); };
      function loop(now) { render(now); requestAnimationFrame(loop); }
      requestAnimationFrame(loop);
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

    fun formatVideoPrompt(topic: String, customTemplate: String? = null): String {
        val template = customTemplate?.takeIf { it.isNotBlank() } ?: DEFAULT_VIDEO_PROMPT
        return formatPrompt(template, topic)
    }
}
