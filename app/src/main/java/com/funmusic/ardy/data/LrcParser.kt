package com.funmusic.ardy.data

import java.io.File

object LrcParser {
    private val TIME_TAG = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val OFFSET_TAG = Regex("^\\[offset:\\s*([+-]?\\d+)\\s*]$", RegexOption.IGNORE_CASE)

    fun parse(content: String): List<LrcLine> {
        if (content.isBlank()) return emptyList()
        val result = mutableListOf<LrcLine>()
        var offsetMs = 0L

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            val offsetMatch = OFFSET_TAG.matchEntire(line)
            if (offsetMatch != null) {
                offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                continue
            }

            val matches = TIME_TAG.findAll(line).toList()
            if (matches.isEmpty()) continue

            val lyricText = line.replace(TIME_TAG, "").trim().ifEmpty { "♪ ♪ ♪" }
            for (match in matches) {
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toLongOrNull() ?: 0L
                val fracStr = match.groupValues[3]
                val fracMs = when (fracStr.length) {
                    3 -> fracStr.toLongOrNull() ?: 0L
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                    else -> 0L
                }
                val timeMs = (min * 60_000L + sec * 1000L + fracMs + offsetMs).coerceAtLeast(0L)
                result.add(LrcLine(timeMs = timeMs, text = lyricText))
            }
        }
        return result.sortedBy { it.timeMs }
    }

    fun findSiblingLrc(audioFilePath: String): String? {
        if (audioFilePath.isBlank()) return null
        val audioFile = File(audioFilePath)
        val lrcFile = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
        return if (lrcFile.exists() && lrcFile.canRead()) lrcFile.absolutePath else null
    }

    fun findActiveIndex(lines: List<LrcLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.lastIndex
        var ans = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs + 150L) {
                ans = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return ans
    }
}
