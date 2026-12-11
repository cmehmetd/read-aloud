package com.example.video

import com.example.audio.SsmlParser
import com.example.audio.SsmlSegment
import java.util.Locale

enum class VideoResolution(
    val key: String,
    val width: Int,
    val height: Int,
    val label: String
) {
    HD_720P("720p", 1280, 720, "720p (16:9)"),
    FULL_HD_1080P("1080p", 1920, 1080, "1080p (16:9)"),
    SD_480P("480p", 864, 480, "480p (16:9)"),
    PORTRAIT_720("portrait", 720, 1280, "Dikey 720p (9:16)");

    companion object {
        fun fromKey(raw: String?): VideoResolution {
            val value = raw?.trim()?.lowercase(Locale.US).orEmpty()
            return when {
                value.contains("1080") || value.contains("1920x1080") -> FULL_HD_1080P
                value.contains("480") -> SD_480P
                value.contains("portrait") || value.contains("dikey") || value.contains("9:16") || value.contains("720x1280") ->
                    PORTRAIT_720
                else -> HD_720P
            }
        }
    }
}

enum class VideoTransitionType(
    val key: String,
    val label: String
) {
    NONE("none", "Yok"),
    CROSSFADE("crossfade", "Yumuşak Geçiş"),
    FADE("fade", "Kararma"),
    SLIDE("slide", "Kayma");

    companion object {
        fun fromKey(raw: String?): VideoTransitionType {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "none", "yok" -> NONE
                "fade", "kararma" -> FADE
                "slide", "kayma" -> SLIDE
                else -> CROSSFADE
            }
        }
    }
}

enum class VideoTheme(
    val id: String,
    val label: String,
    val previewBgColorHex: String,
    val previewAccentColorHex: String,
    val isDark: Boolean
) {
    MIDNIGHT("midnight", "Gece Mavisi", "#0B1222", "#38BDF8", true),
    LIGHT("light", "Aydınlık", "#F8FAFC", "#0284C7", false),
    GOLD("gold", "Siyah & Altın", "#0E0C08", "#F59E0B", true),
    EMERALD("emerald", "Zümrüt", "#051B14", "#10B981", true),
    CRIMSON("crimson", "Kızıl Stüdyo", "#19080E", "#FB7185", true),
    PURPLE("purple", "Mor Nebüla", "#130926", "#A855F7", true),
    SEPIA("sepia", "Sıcak Kağıt", "#FAF3E8", "#B45309", false);

    companion object {
        fun fromKey(raw: String?): VideoTheme {
            val value = raw?.trim()?.lowercase(Locale.US).orEmpty()
            return when {
                value == "light" || value.contains("açık") || value.contains("aydınlık") || value.contains("beyaz") -> LIGHT
                value == "gold" || value.contains("altın") || value.contains("obsidian") -> GOLD
                value == "emerald" || value.contains("zümrüt") || value.contains("yeşil") -> EMERALD
                value == "crimson" || value.contains("kızıl") || value.contains("kırmızı") -> CRIMSON
                value == "purple" || value.contains("mor") || value.contains("nebula") -> PURPLE
                value == "sepia" || value.contains("sepya") || value.contains("kağıt") || value.contains("krem") -> SEPIA
                else -> MIDNIGHT
            }
        }
    }
}

data class VideoStyleDefaults(
    val resolution: VideoResolution = VideoResolution.HD_720P,
    val transitionType: VideoTransitionType = VideoTransitionType.CROSSFADE,
    val transitionDurationSec: Float = 0.4f,
    val defaultFontSizeSp: Float = 32f,
    val theme: VideoTheme = VideoTheme.MIDNIGHT,
    val showCounter: Boolean = true,
    val showProgressBar: Boolean = true,
    val sceneCount: Int = 0
)

sealed interface MarkdownVisualLine {
    data class Heading(val level: Int, val text: String) : MarkdownVisualLine
    data class Bullet(val text: String) : MarkdownVisualLine
    data class Numbered(val indexText: String, val text: String) : MarkdownVisualLine
    data class Quote(val text: String) : MarkdownVisualLine
    data class Paragraph(val text: String) : MarkdownVisualLine
}

data class VideoSlide(
    val index: Int,
    val visualLines: List<MarkdownVisualLine>,
    val spokenSegments: List<SsmlSegment>,
    val pauseBeforeMs: Long = 0L,
    val pauseAfterMs: Long = 0L,
    val fontSizeSp: Float? = null,
    val voiceOverride: String? = null,
    val backgroundColorHex: String? = null,
    val minDurationMs: Long = 0L
)

