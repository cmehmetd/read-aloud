package com.example.audio

import com.example.model.PodcastTurn

object PodcastScriptParser {

    fun buildPodcastPrompt(topic: String, customTemplate: String? = null): String {
        return PromptTemplates.formatPodcastPrompt(topic, customTemplate)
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
