package com.example.video

import com.example.audio.SsmlParser
import com.example.audio.SsmlSegment
import java.util.Locale

data class HtmlScene(
    val index: Int,
    val id: String,
    val spokenSegments: List<SsmlSegment>,
    val pauseBeforeMs: Long = 0L,
    val pauseAfterMs: Long = 0L,
    val voiceOverride: String? = null,
    val minDurationMs: Long = 0L
)

data class HtmlSceneTiming(
    val sceneIndex: Int,
    val startMs: Long,
    val endMs: Long
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(1L)
}

data class HtmlVideoScript(
    val rawHtml: String,
    val resolution: VideoResolution = VideoResolution.HD_720P,
    val defaultVoice: String? = null,
    val transitionType: VideoTransitionType = VideoTransitionType.CROSSFADE,
    val transitionDurationSec: Float = 0.4f,
    val defaultFontSizeSp: Float = 32f,
    val themeName: String = "midnight",
    val showCounter: Boolean = true,
    val showProgressBar: Boolean = true,
    val scenes: List<HtmlScene> = emptyList()
)

object HtmlVideoParser {

    private data class ThemeCssTokens(
        val bgStart: String,
        val bgEnd: String,
        val cardBg: String,
        val cardBorder: String,
        val titleColor: String,
        val bodyColor: String,
        val mutedColor: String,
        val accentColor: String
    )