data class MarkdownVideoScript(
    val resolution: VideoResolution = VideoResolution.HD_720P,
    val defaultVoice: String? = null,
    val transitionType: VideoTransitionType = VideoTransitionType.CROSSFADE,
    val transitionDurationSec: Float = 0.3f,
    val defaultFontSizeSp: Float = 32f,
    val themeName: String = "midnight",
    val backgroundColorHex: String? = null,
    val showCounter: Boolean = true,
    val showProgressBar: Boolean = true,
    val slides: List<VideoSlide> = emptyList()
)

object MarkdownVideoParser {

    private val directiveLineRegex = Regex("""^\(\s*([a-zA-Z0-9_-]+)\s*:\s*(.+?)\s*\)$""")
    private val hexColorRegex = Regex("""^#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$""")
    private val numberedRegex = Regex("""^(\d+\.)\s+(.*)$""")

    val SAMPLE_SCRIPT: String = """
---
size: 720p
transition: crossfade 0.4
font-size: 34
theme: midnight
---

```md
# Read Aloud Video Stüdyosu
```

Read Aloud'a hoş geldiniz! <break time="400ms"/> Markdown yazarak saniyeler içinde seslendirilmiş videolar oluşturabilirsiniz.

---

(font-size: 30)

```md
# Neler Yapabilirsiniz?

* Sadece metin ve Markdown ile sahneler kurgulayın
* SSML etiketleriyle duraklama ve vurgu ekleyin
* Tek dokunuşla yüksek kaliteli MP4 video dışa aktarın
```

Her sahne için konuşma hızını veya duraklamaları <prosody rate="slow">kendiniz belirleyebilir</prosody>, başlıklar ve madde işaretleriyle anlatımınızı güçlendirebilirsiniz.

---

(pause: 2)

```md
# Şimdi Kendi Videonuzu Oluşturun
```
    """.trimIndent()

    fun parse(
        rawInput: String,
        defaults: VideoStyleDefaults = VideoStyleDefaults()
    ): MarkdownVideoScript {
        val unwrapped = unwrapOuterFullScriptFence(rawInput)
        val normalized = unwrapped.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) {
            return MarkdownVideoScript(
                resolution = defaults.resolution,
                transitionType = defaults.transitionType,
                transitionDurationSec = defaults.transitionDurationSec,
                defaultFontSizeSp = defaults.defaultFontSizeSp,
                themeName = defaults.theme.id,
                showCounter = defaults.showCounter,
                showProgressBar = defaults.showProgressBar
            )
        }

        val lines = normalized.lines()
        var bodyStartLine = 0
        val frontmatter = LinkedHashMap<String, String>()

        if (lines.firstOrNull()?.trim() == "---") {
            var closingIndex = -1
            for (i in 1 until lines.size) {
                if (lines[i].trim() == "---") {
                    closingIndex = i
                    break
                }
            }
            if (closingIndex > 0) {
                for (i in 1 until closingIndex) {
                    val line = lines[i].trim()
                    if (line.isEmpty() || line.startsWith("#")) continue
                    val colonIdx = line.indexOf(':')
                    if (colonIdx > 0) {
                        val key = line.substring(0, colonIdx).trim().lowercase(Locale.US)
                        val value = line.substring(colonIdx + 1).trim()
                        frontmatter[key] = value
                    }
                }
                bodyStartLine = closingIndex + 1
            }
        }

        val resolution = frontmatter["size"]?.let { VideoResolution.fromKey(it) } ?: defaults.resolution
        val defaultVoice = frontmatter["voice"]?.takeIf { it.isNotBlank() }
        val (transitionType, transitionSec) = if (frontmatter.containsKey("transition")) {
            parseTransition(frontmatter["transition"], defaults.transitionType, defaults.transitionDurationSec)
        } else {
            defaults.transitionType to defaults.transitionDurationSec
        }
        val defaultFontSize = frontmatter["font-size"]?.toFloatOrNull()?.coerceIn(16f, 72f)
            ?: defaults.defaultFontSizeSp
        val themeName = frontmatter["theme"]?.let { VideoTheme.fromKey(it).id } ?: defaults.theme.id
        val bgValue = frontmatter["background"]?.trim()
        val globalBgColorHex = bgValue?.takeIf { hexColorRegex.matches(it) }
        val showCounter = parseBooleanSetting(frontmatter["counter"], defaults.showCounter)
        val showProgressBar = parseBooleanSetting(frontmatter["progress"], defaults.showProgressBar)

