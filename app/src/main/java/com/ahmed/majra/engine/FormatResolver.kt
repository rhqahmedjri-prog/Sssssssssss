package com.ahmed.majra.engine

/** The concrete choice behind a preset: exact format ids, real quality and an honest size estimate. */
data class Resolved(val selector: String, val quality: Int, val videoId: String?, val estimatedBytes: Long)

data class Chip(val preset: Preset, val resolved: Resolved?)

/**
 * Turns "720p" (a wish) into the real format the video offers.
 * - Quality is the SHORT side, like YouTube labels it (a 1080x1920 phone video is "1080p").
 * - A height preset is shown only when the video really has that quality, so no fake choices.
 * - Nothing is converted/upscaled: we pick the best existing stream up to the chosen height.
 */
object FormatResolver {
    fun quality(f: FormatInfo): Int = if (f.width > 0 && f.height > 0) minOf(f.width, f.height) else f.height

    private fun isH264(f: FormatInfo) = f.vcodec.startsWith("avc1") || f.vcodec.startsWith("h264", ignoreCase = true)
    private fun isAac(f: FormatInfo) = f.acodec.startsWith("mp4a") || f.ext == "m4a"
    private fun audioRate(f: FormatInfo) = if (f.abr > 0) f.abr else f.tbr

    fun resolve(info: MediaInfo, preset: Preset): Resolved? =
        if (preset.audio) resolveAudio(info, preset) else resolveVideo(info, preset)

    private fun resolveVideo(info: MediaInfo, preset: Preset): Resolved? {
        val cap = preset.maxHeight
        val pool = info.formats.filter { it.hasVideo && quality(it) > 0 && (cap == null || quality(it) <= cap) }
        if (pool.isEmpty()) return null
        val mp4Friendly = preset != Preset.BEST_MKV
        var candidates = pool
        if (mp4Friendly) {
            val avc = pool.filter { isH264(it) }
            if (avc.isNotEmpty()) candidates = avc
        }
        val bestQuality = candidates.maxOf { quality(it) }
        val video = candidates.filter { quality(it) == bestQuality }
            .maxWithOrNull(compareBy<FormatInfo>({ it.tbr }, { if (it.ext == "mp4") 1 else 0 })) ?: return null

        val audioPool = info.formats.filter { it.hasAudio && !it.hasVideo }
        val audio = if (video.hasAudio) null else {
            val preferred = if (mp4Friendly) audioPool.filter { isAac(it) }.ifEmpty { audioPool } else audioPool
            preferred.maxByOrNull { audioRate(it) }
        }
        val specific = when {
            video.hasAudio -> video.id
            audio != null -> "${video.id}+${audio.id}/${video.id}+ba/${video.id}"
            else -> "${video.id}+ba/${video.id}"
        }
        val dur = info.durationSec
        val size = Estimator.sizeOf(video, dur) + (audio?.let { Estimator.sizeOf(it, dur) } ?: 0L)
        // The generic selector stays as a safety net if ids change when the link is extracted again.
        return Resolved("$specific/${ArgsBuilder.selector(preset)}", quality(video), video.id, size)
    }

    private fun resolveAudio(info: MediaInfo, preset: Preset): Resolved? {
        val pool = info.formats.filter { it.hasAudio && !it.hasVideo }
        if (pool.isEmpty()) return null
        val candidate = if (preset.mp3) {
            pool.firstOrNull { it.ext == "mp3" } ?: pool.maxByOrNull { audioRate(it) }
        } else {
            pool.filter { it.ext == "m4a" }.ifEmpty { pool }.maxByOrNull { audioRate(it) }
        }
        val best = candidate ?: return null
        val dur = info.durationSec
        val size = when {
            preset.mp3 -> if (best.ext == "mp3") Estimator.sizeOf(best, dur) else Estimator.audioGuess(info, preset)
            else -> if (best.ext == "m4a") Estimator.sizeOf(best, dur) else Estimator.audioGuess(info, preset)
        }
        return Resolved("${best.id}/${ArgsBuilder.selector(preset)}", 0, null, size)
    }

    /** The chips to show: "best" first, then only heights that really exist (and differ), then audio. */
    fun visible(info: MediaInfo): List<Chip> {
        val out = ArrayList<Chip>()
        val seen = HashSet<String>()
        val best = resolve(info, Preset.BEST_MP4)
        out += Chip(Preset.BEST_MP4, best)
        best?.videoId?.let { seen += it }
        for (p in Preset.CAPS) {
            val r = resolve(info, p) ?: continue
            val id = r.videoId ?: continue
            if (r.quality == p.maxHeight && seen.add(id)) out += Chip(p, r)
        }
        out += Chip(Preset.AUDIO_M4A, resolve(info, Preset.AUDIO_M4A))
        out += Chip(Preset.AUDIO_MP3, resolve(info, Preset.AUDIO_MP3))
        return out
    }

    /** The visible chip that gives the user what [wanted] would give (e.g. a saved "720p" on a 576p video). */
    fun effective(info: MediaInfo, wanted: Preset): Preset {
        if (wanted == Preset.BEST_MKV || wanted.audio || wanted == Preset.BEST_MP4) return wanted
        val chips = visible(info)
        if (chips.any { it.preset == wanted }) return wanted
        val id = resolve(info, wanted)?.videoId
        if (id != null) chips.firstOrNull { it.resolved?.videoId == id }?.let { return it.preset }
        return Preset.BEST_MP4
    }
}
