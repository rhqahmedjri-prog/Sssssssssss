package com.ahmed.majra.engine

/** Rough download-size estimates shown on the preset chips (and used for the free-space check). */
object Estimator {
    private fun sizeOf(f: FormatInfo, durationSec: Long): Long {
        if (f.sizeBytes > 0) return f.sizeBytes
        val rate = if (f.tbr > 0) f.tbr else f.abr
        return if (rate > 0 && durationSec > 0) (rate * 125.0 * durationSec).toLong() else 0L
    }

    private fun bestAudio(info: MediaInfo): FormatInfo? =
        info.formats.filter { it.hasAudio && !it.hasVideo }
            .maxByOrNull { if (it.abr > 0) it.abr else it.tbr }

    fun estimate(info: MediaInfo, preset: Preset): Long {
        val dur = info.durationSec
        if (preset.audio) {
            if (preset.mp3) return if (dur > 0) (245.0 * 125.0 * dur).toLong() else 0L
            return bestAudio(info)?.let { sizeOf(it, dur) } ?: 0L
        }
        val cap = preset.maxHeight ?: Int.MAX_VALUE
        val video = info.formats
            .filter { it.hasVideo && !it.hasAudio && it.height in 1..cap }
            .maxWithOrNull(compareBy<FormatInfo>({ it.height }, { it.tbr }))
        if (video != null) {
            return sizeOf(video, dur) + (bestAudio(info)?.let { sizeOf(it, dur) } ?: 0L)
        }
        val muxed = info.formats
            .filter { it.hasVideo && it.hasAudio && it.height <= cap }
            .maxByOrNull { it.height }
        return muxed?.let { sizeOf(it, dur) } ?: 0L
    }

    fun estimateFormat(info: MediaInfo, f: FormatInfo): Long {
        val base = sizeOf(f, info.durationSec)
        return if (f.hasVideo && !f.hasAudio) base + (bestAudio(info)?.let { sizeOf(it, info.durationSec) } ?: 0L) else base
    }
}
