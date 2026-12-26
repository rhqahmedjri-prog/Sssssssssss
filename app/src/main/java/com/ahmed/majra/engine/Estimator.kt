package com.ahmed.majra.engine

/** Size estimates shown on the quality chips (and used for the free-space check). */
object Estimator {
    fun sizeOf(f: FormatInfo, durationSec: Long): Long {
        if (f.sizeBytes > 0) return f.sizeBytes
        val rate = if (f.tbr > 0) f.tbr else f.abr
        return if (rate > 0 && durationSec > 0) (rate * 125.0 * durationSec).toLong() else 0L
    }

    /** When the site gives no audio-only stream, audio is extracted from the video: guess by target bitrate. */
    fun audioGuess(info: MediaInfo, preset: Preset): Long {
        val kbps = if (preset.mp3) MP3_KBPS else M4A_KBPS
        return if (info.durationSec > 0) (kbps * 125.0 * info.durationSec).toLong() else 0L
    }

    fun estimate(info: MediaInfo, preset: Preset): Long =
        FormatResolver.resolve(info, preset)?.estimatedBytes
            ?: (if (preset.audio) audioGuess(info, preset) else 0L)

    fun estimateFormat(info: MediaInfo, f: FormatInfo): Long {
        val base = sizeOf(f, info.durationSec)
        if (!(f.hasVideo && !f.hasAudio)) return base
        val audio = info.formats.filter { it.hasAudio && !it.hasVideo }
            .maxByOrNull { if (it.abr > 0) it.abr else it.tbr }
        return base + (audio?.let { sizeOf(it, info.durationSec) } ?: 0L)
    }

    const val MP3_KBPS = 192.0
    const val M4A_KBPS = 128.0
}