    private val metaTagRegex = Regex("""<meta\b([^>]*)/?>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val attrRegex = Regex("""([a-zA-Z0-9_:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""", RegexOption.DOT_MATCHES_ALL)
    private val innerNarrationRegex = Regex(
        """<(script|template)\b[^>]*(?:type\s*=\s*["']text/narration["']|class\s*=\s*["'][^"']*\bnarration\b[^"']*["'])[^>]*>(.*?)</\1>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val headOpenRegex = Regex("""<head\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val headCloseRegex = Regex("""</head>""", RegexOption.IGNORE_CASE)
    private val htmlOpenRegex = Regex("""<html\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val bodyCloseRegex = Regex("""</body>""", RegexOption.IGNORE_CASE)
    private val htmlCloseRegex = Regex("""</html>""", RegexOption.IGNORE_CASE)
    private val viewportMetaRegex = Regex("""<meta\b[^>]*\bname\s*=\s*["']viewport["'][^>]*/?>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    val SAMPLE_HTML_SCRIPT: String = """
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
    #bg-canvas {
      position: fixed;
      inset: 0;
      width: 100%;
      height: 100%;
      pointer-events: none;
      opacity: 0.75;
    }
    .stage {
      position: relative;
      width: 100vw;
      height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 6vh 6vw;
    }
    .scene {
      position: absolute;
      inset: 7vh 6vw 9vh 6vw;
      background: var(--ra-card);
      border: 1.5px solid var(--ra-card-border);
      border-radius: 28px;
      padding: 6% 7%;
      display: flex;
      flex-direction: column;
      justify-content: center;
      gap: 18px;
      box-shadow: 0 12px 24px rgba(0, 0, 0, 0.28);
    }
    .badge {
      display: inline-flex;
      align-self: flex-start;
      padding: 8px 16px;
      border-radius: 999px;
      background: color-mix(in srgb, var(--ra-accent) 18%, transparent);
      border: 1px solid color-mix(in srgb, var(--ra-accent) 55%, transparent);
      color: var(--ra-accent);
      font-size: calc(var(--ra-font-size) * 0.55);
      font-weight: 700;
      letter-spacing: 0.06em;
      text-transform: uppercase;
      opacity: 0;
      transform: translateY(14px);
    }
    h1 {
      font-size: calc(var(--ra-font-size) * 1.48);
      line-height: 1.15;
      font-weight: 800;
      opacity: 0;
      transform: translateY(22px);
    }
    p.lead {
      font-size: calc(var(--ra-font-size) * 0.92);
      color: var(--ra-muted);
      line-height: 1.45;
      max-width: 85%;
      opacity: 0;
      transform: translateY(18px);
    }
    .cards {
      display: grid;
      grid-template-columns: repeat(3, 1fr);
      gap: 16px;
      margin-top: 8px;
    }
    .mini-card {
      padding: 18px;
      border-radius: 18px;
      background: rgba(255, 255, 255, 0.04);
      border: 1px solid var(--ra-card-border);
      opacity: 0;
      transform: scale(0.92) translateY(18px);
    }
    .mini-card strong {
      display: block;
      color: var(--ra-accent);
      font-size: calc(var(--ra-font-size) * 0.85);
      margin-bottom: 6px;
    }
    .mini-card span {
      font-size: calc(var(--ra-font-size) * 0.68);
      color: var(--ra-muted);
      line-height: 1.35;
    }
    .bars {
      display: flex;
      flex-direction: column;
      gap: 14px;
      margin-top: 10px;
    }
    .bar-row {
      display: flex;
      align-items: center;
      gap: 14px;
      font-size: calc(var(--ra-font-size) * 0.72);
    }
    .bar-track {
      flex: 1;
      height: 16px;
      border-radius: 999px;
      background: rgba(255, 255, 255, 0.08);
      overflow: hidden;
    }
    .bar-fill {
      height: 100%;
      width: 0%;
      border-radius: 999px;
      background: linear-gradient(90deg, var(--ra-accent), #a855f7);
    }
    .scene.is-active .anim-1 { animation: riseIn 0.65s cubic-bezier(.2,.9,.2,1) 0.08s forwards; }
    .scene.is-active .anim-2 { animation: riseIn 0.70s cubic-bezier(.2,.9,.2,1) 0.24s forwards; }
    .scene.is-active .anim-3 { animation: riseIn 0.70s cubic-bezier(.2,.9,.2,1) 0.42s forwards; }
    .scene.is-active .card-1 { animation: popIn 0.6s ease 0.25s forwards; }
    .scene.is-active .card-2 { animation: popIn 0.6s ease 0.45s forwards; }
    .scene.is-active .card-3 { animation: popIn 0.6s ease 0.65s forwards; }
    .scene.is-active .fill-1 { animation: grow85 1.1s ease 0.3s forwards; }
    .scene.is-active .fill-2 { animation: grow95 1.2s ease 0.5s forwards; }
    @keyframes riseIn {
      to { opacity: 1; transform: translateY(0); }
    }
    @keyframes popIn {
      to { opacity: 1; transform: scale(1) translateY(0); }
    }
    @keyframes grow85 { to { width: 85%; } }
    @keyframes grow95 { to { width: 95%; } }
    @media (max-aspect-ratio: 1/1) {
      .scene { padding: 5% 6%; gap: 14px; }
      .cards { grid-template-columns: 1fr; gap: 12px; }
      p.lead { max-width: 100%; }
    }
  </style>
</head>
<body>
  <canvas id="bg-canvas"></canvas>
  <main class="stage">
    <section class="scene" data-narration="Read Aloud Video Stüdyosu'na hoş geldiniz! &lt;break time=&quot;400ms&quot;/&gt; Artık tek bir HTML, CSS ve JavaScript dosyasıyla dinamik animasyonlu videolar üretebilirsiniz.">
      <div class="badge anim-1">HTML5 + CSS3 + JS</div>
      <h1 class="anim-2">Animasyonlu Video Stüdyosu</h1>
      <p class="lead anim-3">CSS keyframe animasyonları, SVG grafikler ve JavaScript kanvas efektleri doğrudan MP4 videoya dönüşür.</p>
    </section>

    <section class="scene" data-narration="Her sahne için &lt;emphasis level=&quot;strong&quot;&gt;özel hareketler&lt;/emphasis&gt;, veri çubukları ve SSML duraklamaları ekleyebilirsiniz.">
      <div class="badge anim-1">Canlı Bileşenler</div>
      <h1 class="anim-2">Tek Dosyada Tam Kontrol</h1>
      <div class="cards">
        <div class="mini-card card-1">
          <strong>CSS Animasyon</strong>
          <span>Kademeli giriş ve akıcı geçişler</span>
        </div>
        <div class="mini-card card-2">
          <strong>JS Kanvas</strong>
          <span>Her kareye senkronize parçacık efektleri</span>
        </div>
        <div class="mini-card card-3">
          <strong>SSML Ses</strong>
          <span>Doğal vurgu ve duraklama zamanlaması</span>
        </div>
      </div>
    </section>

    <section class="scene" data-pause-after="0.8" data-narration="İster yapay zekaya senaryo yazdırın, ister kendi HTML kodunuzu yapıştırın; &lt;prosody rate=&quot;slow&quot;&gt;saniyeler içinde&lt;/prosody&gt; videonuz hazır.">
      <div class="badge anim-1">Render Motoru</div>
      <h1 class="anim-2">Ses ve Görüntü Tam Senkron</h1>
      <div class="bars anim-3">
        <div class="bar-row">
          <span>Görsel Kalite</span>
          <div class="bar-track"><div class="bar-fill fill-1"></div></div>
        </div>
        <div class="bar-row">
          <span>Ses Senkronizasyonu</span>
          <div class="bar-track"><div class="bar-fill fill-2"></div></div>
        </div>
      </div>
    </section>
  </main>

  <script>
    (function () {
      const canvas = document.getElementById('bg-canvas');
      const ctx = canvas.getContext('2d');
      const dots = Array.from({ length: 28 }, (_, i) => ({
        bx: (i * 97) % 100,
        by: (i * 53) % 100,
        r: 2 + (i % 4) * 1.4,
        speed: 0.4 + (i % 5) * 0.18,
        phase: i * 0.9
      }));

      let cachedAccent = null;

      function drawParticles(tSec) {
        if (canvas.width !== window.innerWidth || canvas.height !== window.innerHeight) {
          canvas.width = window.innerWidth || 960;
          canvas.height = window.innerHeight || 540;
          cachedAccent = null;
        }
        const w = canvas.width;
        const h = canvas.height;
        ctx.clearRect(0, 0, w, h);
        if (!cachedAccent) {
          cachedAccent = getComputedStyle(document.documentElement).getPropertyValue('--ra-accent').trim() || '#38BDF8';
        }
        ctx.fillStyle = cachedAccent;
        dots.forEach((d) => {
          const x = ((d.bx / 100) * w + Math.sin(tSec * d.speed + d.phase) * 32 + w) % w;
          const y = ((d.by / 100) * h + Math.cos(tSec * d.speed * 0.8 + d.phase) * 26 + h) % h;
          ctx.globalAlpha = 0.22 + 0.14 * Math.sin(tSec * 1.3 + d.phase);
          ctx.beginPath();
          ctx.arc(x, y, d.r, 0, Math.PI * 2);
          ctx.fill();
        });
        ctx.globalAlpha = 1;
      }

      window.onVideoFrame = function (info) {
        drawParticles((info.timeMs || 0) / 1000);
      };

      let lastLiveDrawMs = 0;
      function liveLoop(now) {
        if (now - lastLiveDrawMs >= 42) {
          lastLiveDrawMs = now;
          drawParticles(now / 1000);
        }
        requestAnimationFrame(liveLoop);
      }
      requestAnimationFrame(liveLoop);
    })();
  </script>
</body>
</html>
    """.trimIndent()

    fun isHtmlScript(rawInput: String): Boolean {
        val unwrapped = unwrapOuterHtmlFence(rawInput).trim().lowercase(Locale.US)
        if (unwrapped.isEmpty()) return false
        return unwrapped.contains("<!doctype") ||
            unwrapped.contains("<html") ||
            unwrapped.contains("<section") ||
            unwrapped.contains("<body") ||
            unwrapped.contains("<style") ||
            unwrapped.contains("<script") ||
            unwrapped.contains("data-narration") ||
            unwrapped.contains("data-speak") ||
            Regex("""class\s*=\s*["'][^"']*\bscene\b""").containsMatchIn(unwrapped)
    }

    fun unwrapOuterHtmlFence(rawInput: String): String {
        val normalized = rawInput.replace("\r\n", "\n").replace("\r", "\n").trim()
        val lines = normalized.lines()
        if (lines.size < 3) return normalized
        val first = lines.first().trim().lowercase(Locale.US)
        val last = lines.last().trim()
        val startsWithFence = first.startsWith("```") || first.startsWith("~~~")
        val endsWithFence = last == "```" || last == "~~~"
        if (!startsWithFence || !endsWithFence) return normalized

        val inner = lines.subList(1, lines.lastIndex).joinToString("\n").trim()
        val innerLower = inner.lowercase(Locale.US)
        val looksLikeHtml = first.contains("html") ||
            innerLower.contains("<!doctype") ||
            innerLower.contains("<html") ||
            innerLower.contains("<section") ||
            innerLower.contains("data-narration")
        return if (looksLikeHtml) inner else normalized
    }

    fun parse(
        rawInput: String,
        defaults: VideoStyleDefaults = VideoStyleDefaults()
    ): HtmlVideoScript {
        val unwrapped = unwrapOuterHtmlFence(rawInput)
        if (unwrapped.isBlank()) {
            return HtmlVideoScript(
                rawHtml = "",
                resolution = defaults.resolution,
                transitionType = defaults.transitionType,
                transitionDurationSec = defaults.transitionDurationSec,
                defaultFontSizeSp = defaults.defaultFontSizeSp,
                themeName = defaults.theme.id,
                showCounter = defaults.showCounter,
                showProgressBar = defaults.showProgressBar
            )
        }

        // Seamless compatibility if user pastes or opens an older Markdown script
        if (!isHtmlScript(unwrapped)) {
            val mdParsed = MarkdownVideoParser.parse(rawInput, defaults)
            if (mdParsed.slides.isNotEmpty()) {
                return convertMarkdownScriptToHtml(mdParsed)
            }
        }

        val metas = extractMetaMap(unwrapped)
        val resolution = metas["video-size"]?.let { VideoResolution.fromKey(it) } ?: defaults.resolution
        val defaultVoice = metas["video-voice"]?.takeIf { it.isNotBlank() }
        val (transitionType, transitionDurationSec) = if (metas.containsKey("video-transition")) {
            parseTransition(metas["video-transition"], defaults.transitionType, defaults.transitionDurationSec)
        } else {
            defaults.transitionType to defaults.transitionDurationSec
        }
        val defaultFontSize = metas["video-font-size"]?.toFloatOrNull()?.coerceIn(16f, 72f)
            ?: defaults.defaultFontSizeSp
        val themeName = metas["video-theme"]?.let { VideoTheme.fromKey(it).id } ?: defaults.theme.id
        val showCounter = parseBooleanSetting(metas["video-counter"], defaults.showCounter)
        val showProgressBar = parseBooleanSetting(metas["video-progress"], defaults.showProgressBar)

        val scenes = extractHtmlScenes(unwrapped)

        return HtmlVideoScript(
            rawHtml = unwrapped,
            resolution = resolution,
            defaultVoice = defaultVoice,
            transitionType = transitionType,
            transitionDurationSec = transitionDurationSec,
            defaultFontSizeSp = defaultFontSize,
            themeName = themeName,
            showCounter = showCounter,
            showProgressBar = showProgressBar,
            scenes = scenes
        )
    }

    fun applyStyleToScript(rawInput: String, style: VideoStyleDefaults): String {
        val unwrapped = unwrapOuterHtmlFence(rawInput)
        if (unwrapped.isBlank()) return rawInput

        if (!isHtmlScript(unwrapped)) {
            return MarkdownVideoParser.applyStyleToScript(rawInput, style)
        }

        val durationFormatted = String.format(Locale.US, "%.1f", style.transitionDurationSec.coerceIn(0.1f, 2.5f))
        val desiredMetas = linkedMapOf(
            "video-size" to style.resolution.key,
            "video-theme" to style.theme.id,
            "video-transition" to "${style.transitionType.key} $durationFormatted",
            "video-font-size" to style.defaultFontSizeSp.toInt().toString(),
            "video-counter" to style.showCounter.toString(),
            "video-progress" to style.showProgressBar.toString()
        )

        var updated = unwrapped
        for ((key, value) in desiredMetas) {
            updated = upsertMetaTag(updated, key, value)
        }
        return updated
    }

    fun buildRuntimeHtml(
        script: HtmlVideoScript,
        sceneTimings: List<HtmlSceneTiming>,
        width: Int,
        height: Int,
        exportMode: Boolean,
        initialSceneIndex: Int = 0,
        deviceDensity: Float = 1f
    ): String {
        val rawBaseHtml = script.rawHtml.ifBlank { SAMPLE_HTML_SCRIPT }
        val baseHtml = viewportMetaRegex.replace(rawBaseHtml, "")
        val tokens = resolveThemeTokens(script.themeName)
        val referenceWidth = if (height > width) 720f else 1280f
        val viewportScale = (width.toFloat() / referenceWidth).coerceIn(0.45f, 1.5f)
        val scaledFontSizePx = (script.defaultFontSizeSp * viewportScale).toInt().coerceAtLeast(12)
        val transitionMs = if (script.transitionType == VideoTransitionType.NONE) {
            0L
        } else {
            (script.transitionDurationSec * 1000f).toLong().coerceIn(80L, 2500L)
        }
        val sceneCount = maxOf(script.scenes.size, sceneTimings.size, 1)
        val totalDurationMs = sceneTimings.lastOrNull()?.endMs?.coerceAtLeast(1000L) ?: (sceneCount * 3000L)
        val timingsJson = buildString {
            append('[')
            sceneTimings.forEachIndexed { idx, w ->
                if (idx > 0) append(',')
                append("{\"i\":").append(w.sceneIndex)
                    .append(",\"s\":").append(w.startMs)
                    .append(",\"e\":").append(w.endMs)
                    .append('}')
            }
            append(']')
        }

        val viewportMeta = if (exportMode) {
            val safeDensity = deviceDensity.coerceAtLeast(1f)
            val initialScaleStr = String.format(Locale.US, "%.6f", (1f / safeDensity).coerceIn(0.1f, 2f))
            """<meta name="viewport" content="width=$width, height=$height, initial-scale=$initialScaleStr, minimum-scale=$initialScaleStr, maximum-scale=$initialScaleStr, user-scalable=no" />"""
        } else {
            """<meta name="viewport" content="width=$width" />"""
        }

        val injectedHead = """
$viewportMeta
<style id="ra-engine-style">
:root {
  --ra-bg: ${tokens.bgStart};
  --ra-bg-end: ${tokens.bgEnd};
  --ra-card: ${tokens.cardBg};
  --ra-card-border: ${tokens.cardBorder};
  --ra-text: ${tokens.titleColor};
  --ra-muted: ${tokens.mutedColor};
  --ra-accent: ${tokens.accentColor};
  --ra-font-size: ${scaledFontSizePx}px;
  --ra-transition-ms: ${transitionMs}ms;
}
html {
  -webkit-text-size-adjust: 100%;
  text-size-adjust: 100%;
}
html, body {
  width: 100% !important;
  height: 100% !important;
  margin: 0 !important;
  padding: 0 !important;
  overflow: hidden !important;
}
.scene, [data-narration], [data-speak] {
  backface-visibility: hidden;
}
.scene.ra-managed {
  opacity: 0;
  visibility: hidden;
  pointer-events: none;
  z-index: 1;
}
.scene.ra-managed.is-active {
  opacity: 1;
  visibility: visible;
  pointer-events: auto;
  z-index: 3;
}
.scene.ra-managed.is-leaving {
  visibility: visible;
  z-index: 2;
}
${if (script.showCounter) """
#ra-hud-counter {
  position: fixed;
  top: 2.8vh;
  right: 3vw;
  z-index: 9999;
  padding: 0.9vh 1.6vw;
  border-radius: 999px;
  background: rgba(15, 23, 42, 0.55);
  border: 1px solid rgba(255, 255, 255, 0.18);
  color: var(--ra-text);
  font-family: system-ui, -apple-system, sans-serif;
  font-size: clamp(10px, 1.8vw, 18px);
  font-weight: 700;
  letter-spacing: 0.04em;
  pointer-events: none;
}
""" else """
#ra-hud-counter { display: none !important; }
"""}
${if (script.showProgressBar) """
#ra-hud-progress-track {
  position: fixed;
  left: 3vw;
  right: 3vw;
  bottom: 2.2vh;
  height: 0.7vh;
  min-height: 4px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.14);
  z-index: 9999;
  overflow: hidden;
  pointer-events: none;
}
#ra-hud-progress-fill {
  height: 100%;
  width: 0%;
  border-radius: 999px;
  background: var(--ra-accent);
}
""" else """
#ra-hud-progress-track { display: none !important; }
"""}
</style>
<script id="ra-engine-runtime">
(function () {
  var EXPORT_MODE = $exportMode;
  var TARGET_WIDTH = $width;
  var TARGET_HEIGHT = $height;
  var TRANSITION_TYPE = "${script.transitionType.key}";
  var TRANSITION_MS = $transitionMs;
  var TOTAL_DURATION_MS = $totalDurationMs;
  var SCENE_TIMINGS = $timingsJson;
  var virtualTimeMs = 0;
  var rafQueue = [];
  var nextRafId = 1;
  var baseEpoch = Date.now();
  var activeSceneIdx = -1;
  var prevSceneIdx = -1;
  var cachedScenes = null;
  var cachedCounterEl = null;
  var cachedFillEl = null;
  var lastTransitionDone = false;
  var lastHudPct = -1;
  var viewportFixed = false;

  function ensureViewportFit() {
    if (viewportFixed || !document.documentElement) return;
    var iw = window.innerWidth || 0;
    if (iw > 0 && Math.abs(iw - TARGET_WIDTH) > 4) {
      var ratio = iw / TARGET_WIDTH;
      document.documentElement.style.zoom = String(ratio);
      document.documentElement.style.width = TARGET_WIDTH + 'px';
      document.documentElement.style.height = TARGET_HEIGHT + 'px';
    }
    viewportFixed = true;
  }

  if (EXPORT_MODE) {
    window.performance.now = function () { return virtualTimeMs; };
    Date.now = function () { return baseEpoch + Math.floor(virtualTimeMs); };
    window.requestAnimationFrame = function (cb) {
      var id = nextRafId++;
      rafQueue.push({ id: id, cb: cb });
      return id;
    };
    window.cancelAnimationFrame = function (id) {
      rafQueue = rafQueue.filter(function (item) { return item.id !== id; });
    };
  }

  function findSceneElements() {
    var list = Array.prototype.slice.call(document.querySelectorAll('.scene, [data-narration], [data-speak]'));
    if (list.length === 0) {
      list = Array.prototype.slice.call(document.querySelectorAll('section, article'));
    }
    return list;
  }

  function ensureHudAndTagScenes() {
    ensureViewportFit();
    if (cachedScenes && cachedScenes.length > 0) return cachedScenes;
    var scenes = findSceneElements();
    scenes.forEach(function (el, idx) {
      el.setAttribute('data-ra-scene-idx', String(idx));
      if (el.classList.contains('scene') || !EXPORT_MODE || scenes.length > 1) {
        el.classList.add('ra-managed');
      }
    });
    if (document.body && !document.getElementById('ra-hud-counter')) {
      var counter = document.createElement('div');
      counter.id = 'ra-hud-counter';
      document.body.appendChild(counter);
      cachedCounterEl = counter;
    } else {
      cachedCounterEl = document.getElementById('ra-hud-counter');
    }
    if (document.body && !document.getElementById('ra-hud-progress-track')) {
      var track = document.createElement('div');
      track.id = 'ra-hud-progress-track';
      var fill = document.createElement('div');
      fill.id = 'ra-hud-progress-fill';
      track.appendChild(fill);
      document.body.appendChild(track);
      cachedFillEl = fill;
    } else {
      cachedFillEl = document.getElementById('ra-hud-progress-fill');
    }
    cachedScenes = scenes;
    return scenes;
  }

  function applySceneVisualState(scenes, targetIdx, sceneElapsedMs, globalProgress) {
    var total = Math.max(scenes.length, 1);
    var safeIdx = Math.max(0, Math.min(targetIdx, total - 1));
    var sceneChanged = (safeIdx !== activeSceneIdx);
    if (sceneChanged) {
      prevSceneIdx = activeSceneIdx;
      activeSceneIdx = safeIdx;
      lastTransitionDone = false;
    }

    var tProgress = (TRANSITION_MS > 0 && prevSceneIdx >= 0 && sceneElapsedMs < TRANSITION_MS)
      ? Math.max(0, Math.min(1, sceneElapsedMs / TRANSITION_MS))
      : 1;
    var inTransition = tProgress < 1;

    if (sceneChanged || inTransition || !lastTransitionDone) {
      var eased = tProgress * tProgress * (3 - 2 * tProgress);
      for (var idx = 0; idx < scenes.length; idx++) {
        var el = scenes[idx];
        var isCurrent = idx === safeIdx;
        var isLeaving = (idx === prevSceneIdx && inTransition && prevSceneIdx !== safeIdx);
        if (sceneChanged || isLeaving || idx === prevSceneIdx) {
          el.classList.toggle('is-active', isCurrent);
          el.classList.toggle('is-leaving', isLeaving);
          el.setAttribute('data-active', isCurrent ? 'true' : 'false');
        }
        if (!el.classList.contains('ra-managed')) continue;

        if (EXPORT_MODE) {
          if (sceneChanged) el.style.transition = 'none';
          if (isCurrent) {
            el.style.visibility = 'visible';
            if (TRANSITION_TYPE === 'slide' && inTransition) {
              el.style.opacity = '1';
              el.style.transform = 'translateX(' + ((1 - eased) * 100) + '%)';
            } else if (TRANSITION_TYPE === 'fade' && inTransition) {
              var opIn = tProgress < 0.5 ? 0 : (tProgress - 0.5) * 2;
              el.style.opacity = String(opIn);
              el.style.transform = 'none';
            } else if (TRANSITION_TYPE === 'crossfade' && inTransition) {
              el.style.opacity = String(eased);
              el.style.transform = 'none';
            } else {
              el.style.opacity = '1';
              el.style.transform = 'none';
            }
          } else if (isLeaving) {
            el.style.visibility = 'visible';
            if (TRANSITION_TYPE === 'slide') {
              el.style.opacity = '1';
              el.style.transform = 'translateX(' + (-eased * 100) + '%)';
            } else if (TRANSITION_TYPE === 'fade') {
              var opOut = tProgress < 0.5 ? (1 - tProgress * 2) : 0;
              el.style.opacity = String(opOut);
              el.style.transform = 'none';
            } else if (TRANSITION_TYPE === 'crossfade') {
              el.style.opacity = String(1 - eased);
              el.style.transform = 'none';
            } else {
              el.style.opacity = '0';
              el.style.transform = 'none';
            }
          } else {
            el.style.opacity = '0';
            el.style.visibility = 'hidden';
            el.style.transform = 'none';
          }
        } else {
          el.style.transition = TRANSITION_MS > 0
            ? ('opacity ' + TRANSITION_MS + 'ms ease, transform ' + TRANSITION_MS + 'ms ease')
            : 'none';
          el.style.visibility = isCurrent ? 'visible' : 'hidden';
          el.style.opacity = isCurrent ? '1' : '0';
          el.style.transform = isCurrent ? 'translateX(0)' : 'translateX(24px)';
        }
      }
      if (!inTransition) {
        lastTransitionDone = true;
      }
      if (cachedCounterEl && sceneChanged) {
        cachedCounterEl.textContent = (safeIdx + 1) + ' / ' + total;
      }
    }

    if (cachedFillEl) {
      var pct = Math.round(Math.max(0, Math.min(100, (EXPORT_MODE ? globalProgress : ((safeIdx + 1) / total)) * 100)) * 4) / 4;
      if (pct !== lastHudPct) {
        lastHudPct = pct;
        cachedFillEl.style.width = pct + '%';
      }
    }
  }

  function scrubWebAnimations(timeMs, sceneElapsedMs) {
    if (typeof document.getAnimations !== 'function') return;
    var animations = document.getAnimations({ subtree: true });
    for (var i = 0; i < animations.length; i++) {
      var anim = animations[i];
      try {
        var target = anim.effect && anim.effect.target;
        var ownerScene = target && target.closest ? target.closest('[data-ra-scene-idx]') : null;
        if (ownerScene) {
          var ownerIdx = parseInt(ownerScene.getAttribute('data-ra-scene-idx'), 10);
          if (ownerIdx === activeSceneIdx) {
            anim.pause();
            anim.currentTime = Math.max(0, sceneElapsedMs);
          }
        } else {
          anim.pause();
          anim.currentTime = Math.max(0, timeMs);
        }
      } catch (e) {}
    }
  }

  window.__readAloudInitTimeline = function () {
    viewportFixed = false;
    ensureViewportFit();
    cachedScenes = null;
    var scenes = ensureHudAndTagScenes();
    applySceneVisualState(scenes, 0, 0, 0);
    if (EXPORT_MODE) {
      scrubWebAnimations(0, 0);
    }
    return scenes.length;
  };

  window.__readAloudSeekTo = function (timeMs, sceneIdx, sceneElapsedMs, sceneDurationMs, sceneProgress) {
    virtualTimeMs = timeMs;
    var scenes = ensureHudAndTagScenes();
    var globalProgress = TOTAL_DURATION_MS > 0 ? Math.max(0, Math.min(1, timeMs / TOTAL_DURATION_MS)) : 0;
    applySceneVisualState(scenes, sceneIdx, sceneElapsedMs, globalProgress);

    var frameInfo = {
      timeMs: timeMs,
      sceneIndex: sceneIdx,
      sceneCount: Math.max(scenes.length, 1),
      sceneElapsedMs: sceneElapsedMs,
      sceneDurationMs: sceneDurationMs,
      sceneProgress: sceneProgress,
      totalDurationMs: TOTAL_DURATION_MS,
      globalProgress: globalProgress
    };

    if (typeof window.onVideoFrame === 'function') {
      try { window.onVideoFrame(frameInfo); } catch (e) {}
    }

    if (EXPORT_MODE) {
      if (rafQueue.length > 0) {
        var pending = rafQueue;
        rafQueue = [];
        for (var i = 0; i < pending.length; i++) {
          try { pending[i].cb(timeMs); } catch (e) {}
        }
      }
      scrubWebAnimations(timeMs, sceneElapsedMs);
    }
    void document.documentElement.offsetHeight;
    return true;
  };

  window.__readAloudPreviewScene = function (sceneIdx) {
    var scenes = ensureHudAndTagScenes();
    for (var i = 0; i < scenes.length; i++) {
      if (i === sceneIdx) {
        scenes[i].classList.remove('is-active');
        void scenes[i].offsetWidth;
      }
    }
    activeSceneIdx = -1;
    applySceneVisualState(scenes, sceneIdx, TRANSITION_MS + 10, (sceneIdx + 1) / Math.max(scenes.length, 1));
    return true;
  };

  document.addEventListener('DOMContentLoaded', function () {
    var scenes = ensureHudAndTagScenes();
    var initIdx = $initialSceneIndex;
    applySceneVisualState(scenes, initIdx, EXPORT_MODE ? 0 : (TRANSITION_MS + 10), (initIdx + 1) / Math.max(scenes.length, 1));
    if (EXPORT_MODE) {
      scrubWebAnimations(0, 0);
    }
  });
})();
</script>
        """.trimIndent()

        return injectIntoHead(baseHtml, injectedHead)
    }

    private fun injectIntoHead(html: String, snippet: String): String {
        val headMatch = headOpenRegex.find(html)
        if (headMatch != null) {
            val insertPos = headMatch.range.last + 1
            return html.substring(0, insertPos) + "\n" + snippet + "\n" + html.substring(insertPos)
        }
        val htmlMatch = htmlOpenRegex.find(html)
        if (htmlMatch != null) {
            val insertPos = htmlMatch.range.last + 1
            return html.substring(0, insertPos) + "\n<head>\n$snippet\n</head>\n" + html.substring(insertPos)
        }
        return """<!DOCTYPE html><html lang="tr"><head><meta charset="UTF-8"/>$snippet</head><body>$html</body></html>"""
    }

    private fun extractMetaMap(html: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        metaTagRegex.findAll(html).forEach { match ->
            val attrs = parseAttributes(match.groupValues[1])
            val name = attrs["name"]?.trim()?.lowercase(Locale.US)
            val content = attrs["content"]?.trim()
            if (!name.isNullOrEmpty() && content != null) {
                map[name] = unescapeHtmlEntities(content)
            }
        }
        return map
    }

    private fun upsertMetaTag(html: String, name: String, content: String): String {
        val escapedContent = escapeHtmlAttr(content)
        val newTag = """<meta name="$name" content="$escapedContent" />"""
        val existing = metaTagRegex.findAll(html).firstOrNull { match ->
            val attrs = parseAttributes(match.groupValues[1])
            attrs["name"]?.equals(name, ignoreCase = true) == true
        }
        if (existing != null) {
            return html.replaceRange(existing.range, newTag)
        }
        val headClose = headCloseRegex.find(html)
        if (headClose != null) {
            return html.replaceRange(headClose.range, "  $newTag\n</head>")
        }
        val headOpen = headOpenRegex.find(html)
        if (headOpen != null) {
            val pos = headOpen.range.last + 1
            return html.substring(0, pos) + "\n  $newTag" + html.substring(pos)
        }
        return """<!DOCTYPE html>
<html lang="tr">
<head>
  $newTag
</head>
<body>
$html
</body>
</html>"""
    }

    private data class ScannedHtmlElement(
        val tagName: String,
        val rawAttrs: String,
        val innerHtml: String,
        val endIndex: Int
    )

    private fun extractHtmlScenes(html: String): List<HtmlScene> {
        val candidates = scanContainerElements(html)

        val explicitMatches = candidates.filter { elem ->
            val attrs = parseAttributes(elem.rawAttrs)
            val classList = attrs["class"].orEmpty().split(Regex("\\s+"))
            classList.any { it.equals("scene", ignoreCase = true) } ||
                attrs.containsKey("data-narration") ||
                attrs.containsKey("data-speak") ||
                innerNarrationRegex.containsMatchIn(elem.innerHtml)
        }

        val chosenMatches = if (explicitMatches.isNotEmpty()) {
            explicitMatches
        } else {
            candidates.filter { it.tagName == "section" || it.tagName == "article" }
        }

        val parsed = chosenMatches.mapIndexed { idx, elem ->
            val rawAttrs = elem.rawAttrs
            val attrs = parseAttributes(rawAttrs)
            val inner = elem.innerHtml

            val attrNarration = (
                extractNarrationAttrSmart(rawAttrs, "data-narration")
                    ?: extractNarrationAttrSmart(rawAttrs, "data-speak")
                    ?: attrs["data-narration"]
                    ?: attrs["data-speak"]
                )?.let { unescapeHtmlEntities(it) }
            val childNarration = innerNarrationRegex.find(inner)?.groupValues?.getOrNull(2)?.trim()
            val rawNarration = (attrNarration ?: childNarration).orEmpty().trim()
            val spokenSegments = if (rawNarration.isNotEmpty()) SsmlParser.parse(rawNarration) else emptyList()

            val sceneId = attrs["id"]?.takeIf { it.isNotBlank() } ?: "scene_${idx + 1}"
            val pauseBeforeMs = parseDurationAttrToMs(attrs["data-pause-before"] ?: attrs["data-delay"])
            val pauseAfterMs = parseDurationAttrToMs(attrs["data-pause-after"])
            val minDurationMs = parseDurationAttrToMs(attrs["data-duration"])
            val voiceOverride = attrs["data-voice"]?.takeIf { it.isNotBlank() }

            HtmlScene(
                index = idx,
                id = sceneId,
                spokenSegments = spokenSegments,
                pauseBeforeMs = pauseBeforeMs,
                pauseAfterMs = pauseAfterMs,
                voiceOverride = voiceOverride,
                minDurationMs = minDurationMs
            )
        }

        if (parsed.isNotEmpty()) return parsed

        val hasVisualTags = html.contains("<body", ignoreCase = true) ||
            html.contains("<canvas", ignoreCase = true) ||
            html.contains("<div", ignoreCase = true) ||
            html.contains("<svg", ignoreCase = true)
        return if (hasVisualTags) {
            listOf(
                HtmlScene(
                    index = 0,
                    id = "scene_1",
                    spokenSegments = emptyList(),
                    minDurationMs = 4000L
                )
            )
        } else {
            emptyList()
        }
    }

    private fun scanContainerElements(html: String): List<ScannedHtmlElement> {
        val openTagStartRegex = Regex("""<(section|article|div|main)\b""", RegexOption.IGNORE_CASE)
        val result = mutableListOf<ScannedHtmlElement>()
        var cursor = 0

        while (cursor < html.length) {
            val match = openTagStartRegex.find(html, cursor) ?: break
            val tagName = match.groupValues[1].lowercase(Locale.US)
            val attrsStart = match.range.last + 1
            val openTagEnd = findOpenTagCloseIndex(html, attrsStart)
            if (openTagEnd < 0) {
                cursor = attrsStart
                continue
            }

            val isSelfClosing = openTagEnd > attrsStart && html[openTagEnd - 1] == '/'
            val rawAttrsEnd = if (isSelfClosing) openTagEnd - 1 else openTagEnd
            val rawAttrs = html.substring(attrsStart, rawAttrsEnd)

            val attrs = parseAttributes(rawAttrs)
            val classList = attrs["class"].orEmpty().split(Regex("\\s+"))
            val isExplicitScene = classList.any { it.equals("scene", ignoreCase = true) } ||
                attrs.containsKey("data-narration") ||
                attrs.containsKey("data-speak")

            val (innerHtml, elementEnd) = if (isSelfClosing) {
                "" to (openTagEnd + 1)
            } else {
                findBalancedClosingTag(html, tagName, openTagEnd + 1)
            }

            result.add(
                ScannedHtmlElement(
                    tagName = tagName,
                    rawAttrs = rawAttrs,
                    innerHtml = innerHtml,
                    endIndex = elementEnd
                )
            )

            // If this container is an explicit scene (e.g. <section class="scene">), skip its nested divs;
            // otherwise (e.g. <main class="stage">), continue scanning inside it!
            cursor = if (isExplicitScene) elementEnd else (openTagEnd + 1)
        }

        return result
    }

    /**
     * Scans past attributes inside an opening HTML tag, handling quotes AND unescaped SSML tags
     * like data-narration="Merhaba <break time="400ms"/> dünya!" without breaking on '>'.
     */
    private fun findOpenTagCloseIndex(html: String, startPos: Int): Int {
        var i = startPos
        var quoteChar: Char? = null
        var ssmlAngleDepth = 0

        while (i < html.length) {
            val ch = html[i]
            if (quoteChar == null) {
                when (ch) {
                    '"', '\'' -> quoteChar = ch
                    '>' -> return i
                }
            } else {
                when {
                    ch == '<' -> ssmlAngleDepth++
                    ch == '>' && ssmlAngleDepth > 0 -> ssmlAngleDepth--
                    ch == quoteChar && ssmlAngleDepth == 0 -> {
                        val after = html.substring(i + 1)
                        val looksLikeAttrEnd = after.startsWith(">") ||
                            after.startsWith("/>") ||
                            Regex("""^\s+(/?>|[a-zA-Z_:][a-zA-Z0-9_:-]*(\s*=|\s|>))""").containsMatchIn(after)
                        if (looksLikeAttrEnd) {
                            quoteChar = null
                        }
                    }
                }
            }
            i++
        }
        return -1
    }

    private fun findBalancedClosingTag(html: String, tagName: String, contentStart: Int): Pair<String, Int> {
        val tagRegex = Regex("""<(/?)$tagName\b""", RegexOption.IGNORE_CASE)
        var depth = 1
        var searchPos = contentStart

        while (searchPos < html.length) {
            val m = tagRegex.find(html, searchPos) ?: break
            val isClosing = m.groupValues[1] == "/"
            val tagClose = findOpenTagCloseIndex(html, m.range.last + 1)
            if (tagClose < 0) break

            if (isClosing) {
                depth--
                if (depth == 0) {
                    return html.substring(contentStart, m.range.first) to (tagClose + 1)
                }
            } else {
                val selfClosing = html[tagClose - 1] == '/'
                if (!selfClosing) {
                    depth++
                }
            }
            searchPos = tagClose + 1
        }
        return html.substring(contentStart) to html.length
    }

    private fun convertMarkdownScriptToHtml(md: MarkdownVideoScript): HtmlVideoScript {
        val scenesHtml = md.slides.joinToString("\n") { slide ->
            val narrationSb = StringBuilder()
            slide.spokenSegments.forEach { seg ->
                when (seg) {
                    is SsmlSegment.Pause -> narrationSb.append("<break time=\"${seg.durationMs}ms\"/> ")
                    is SsmlSegment.Speech -> narrationSb.append(seg.text).append(' ')
                }
            }
            val narrationAttr = escapeHtmlAttr(narrationSb.toString().trim())
            val bodyHtml = slide.visualLines.joinToString("\n") { line ->
                when (line) {
                    is MarkdownVisualLine.Heading -> "<h${line.level}>${escapeHtmlText(line.text)}</h${line.level}>"
                    is MarkdownVisualLine.Bullet -> "<li class=\"bullet\">${escapeHtmlText(line.text)}</li>"
                    is MarkdownVisualLine.Numbered -> "<li class=\"numbered\"><span>${escapeHtmlText(line.indexText)}</span> ${escapeHtmlText(line.text)}</li>"
                    is MarkdownVisualLine.Quote -> "<blockquote>${escapeHtmlText(line.text)}</blockquote>"
                    is MarkdownVisualLine.Paragraph -> "<p>${escapeHtmlText(line.text)}</p>"
                }
            }
            val voiceAttr = slide.voiceOverride?.let { """ data-voice="${escapeHtmlAttr(it)}"""" }.orEmpty()
            val pbAttr = if (slide.pauseBeforeMs > 0L) """ data-pause-before="${slide.pauseBeforeMs}ms"""" else ""
            val paAttr = if (slide.pauseAfterMs > 0L) """ data-pause-after="${slide.pauseAfterMs}ms"""" else ""
            val durAttr = if (slide.minDurationMs > 0L) """ data-duration="${slide.minDurationMs}ms"""" else ""

            """<section class="scene" id="scene_${slide.index + 1}" data-narration="$narrationAttr"$voiceAttr$pbAttr$paAttr$durAttr>
  $bodyHtml
</section>"""
        }

        val generatedHtml = """
<!DOCTYPE html>
<html lang="tr">
<head>
  <meta charset="UTF-8" />
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      font-family: system-ui, -apple-system, sans-serif;
      background: linear-gradient(135deg, var(--ra-bg), var(--ra-bg-end));
      color: var(--ra-text);
    }
    .scene {
      position: absolute;
      inset: 7vh 6vw 9vh 6vw;
      background: var(--ra-card);
      border: 1.5px solid var(--ra-card-border);
      border-radius: 26px;
      padding: 6% 7%;
      display: flex;
      flex-direction: column;
      justify-content: center;
      gap: 16px;
    }
    h1 { font-size: calc(var(--ra-font-size) * 1.45); font-weight: 800; }
    h2 { font-size: calc(var(--ra-font-size) * 1.22); font-weight: 700; }
    h3 { font-size: calc(var(--ra-font-size) * 1.08); font-weight: 700; }
    p { font-size: var(--ra-font-size); line-height: 1.4; }
    li { list-style: none; font-size: calc(var(--ra-font-size) * 0.92); line-height: 1.4; padding-left: 24px; position: relative; }
    li.bullet::before { content: ""; position: absolute; left: 0; top: 0.48em; width: 10px; height: 10px; border-radius: 50%; background: var(--ra-accent); }
    li.numbered { padding-left: 0; }
    li.numbered span { color: var(--ra-accent); font-weight: 700; margin-right: 8px; }
    blockquote { border-left: 4px solid var(--ra-accent); padding-left: 16px; color: var(--ra-muted); font-style: italic; font-size: calc(var(--ra-font-size) * 0.92); }
  </style>
</head>
<body>
$scenesHtml
</body>
</html>
        """.trimIndent()

        val htmlScenes = md.slides.map { slide ->
            HtmlScene(
                index = slide.index,
                id = "scene_${slide.index + 1}",
                spokenSegments = slide.spokenSegments,
                pauseBeforeMs = slide.pauseBeforeMs,
                pauseAfterMs = slide.pauseAfterMs,
                voiceOverride = slide.voiceOverride,
                minDurationMs = slide.minDurationMs
            )
        }

        return HtmlVideoScript(
            rawHtml = generatedHtml,
            resolution = md.resolution,
            defaultVoice = md.defaultVoice,
            transitionType = md.transitionType,
            transitionDurationSec = md.transitionDurationSec,
            defaultFontSizeSp = md.defaultFontSizeSp,
            themeName = md.themeName,
            showCounter = md.showCounter,
            showProgressBar = md.showProgressBar,
            scenes = htmlScenes
        )
    }

    private fun parseAttributes(rawAttrs: String): Map<String, String> {
        val attrs = LinkedHashMap<String, String>()
        attrRegex.findAll(rawAttrs).forEach { m ->
            val key = m.groupValues[1].trim().lowercase(Locale.US)
            val value = m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } }
            attrs[key] = value
        }
        return attrs
    }

