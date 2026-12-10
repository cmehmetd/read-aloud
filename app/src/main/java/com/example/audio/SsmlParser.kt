package com.example.audio

import java.util.Locale

sealed interface SsmlSegment {
    data class Speech(
        val text: String,
        val rateMultiplier: Float = 1.0f,
        val pitchMultiplier: Float = 1.0f,
        val voiceName: String? = null
    ) : SsmlSegment

    data class Pause(
        val durationMs: Long
    ) : SsmlSegment
}

object SsmlParser {

    private data class ProsodyFrame(
        val tagName: String,
        val rateMultiplier: Float,
        val pitchMultiplier: Float,
        val voiceName: String?
    )

    private val ssmlDetectRegex = Regex(
        """<\s*(?:speak|break|prosody|emphasis|say-as|sub|voice|p|s)\b[^>]*>""",
        RegexOption.IGNORE_CASE
    )

    private val tagRegex = Regex("""<(/?)([a-zA-Z0-9_:-]+)([^>]*)>""")
    private val attrRegex = Regex("""([a-zA-Z0-9_:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")

    fun containsSsml(text: String): Boolean {
        if (text.isBlank()) return false
        return ssmlDetectRegex.containsMatchIn(text)
    }

    fun parse(input: String): List<SsmlSegment> {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return emptyList()

        if (!containsSsml(trimmed)) {
            return listOf(SsmlSegment.Speech(text = trimmed))
        }

        val segments = mutableListOf<SsmlSegment>()
        val stack = mutableListOf(
            ProsodyFrame(
                tagName = "root",
                rateMultiplier = 1.0f,
                pitchMultiplier = 1.0f,
                voiceName = null
            )
        )

        var cursor = 0
        var insideSubAlias: String? = null
        var insideSayAsInterpret: String? = null
        val bufferedTagText = StringBuilder()
        var capturingSpecialTag: String? = null

        fun currentFrame(): ProsodyFrame = stack.last()

        fun appendSpeech(rawText: String) {
            val decoded = decodeXmlEntities(rawText)
            val normalized = decoded.replace(Regex("\\s+"), " ").trim()
            if (normalized.isEmpty()) return

            val frame = currentFrame()
            val prev = segments.lastOrNull()
            if (prev is SsmlSegment.Speech &&
                kotlin.math.abs(prev.rateMultiplier - frame.rateMultiplier) < 0.01f &&
                kotlin.math.abs(prev.pitchMultiplier - frame.pitchMultiplier) < 0.01f &&
                prev.voiceName == frame.voiceName
            ) {
                segments[segments.lastIndex] = prev.copy(text = "${prev.text} $normalized")
            } else {
                segments.add(
                    SsmlSegment.Speech(
                        text = normalized,
                        rateMultiplier = frame.rateMultiplier,
                        pitchMultiplier = frame.pitchMultiplier,
                        voiceName = frame.voiceName
                    )
                )
            }
        }

        fun appendPause(durationMs: Long) {
            val clamped = durationMs.coerceIn(20L, 30_000L)
            val prev = segments.lastOrNull()
            if (prev is SsmlSegment.Pause) {
                segments[segments.lastIndex] = SsmlSegment.Pause((prev.durationMs + clamped).coerceAtMost(30_000L))
            } else {
                segments.add(SsmlSegment.Pause(clamped))
            }
        }

        for (match in tagRegex.findAll(trimmed)) {
            val textBefore = trimmed.substring(cursor, match.range.first)
            if (textBefore.isNotEmpty()) {
                if (capturingSpecialTag != null) {
                    bufferedTagText.append(textBefore)
                } else {
                    appendSpeech(textBefore)
                }
            }

            val isClosing = match.groupValues[1] == "/"
            val rawTagName = match.groupValues[2].lowercase(Locale.US)
            val rawAttrs = match.groupValues[3]
            val isSelfClosing = rawAttrs.trimEnd().endsWith("/")
            val attrs = parseAttributes(rawAttrs)

            if (isClosing) {
                when (rawTagName) {
                    "sub" -> {
                        if (capturingSpecialTag == "sub") {
                            val spoken = insideSubAlias?.takeIf { it.isNotBlank() }
                                ?: bufferedTagText.toString()
                            capturingSpecialTag = null
                            insideSubAlias = null
                            bufferedTagText.clear()
                            appendSpeech(spoken)
                        }
                    }

                    "say-as" -> {
                        if (capturingSpecialTag == "say-as") {
                            val rawInner = decodeXmlEntities(bufferedTagText.toString())
                            val formatted = formatSayAs(rawInner, insideSayAsInterpret)
                            capturingSpecialTag = null
                            insideSayAsInterpret = null
                            bufferedTagText.clear()
                            appendSpeech(formatted)
                        }
                    }

                    "p" -> {
                        popFrame(stack, "p")
                        if (segments.isNotEmpty()) appendPause(420L)
                    }

                    "s" -> {
                        popFrame(stack, "s")
                        if (segments.isNotEmpty()) appendPause(220L)
                    }

                    "prosody", "emphasis", "voice" -> {
                        popFrame(stack, rawTagName)
                    }
                }
            } else {
                when (rawTagName) {
                    "break" -> {
                        val ms = parseBreakDurationMs(attrs)
                        if (ms > 0L) appendPause(ms)
                    }

                    "prosody" -> {
                        val top = currentFrame()
                        val newRate = (top.rateMultiplier * parseRateMultiplier(attrs["rate"]))
                            .coerceIn(0.4f, 2.5f)
                        val newPitch = (top.pitchMultiplier * parsePitchMultiplier(attrs["pitch"]))
                            .coerceIn(0.5f, 2.0f)
                        if (!isSelfClosing) {
                            stack.add(
                                ProsodyFrame(
                                    tagName = "prosody",
                                    rateMultiplier = newRate,
                                    pitchMultiplier = newPitch,
                                    voiceName = top.voiceName
                                )
                            )
                        }
                    }

                    "emphasis" -> {
                        val top = currentFrame()
                        val (rateMul, pitchMul) = when (attrs["level"]?.lowercase(Locale.US)) {
                            "strong" -> 0.88f to 1.12f
                            "reduced" -> 1.08f to 0.94f
                            else -> 0.93f to 1.06f // moderate / default
                        }
                        if (!isSelfClosing) {
                            stack.add(
                                ProsodyFrame(
                                    tagName = "emphasis",
                                    rateMultiplier = (top.rateMultiplier * rateMul).coerceIn(0.4f, 2.5f),
                                    pitchMultiplier = (top.pitchMultiplier * pitchMul).coerceIn(0.5f, 2.0f),
                                    voiceName = top.voiceName
                                )
                            )
                        }
                    }

                    "voice" -> {
                        val top = currentFrame()
                        val requestedVoice = attrs["name"]?.trim()?.takeIf { it.isNotEmpty() }
                        if (!isSelfClosing) {
                            stack.add(
                                top.copy(
                                    tagName = "voice",
                                    voiceName = requestedVoice ?: top.voiceName
                                )
                            )
                        }
                    }

                    "sub" -> {
                        val alias = attrs["alias"]?.trim()
                        if (isSelfClosing) {
                            if (!alias.isNullOrEmpty()) appendSpeech(alias)
                        } else {
                            capturingSpecialTag = "sub"
                            insideSubAlias = alias
                            bufferedTagText.clear()
                        }
                    }

                    "say-as" -> {
                        val interpretAs = attrs["interpret-as"]?.trim()?.lowercase(Locale.US)
                        if (!isSelfClosing) {
                            capturingSpecialTag = "say-as"
                            insideSayAsInterpret = interpretAs
                            bufferedTagText.clear()
                        }
                    }

                    "p" -> {
                        if (!isSelfClosing) {
                            stack.add(currentFrame().copy(tagName = "p"))
                        }
                    }

                    "s" -> {
                        if (!isSelfClosing) {
                            stack.add(currentFrame().copy(tagName = "s"))
                        }
                    }
                }
            }

            cursor = match.range.last + 1
        }

        if (cursor < trimmed.length) {
            val tail = trimmed.substring(cursor)
            if (capturingSpecialTag == "sub") {
                val spoken = insideSubAlias?.takeIf { it.isNotBlank() } ?: (bufferedTagText.toString() + tail)
                appendSpeech(spoken)
            } else if (capturingSpecialTag == "say-as") {
                appendSpeech(formatSayAs(decodeXmlEntities(bufferedTagText.toString() + tail), insideSayAsInterpret))
            } else {
                appendSpeech(tail)
            }
        }

        // Remove leading/trailing redundant zero pauses, keep intentional breaks cleanly
        return segments.filter {
            when (it) {
                is SsmlSegment.Speech -> it.text.isNotBlank()
                is SsmlSegment.Pause -> it.durationMs > 0L
            }
        }
    }

    fun stripTagsToPlainText(input: String): String {
        val segments = parse(input)
        return segments.filterIsInstance<SsmlSegment.Speech>().joinToString(" ") { it.text }
    }

    private fun popFrame(stack: MutableList<ProsodyFrame>, tagName: String) {
        val idx = stack.indexOfLast { it.tagName == tagName }
        if (idx > 0) {
            while (stack.size > idx) {
                stack.removeAt(stack.lastIndex)
            }
        }
    }

    private fun parseAttributes(rawAttrs: String): Map<String, String> {
        if (rawAttrs.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (match in attrRegex.findAll(rawAttrs)) {
            val key = match.groupValues[1].lowercase(Locale.US)
            val val1 = match.groupValues[2]
            val val2 = match.groupValues[3]
            result[key] = decodeXmlEntities(val1.ifEmpty { val2 })
        }
        return result
    }

    private fun parseBreakDurationMs(attrs: Map<String, String>): Long {
        val timeAttr = attrs["time"]?.trim()?.lowercase(Locale.US)
        if (!timeAttr.isNullOrEmpty()) {
            return when {
                timeAttr.endsWith("ms") -> {
                    timeAttr.removeSuffix("ms").trim().toDoubleOrNull()?.toLong()?.coerceAtLeast(0L) ?: 500L
                }
                timeAttr.endsWith("s") -> {
                    val secs = timeAttr.removeSuffix("s").trim().toDoubleOrNull() ?: 0.5
                    (secs * 1000.0).toLong().coerceAtLeast(0L)
                }
                else -> {
                    val num = timeAttr.toDoubleOrNull() ?: 500.0
                    if (num <= 30.0) (num * 1000.0).toLong() else num.toLong()
                }
            }
        }
        return when (attrs["strength"]?.trim()?.lowercase(Locale.US)) {
            "none" -> 0L
            "x-weak" -> 150L
            "weak" -> 300L
            "medium" -> 500L
            "strong" -> 800L
            "x-strong" -> 1200L
            null -> 500L
            else -> 500L
        }
    }

    private fun parseRateMultiplier(raw: String?): Float {
        val v = raw?.trim()?.lowercase(Locale.US) ?: return 1.0f
        return when (v) {
            "x-slow" -> 0.65f
            "slow" -> 0.82f
            "medium", "default" -> 1.0f
            "fast" -> 1.22f
            "x-fast" -> 1.48f
            else -> {
                if (v.endsWith("%")) {
                    val pct = v.removeSuffix("%").trim().toFloatOrNull() ?: return 1.0f
                    if (v.startsWith("+") || v.startsWith("-")) {
                        (1.0f + pct / 100f).coerceIn(0.4f, 2.5f)
                    } else {
                        (pct / 100f).coerceIn(0.4f, 2.5f)
                    }
                } else {
                    (v.toFloatOrNull() ?: 1.0f).coerceIn(0.4f, 2.5f)
                }
            }
        }
    }

    private fun parsePitchMultiplier(raw: String?): Float {
        val v = raw?.trim()?.lowercase(Locale.US) ?: return 1.0f
        return when (v) {
            "x-low" -> 0.78f
            "low" -> 0.88f
            "medium", "default" -> 1.0f
            "high" -> 1.14f
            "x-high" -> 1.28f
            else -> when {
                v.endsWith("%") -> {
                    val pct = v.removeSuffix("%").trim().toFloatOrNull() ?: return 1.0f
                    if (v.startsWith("+") || v.startsWith("-")) {
                        (1.0f + pct / 100f).coerceIn(0.5f, 2.0f)
                    } else {
                        (pct / 100f).coerceIn(0.5f, 2.0f)
                    }
                }
                v.endsWith("st") -> {
                    val semitones = v.removeSuffix("st").trim().toDoubleOrNull() ?: return 1.0f
                    Math.pow(2.0, semitones / 12.0).toFloat().coerceIn(0.5f, 2.0f)
                }
                else -> (v.toFloatOrNull() ?: 1.0f).coerceIn(0.5f, 2.0f)
            }
        }
    }

    private fun formatSayAs(text: String, interpretAs: String?): String {
        val clean = text.trim()
        if (clean.isEmpty()) return ""
        return when (interpretAs) {
            "characters", "spell-out", "verbatim" -> {
                clean.replace(Regex("\\s+"), "").toCharArray().joinToString(" ")
            }
            "digits" -> {
                clean.toCharArray().joinToString(" ")
            }
            else -> clean
        }
    }

    private fun decodeXmlEntities(text: String): String {
        return text
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
    }
}