        val slideBlocks = splitIntoSlideBlocks(lines.drop(bodyStartLine))
        val parsedSlides = slideBlocks.mapIndexedNotNull { idx, blockLines ->
            parseSlide(idx, blockLines)
        }

        return MarkdownVideoScript(
            resolution = resolution,
            defaultVoice = defaultVoice,
            transitionType = transitionType,
            transitionDurationSec = transitionSec,
            defaultFontSizeSp = defaultFontSize,
            themeName = themeName,
            backgroundColorHex = globalBgColorHex,
            showCounter = showCounter,
            showProgressBar = showProgressBar,
            slides = parsedSlides
        )
    }

    /**
     * Synchronizes UI-selected video style options into the script's YAML frontmatter block
     * without altering any slide bodies. If the script is blank, returns blank unchanged.
     */
    fun applyStyleToScript(rawInput: String, style: VideoStyleDefaults): String {
        val normalized = unwrapOuterFullScriptFence(rawInput)
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .trim()
        if (normalized.isEmpty()) return rawInput

        val lines = normalized.lines()
        val existingFrontmatter = LinkedHashMap<String, String>()
        var bodyStartLine = 0

        if (lines.firstOrNull()?.trim() == "---") {
            var closingIndex = -1
            for (i in 1 until lines.size) {
                if (lines[i].trim() == "---") {
                    closingIndex = i
                    break
                }
            }
            if (closingIndex > 0) {
                for (i in 1 until closingIndex) {
                    val line = lines[i].trim()
                    if (line.isEmpty() || line.startsWith("#")) continue
                    val colonIdx = line.indexOf(':')
                    if (colonIdx > 0) {
                        val key = line.substring(0, colonIdx).trim().lowercase(Locale.US)
                        val value = line.substring(colonIdx + 1).trim()
                        existingFrontmatter[key] = value
                    }
                }
                bodyStartLine = closingIndex + 1
            }
        }

        val durationFormatted = String.format(Locale.US, "%.1f", style.transitionDurationSec.coerceIn(0.1f, 2.5f))
        existingFrontmatter["size"] = style.resolution.key
        existingFrontmatter["transition"] = "${style.transitionType.key} $durationFormatted"
        existingFrontmatter["font-size"] = style.defaultFontSizeSp.toInt().toString()
        existingFrontmatter["theme"] = style.theme.id
        existingFrontmatter["counter"] = style.showCounter.toString()
        existingFrontmatter["progress"] = style.showProgressBar.toString()

        val bodyText = lines.drop(bodyStartLine).joinToString("\n").trimStart('\n')
        return buildString {
            append("---\n")
            existingFrontmatter.forEach { (k, v) ->
                append(k).append(": ").append(v).append('\n')
            }
            append("---")
            if (bodyText.isNotBlank()) {
                append("\n\n")
                append(bodyText)
            }
        }
    }

    /**
     * Some LLMs wrap the entire script in a single outer ```markdown ... ``` or ```md ... ``` block.
     * Unwraps only when the entire document is inside one outer code fence containing slide separators (`---`).
     */
    internal fun unwrapOuterFullScriptFence(rawInput: String): String {
        val normalized = rawInput.replace("\r\n", "\n").replace("\r", "\n").trim()
        val lines = normalized.lines()
        if (lines.size < 5) return rawInput
        val firstTrim = lines.first().trim()
        val lastTrim = lines.last().trim()
        if (!isFenceMarker(firstTrim) || lastTrim != "```" && lastTrim != "~~~") {
            return rawInput
        }
        val innerLines = lines.subList(1, lines.lastIndex)
        val innerText = innerLines.joinToString("\n")
        val separatorCount = innerLines.count { it.trim() == "---" }
        val looksLikeWholeScript = separatorCount >= 2 ||
            innerText.contains("```md", ignoreCase = true) ||
            (innerText.contains("transition:", ignoreCase = true) && innerText.contains("size:", ignoreCase = true))
        return if (looksLikeWholeScript) innerText.trim() else rawInput
    }

    private fun isFenceMarker(trimmedLine: String): Boolean {
        return trimmedLine.startsWith("```") || trimmedLine.startsWith("~~~")
    }

    private fun splitIntoSlideBlocks(lines: List<String>): List<List<String>> {
        val blocks = mutableListOf<List<String>>()
        val current = mutableListOf<String>()
        var inCodeFence = false

        for (line in lines) {
            val trimmed = line.trim()
            if (isFenceMarker(trimmed)) {
                inCodeFence = !inCodeFence
                current.add(line)
                continue
            }
            if (!inCodeFence && trimmed == "---") {
                if (current.any { it.isNotBlank() }) {
                    blocks.add(current.toList())
                }
                current.clear()
            } else {
                current.add(line)
            }
        }
        if (current.any { it.isNotBlank() }) {
            blocks.add(current.toList())
        }
        return blocks
    }

    private fun parseSlide(index: Int, lines: List<String>): VideoSlide? {
        val visualRawBlocks = mutableListOf<String>()
        val narrationTextBuffer = mutableListOf<String>()
        val spokenSegments = mutableListOf<SsmlSegment>()

        var pauseBeforeMs = 0L
        var pauseAfterMs = 0L
        var fontSizeSp: Float? = null
        var voiceOverride: String? = null
        var backgroundColorHex: String? = null
        var minDurationMs = 0L

        var inCodeFence = false
        val codeFenceLines = mutableListOf<String>()
        var hasSeenSpeechInSlide = false

        fun flushNarrationBuffer() {
            val rawSpeech = narrationTextBuffer.joinToString("\n").trim()
            narrationTextBuffer.clear()
            if (rawSpeech.isNotEmpty()) {
                val parsed = SsmlParser.parse(rawSpeech)
                if (parsed.isNotEmpty()) {
                    spokenSegments.addAll(parsed)
                    if (parsed.any { it is SsmlSegment.Speech }) {
                        hasSeenSpeechInSlide = true
                    }
                }
            }
        }

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (isFenceMarker(trimmed)) {
                if (!inCodeFence) {
                    flushNarrationBuffer()
                    inCodeFence = true
                    codeFenceLines.clear()
                } else {
                    inCodeFence = false
                    val content = codeFenceLines.joinToString("\n").trim()
                    if (content.isNotEmpty()) {
                        visualRawBlocks.add(content)
                    }
                    codeFenceLines.clear()
                }
                continue
            }

            if (inCodeFence) {
                codeFenceLines.add(rawLine)
                continue
            }

            val directiveMatch = directiveLineRegex.matchEntire(trimmed)
            if (directiveMatch != null) {
                flushNarrationBuffer()
                val key = directiveMatch.groupValues[1].lowercase(Locale.US)
                val value = directiveMatch.groupValues[2].trim()
                when (key) {
                    "pause" -> {
                        val ms = parseSecondsToMs(value)
                        if (ms > 0L) {
                            if (!hasSeenSpeechInSlide) {
                                pauseBeforeMs += ms
                            } else {
                                spokenSegments.add(SsmlSegment.Pause(ms))
                            }
                        }
                    }

                    "font-size" -> {
                        fontSizeSp = value.toFloatOrNull()?.coerceIn(16f, 72f)
                    }

                    "voice" -> {
                        voiceOverride = value.takeIf { it.isNotBlank() }
                    }

                    "background" -> {
                        if (hexColorRegex.matches(value)) {
                            backgroundColorHex = value
                        }
                    }

                    "duration" -> {
                        minDurationMs = parseSecondsToMs(value)
                    }
                }
                continue
            }

            if (trimmed.isNotEmpty()) {
                narrationTextBuffer.add(trimmed)
            } else if (narrationTextBuffer.isNotEmpty()) {
                narrationTextBuffer.add("")
            }
        }

        // Unclosed fence fallback
        if (inCodeFence && codeFenceLines.isNotEmpty()) {
            visualRawBlocks.add(codeFenceLines.joinToString("\n").trim())
        }

        // Recovery for AI models that emit plain Markdown (# heading, * bullet, > quote) without ```md fences
        if (visualRawBlocks.isEmpty()) {
            val pendingLines = narrationTextBuffer.toList()
            val hasUnfencedMarkdown = pendingLines.any { isExplicitMarkdownVisualLine(it.trim()) }
            if (hasUnfencedMarkdown) {
                val recoveredVisual = mutableListOf<String>()
                val recoveredNarration = mutableListOf<String>()
                for (line in pendingLines) {
                    val trimmed = line.trim()
                    if (isExplicitMarkdownVisualLine(trimmed)) {
                        recoveredVisual.add(trimmed)
                    } else if (trimmed.isNotEmpty()) {
                        recoveredNarration.add(trimmed)
                    }
                }
                if (recoveredVisual.isNotEmpty()) {
                    visualRawBlocks.add(recoveredVisual.joinToString("\n"))
                    narrationTextBuffer.clear()
                    if (recoveredNarration.isNotEmpty()) {
                        narrationTextBuffer.addAll(recoveredNarration)
                    }
                }
            }
        }

        flushNarrationBuffer()

        // If slide ended with trailing Pause segments inside spokenSegments, move to pauseAfter
        while (spokenSegments.lastOrNull() is SsmlSegment.Pause && hasSeenSpeechInSlide) {
            val lastPause = spokenSegments.removeAt(spokenSegments.lastIndex) as SsmlSegment.Pause
            pauseAfterMs += lastPause.durationMs
        }

        val combinedVisualMarkdown = visualRawBlocks.joinToString("\n\n").trim()
        val visualLines = if (combinedVisualMarkdown.isNotEmpty()) {
            parseMarkdownVisualLines(combinedVisualMarkdown)
        } else {
            val fallbackCaption = spokenSegments
                .filterIsInstance<SsmlSegment.Speech>()
                .joinToString(" ") { it.text }
                .trim()
            if (fallbackCaption.isNotEmpty()) {
                listOf(MarkdownVisualLine.Paragraph(fallbackCaption))
            } else {
                emptyList()
            }
        }

        val hasAnyContent = visualLines.isNotEmpty() ||
            spokenSegments.any { it is SsmlSegment.Speech } ||
            pauseBeforeMs > 0L ||
            pauseAfterMs > 0L ||
            minDurationMs > 0L

        if (!hasAnyContent) return null

        return VideoSlide(
            index = index,
            visualLines = visualLines,
            spokenSegments = spokenSegments,
            pauseBeforeMs = pauseBeforeMs,
            pauseAfterMs = pauseAfterMs,
            fontSizeSp = fontSizeSp,
            voiceOverride = voiceOverride,
            backgroundColorHex = backgroundColorHex,
            minDurationMs = minDurationMs
        )
    }

    private fun isExplicitMarkdownVisualLine(trimmed: String): Boolean {
        if (trimmed.isEmpty()) return false
        return trimmed.startsWith("# ") ||
            trimmed.startsWith("## ") ||
            trimmed.startsWith("### ") ||
            trimmed.startsWith("* ") ||
            trimmed.startsWith("- ") ||
            trimmed.startsWith("> ") ||
            numberedRegex.matches(trimmed)
    }

    internal fun parseMarkdownVisualLines(markdown: String): List<MarkdownVisualLine> {
        val result = mutableListOf<MarkdownVisualLine>()
        for (rawLine in markdown.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            when {
                trimmed.startsWith("### ") -> {
                    result.add(MarkdownVisualLine.Heading(3, cleanInlineMarkdown(trimmed.removePrefix("### "))))
                }
                trimmed.startsWith("## ") -> {
                    result.add(MarkdownVisualLine.Heading(2, cleanInlineMarkdown(trimmed.removePrefix("## "))))
                }
                trimmed.startsWith("# ") -> {
                    result.add(MarkdownVisualLine.Heading(1, cleanInlineMarkdown(trimmed.removePrefix("# "))))
                }
                trimmed.startsWith("* ") || trimmed.startsWith("- ") -> {
                    result.add(MarkdownVisualLine.Bullet(cleanInlineMarkdown(trimmed.drop(2))))
                }
                trimmed.startsWith("> ") -> {
                    result.add(MarkdownVisualLine.Quote(cleanInlineMarkdown(trimmed.drop(2))))
                }
                numberedRegex.matches(trimmed) -> {
                    val match = numberedRegex.matchEntire(trimmed)!!
                    result.add(
                        MarkdownVisualLine.Numbered(
                            indexText = match.groupValues[1],
                            text = cleanInlineMarkdown(match.groupValues[2])
                        )
                    )
                }
                else -> {
                    result.add(MarkdownVisualLine.Paragraph(cleanInlineMarkdown(trimmed)))
                }
            }
        }
        return result
    }

    private fun cleanInlineMarkdown(text: String): String {
        return text
            .replace(Regex("""\*\*(.+?)\*\*"""), "$1")
            .replace(Regex("""__(.+?)__"""), "$1")
            .replace(Regex("""`(.+?)`"""), "$1")
            .trim()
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

    private fun parseSecondsToMs(raw: String): Long {
        val cleaned = raw.trim().lowercase(Locale.US)
        return when {
            cleaned.endsWith("ms") -> cleaned.removeSuffix("ms").trim().toLongOrNull()?.coerceIn(0L, 30_000L) ?: 0L
            cleaned.endsWith("s") -> ((cleaned.removeSuffix("s").trim().toDoubleOrNull() ?: 0.0) * 1000.0)
                .toLong()
                .coerceIn(0L, 30_000L)
            else -> ((cleaned.toDoubleOrNull() ?: 0.0) * 1000.0).toLong().coerceIn(0L, 30_000L)
        }
    }
}

