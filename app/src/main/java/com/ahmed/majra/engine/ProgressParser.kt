package com.ahmed.majra.engine

import kotlin.math.roundToInt

/** One parsed yt-dlp / aria2c progress line. */
data class PercentLine(val percent: Float, val speedBps: Long, val etaSec: Long)

object ProgressParser {
    private val DL = Regex(
        """\[download\]\s+(\d{1,3}(?:\.\d+)?)%(?:\s+of\s+~?\s*[\d.]+\s*[KMGT]?i?B)?(?:\s+at\s+([\d.]+)\s*([KMGT]?i?B)/s)?(?:\s+ETA\s+([\d:]+))?"""
    )
    private val ARIA = Regex("""\((\d{1,3})%\).*?DL:([\d.]+)([KMGT]?i?B)(?:.*?ETA:([0-9hms]+))?""")
    private val ARIA_TOKEN = Regex("""(\d+)([hms])""")

    fun parse(line: String): PercentLine? {
        DL.find(line)?.let { m ->
            val p = m.groupValues[1].toFloatOrNull() ?: return null
            val speed = m.groupValues[2].toDoubleOrNull()?.let { toBytes(it, m.groupValues[3]) } ?: 0L
            return PercentLine(p, speed, parseEta(m.groupValues[4]))
        }
        ARIA.find(line)?.let { m ->
            val p = m.groupValues[1].toFloatOrNull() ?: return null
            val speed = m.groupValues[2].toDoubleOrNull()?.let { toBytes(it, m.groupValues[3]) } ?: 0L
            return PercentLine(p, speed, parseAriaEta(m.groupValues[4]))
        }
        return null
    }

    fun toBytes(v: Double, unit: String): Long {
        val mult = when (unit.firstOrNull()?.uppercaseChar()) {
            'K' -> 1024.0
            'M' -> 1024.0 * 1024
            'G' -> 1024.0 * 1024 * 1024
            'T' -> 1024.0 * 1024 * 1024 * 1024
            else -> 1.0
        }
        return (v * mult).toLong()
    }

    /** "mm:ss" or "hh:mm:ss" -> seconds; anything else -> -1. */
    fun parseEta(s: String): Long {
        if (s.isBlank()) return -1
        val parts = s.split(':').map { it.toLongOrNull() ?: return -1 }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> -1
        }
    }

    private fun parseAriaEta(s: String): Long {
        if (s.isBlank()) return -1
        var total = 0L
        for (m in ARIA_TOKEN.findAll(s)) {
            val n = m.groupValues[1].toLong()
            total += when (m.groupValues[2]) { "h" -> n * 3600; "m" -> n * 60; else -> n }
        }
        return total
    }
}

enum class Phase { PREPARING, DOWNLOADING, MERGING, CONVERTING }

data class Snapshot(val phase: Phase, val percent: Int, val speedBps: Long, val etaSec: Long)

/**
 * Turns the raw line stream into one stable overall percentage.
 * A video+audio download has TWO streams (each 0..100%), so we weight them to avoid the bar jumping back.
 */
class ProgressTracker {
    private var streams = 1
    private var index = 0
    private var phase = Phase.PREPARING // extraction / connecting, before the first byte
    private var percent = -1
    private var speed = 0L
    private var eta = -1L

    private val convertTags = listOf(
        "[ExtractAudio]", "[VideoConvertor]", "[VideoRemuxer]", "[Fixup", "[EmbedThumbnail]",
        "[Metadata]", "[ThumbnailsConvertor]", "[ModifyChapters]"
    )

    fun onLine(rawLine: String, libraryPercent: Float = -1f): Snapshot {
        val line = rawLine.trim()
        when {
            line.startsWith("[info]") && line.contains("format(s):") -> {
                val ids = line.substringAfter("format(s):").trim().substringBefore(' ')
                streams = ids.split('+').size.coerceAtLeast(1)
            }
            line.startsWith("[download] Destination:") -> {
                index++
                phase = Phase.DOWNLOADING
            }
            line.startsWith("[Merger]") || line.contains("Merging formats") -> {
                phase = Phase.MERGING
                percent = -1
            }
            convertTags.any { line.startsWith(it) } -> {
                phase = Phase.CONVERTING
                percent = -1
            }
            else -> {
                val p = ProgressParser.parse(line)
                val value = p?.percent ?: libraryPercent.takeIf { it in 0f..100f }
                if (value != null && phase == Phase.PREPARING) phase = Phase.DOWNLOADING
                if (value != null && phase == Phase.DOWNLOADING) {
                    val current = maxOf(index, 1) - 1
                    val overall = ((current + value / 100f) / streams) * 100f
                    percent = overall.roundToInt().coerceIn(0, 100)
                    if (p != null) {
                        speed = p.speedBps
                        eta = p.etaSec
                    }
                }
            }
        }
        return Snapshot(phase, percent, if (phase == Phase.DOWNLOADING) speed else 0L, if (phase == Phase.DOWNLOADING) eta else -1L)
    }
}
