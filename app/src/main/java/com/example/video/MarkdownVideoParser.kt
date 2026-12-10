package com.example.video

import com.example.audio.SsmlParser
import com.example.audio.SsmlSegment
import java.util.Locale

enum class VideoResolution(
    val width: Int,
    val height: Int,
    val label: String
) {
    HD_720P(1280, 720, "720p (16:9)"),
    FULL_HD_1080P(1920, 1080, "1080p (16:9)"),
    SD_480P(864, 480, "480p (16:9)"),
    PORTRAIT_720(720, 1280, "Dikey 720p (9:16)")
}

enum class VideoTransitionType {
    NONE,
    CROSSFADE,
    FADE,
    SLIDE
}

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

    fun parse(rawInput: String): MarkdownVideoScript {
        val normalized = rawInput.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) {
            return MarkdownVideoScript()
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

        val resolution = parseResolution(frontmatter["size"])
        val defaultVoice = frontmatter["voice"]?.takeIf { it.isNotBlank() }
        val (transitionType, transitionSec) = parseTransition(frontmatter["transition"])
        val defaultFontSize = frontmatter["font-size"]?.toFloatOrNull()?.coerceIn(16f, 72f) ?: 32f
        val themeName = frontmatter["theme"]?.lowercase(Locale.US) ?: "midnight"
        val bgValue = frontmatter["background"]?.trim()
        val globalBgColorHex = bgValue?.takeIf { hexColorRegex.matches(it) }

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
            slides = parsedSlides
        )
    }

    private fun splitIntoSlideBlocks(lines: List<String>): List<List<String>> {
        val blocks = mutableListOf<List<String>>()
        val current = mutableListOf<String>()
        var inCodeFence = false

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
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
            if (trimmed.startsWith("```")) {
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
                            if (!hasSeenSpeechInSlide && visualRawBlocks.isEmpty()) {
                                pauseBeforeMs += ms
                            } else if (!hasSeenSpeechInSlide) {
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
        flushNarrationBuffer()

        // If slide ended with trailing Pause segments inside spokenSegments, keep them or move to pauseAfter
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

    private fun parseResolution(raw: String?): VideoResolution {
        val value = raw?.trim()?.lowercase(Locale.US).orEmpty()
        return when {
            value.contains("1080p") || value.contains("1920x1080") -> VideoResolution.FULL_HD_1080P
            value.contains("480p") -> VideoResolution.SD_480P
            value.contains("portrait") || value.contains("dikey") || value.contains("9:16") || value.contains("720x1280") ->
                VideoResolution.PORTRAIT_720
            else -> VideoResolution.HD_720P
        }
    }

    private fun parseTransition(raw: String?): Pair<VideoTransitionType, Float> {
        if (raw.isNullOrBlank()) return VideoTransitionType.CROSSFADE to 0.3f
        val parts = raw.trim().lowercase(Locale.US).split(Regex("\\s+"))
        val type = when (parts.firstOrNull()) {
            "none", "yok" -> VideoTransitionType.NONE
            "fade", "kararma" -> VideoTransitionType.FADE
            "slide", "kayma" -> VideoTransitionType.SLIDE
            else -> VideoTransitionType.CROSSFADE
        }
        val duration = parts.getOrNull(1)?.toFloatOrNull()?.coerceIn(0.05f, 2.5f) ?: 0.3f
        return type to duration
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