    /**
     * Handles data-narration="..." even if a user/AI inserted unescaped double quotes inside SSML tags
     * such as <break time="500ms"/>.
     */
    private fun extractNarrationAttrSmart(rawAttrs: String, attrName: String): String? {
        val startRegex = Regex("""\b${Regex.escape(attrName)}\s*=\s*(["'])""", RegexOption.IGNORE_CASE)
        val match = startRegex.find(rawAttrs) ?: return null
        val quoteChar = match.groupValues[1][0]
        val contentStart = match.range.last + 1

        var angleDepth = 0
        var i = contentStart
        while (i < rawAttrs.length) {
            val ch = rawAttrs[i]
            if (ch == '<') {
                angleDepth++
            } else if (ch == '>' && angleDepth > 0) {
                angleDepth--
            } else if (ch == quoteChar && angleDepth == 0) {
                // Verify closing quote is at end of attribute list or followed by whitespace + attrName=
                val after = rawAttrs.substring(i + 1)
                if (after.isBlank() || Regex("""^\s+[a-zA-Z_:][a-zA-Z0-9_:-]*\s*=""").containsMatchIn(after)) {
                    return rawAttrs.substring(contentStart, i)
                }
            }
            i++
        }
        val fallbackEnd = rawAttrs.indexOf(quoteChar, contentStart)
        return if (fallbackEnd > contentStart) rawAttrs.substring(contentStart, fallbackEnd) else null
    }

    private fun resolveThemeTokens(themeName: String): ThemeCssTokens {
        return when (VideoTheme.fromKey(themeName)) {
            VideoTheme.LIGHT -> ThemeCssTokens("#F8FAFC", "#E2E8F0", "#FFFFFF", "#CBD5E1", "#0F172A", "#334155", "#64748B", "#0284C7")
            VideoTheme.GOLD -> ThemeCssTokens("#0B0906", "#1D160B", "#1A140C", "#47351B", "#FEF3C7", "#FDE68A", "#D97706", "#F59E0B")
            VideoTheme.EMERALD -> ThemeCssTokens("#03150F", "#08291F", "#0C241C", "#1B4D3E", "#ECFDF5", "#D1FAE5", "#6EE7B7", "#10B981")
            VideoTheme.CRIMSON -> ThemeCssTokens("#15070B", "#2A0C15", "#230D14", "#571B2C", "#FFF1F2", "#FFE4E6", "#FDA4AF", "#FB7185")
            VideoTheme.PURPLE -> ThemeCssTokens("#0E061D", "#1E0E3B", "#1A1032", "#3E2573", "#FAF5FF", "#E9D5FF", "#C084FC", "#A855F7")
            VideoTheme.SEPIA -> ThemeCssTokens("#FAF3E8", "#EFE2CE", "#FFFBF5", "#D9C5A7", "#2E1F0F", "#4A3520", "#856648", "#B45309")
            VideoTheme.MIDNIGHT -> ThemeCssTokens("#070B14", "#111827", "#161F30", "#26334D", "#F8FAFC", "#E2E8F0", "#94A3B8", "#38BDF8")
        }
    }

    internal fun unescapeHtmlEntities(input: String): String {
        return input
            .replace("&quot;", "\"")
            .replace("&#34;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
    }

    private fun escapeHtmlAttr(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }

    private fun escapeHtmlText(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }

    private fun parseTransition(
        raw: String?,
        fallbackType: VideoTransitionType,
        fallbackDurationSec: Float
    ): Pair<VideoTransitionType, Float> {
        if (raw.isNullOrBlank()) return fallbackType to fallbackDurationSec
        val parts = raw.trim().lowercase(Locale.US).split(Regex("\\s+"))
        val type = VideoTransitionType.fromKey(parts.firstOrNull())
        val duration = parts.getOrNull(1)?.toFloatOrNull()?.coerceIn(0.05f, 2.5f) ?: fallbackDurationSec
        return type to duration
    }

    private fun parseBooleanSetting(raw: String?, fallback: Boolean): Boolean {
        return when (raw?.trim()?.lowercase(Locale.US)) {
            "true", "evet", "1", "yes", "on" -> true
            "false", "hayır", "hayir", "0", "no", "off" -> false
            else -> fallback
        }
    }

    private fun parseDurationAttrToMs(raw: String?): Long {
        val cleaned = raw?.trim()?.lowercase(Locale.US) ?: return 0L
        if (cleaned.isEmpty()) return 0L
        return when {
            cleaned.endsWith("ms") -> cleaned.removeSuffix("ms").trim().toLongOrNull()?.coerceIn(0L, 30_000L) ?: 0L
            cleaned.endsWith("s") -> ((cleaned.removeSuffix("s").trim().toDoubleOrNull() ?: 0.0) * 1000.0)
                .toLong().coerceIn(0L, 30_000L)
            else -> ((cleaned.toDoubleOrNull() ?: 0.0) * 1000.0).toLong().coerceIn(0L, 30_000L)
        }
    }
}
