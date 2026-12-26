package com.ahmed.majra.engine

import com.ahmed.majra.util.UrlExtractor

/** Everything needed to build one yt-dlp download command. */
data class DownloadSpec(
    val url: String,
    val tmpDir: String,
    val preset: Preset,
    /** Exact format selector (resolved from the preset, or picked by the user in "More formats"). */
    val customSelector: String?,
    /** The user picked an audio-only format from the list. */
    val customAudioOnly: Boolean,
    val embedMeta: Boolean,
    val speedLimitKb: Int,
    val fragments: Int,
    val useAria2c: Boolean,
    val jsRuntime: Boolean,
    val altClient: Boolean,
    val cookiesFile: String?,
    /** True when [customSelector] was resolved from the preset (so the preset's output rules still apply). */
    val fromPreset: Boolean = false,
    /** Saved info JSON: lets yt-dlp skip extraction (yt-dlp falls back to the page URL by itself if it is stale). */
    val loadInfoJson: String? = null,
    val cacheDir: String? = null
)

/** Builds yt-dlp option lists. Pure Kotlin (no Android) so it can be unit tested. */
object ArgsBuilder {
    const val INFO_SOCKET_TIMEOUT = "15"
    const val MP3_QUALITY = "192K"

    /** Generic selector (used when exact ids are unknown). Prefers H.264 + AAC, then anything, then one muxed file. */
    fun selector(preset: Preset): String = when {
        preset == Preset.BEST_MKV -> "bv*+ba/b"
        preset.audio -> "ba[ext=m4a]/ba/b"
        else -> video(preset.maxHeight)
    }

    private fun video(maxHeight: Int?): String {
        val cap = maxHeight?.let { "[height<=$it]" } ?: ""
        return "bv*$cap[vcodec^=avc1]+ba[ext=m4a]/bv*$cap+ba/b$cap/b"
    }

    fun info(url: String, jsRuntime: Boolean, altClient: Boolean, cookiesFile: String?, cacheDir: String? = null): List<Pair<String, String?>> {
        val o = ArrayList<Pair<String, String?>>()
        o += "--dump-single-json" to null
        o += "--no-playlist" to null
        o += "--flat-playlist" to null
        o += "--skip-download" to null
        o += "--no-warnings" to null
        o += "--socket-timeout" to INFO_SOCKET_TIMEOUT
        if (!cacheDir.isNullOrBlank()) o += "--cache-dir" to cacheDir
        common(o, url, jsRuntime, altClient, cookiesFile)
        return o
    }

    fun download(s: DownloadSpec): List<Pair<String, String?>> {
        val o = ArrayList<Pair<String, String?>>()
        o += "--no-playlist" to null
        o += "--newline" to null
        o += "--no-mtime" to null
        // Constant, ASCII-only temp name. The pretty final name is built by the app (byte-safe) when saving.
        o += "-o" to "${s.tmpDir}/dl.%(ext)s"
        o += "--retries" to "3"
        o += "--fragment-retries" to "5"
        o += "--socket-timeout" to "20"
        o += "--concurrent-fragments" to s.fragments.coerceIn(1, 8).toString()
        if (!s.cacheDir.isNullOrBlank()) o += "--cache-dir" to s.cacheDir
        if (!s.loadInfoJson.isNullOrBlank()) o += "--load-info-json" to s.loadInfoJson
        if (s.speedLimitKb > 0) o += "--limit-rate" to "${s.speedLimitKb}K"
        if (s.useAria2c) {
            o += "--downloader" to "libaria2c.so"
            o += "--downloader-args" to "aria2c:--summary-interval=1 -x 8 -s 8 -k 1M"
        } else if (UrlExtractor.isYoutube(s.url)) {
            o += "--http-chunk-size" to "10M"
        }
        common(o, s.url, s.jsRuntime, s.altClient, s.cookiesFile)
        if (s.embedMeta) o += "--embed-metadata" to null

        val custom = s.customSelector
        val userPicked = custom != null && !s.fromPreset
        if (userPicked) {
            o += "-f" to custom
            if (s.customAudioOnly && s.embedMeta) {
                o += "--embed-thumbnail" to null
                o += "--convert-thumbnails" to "jpg"
            }
        } else if (s.preset.audio) {
            o += "-f" to (custom ?: selector(s.preset))
            o += "-x" to null
            o += "--audio-format" to (if (s.preset.mp3) "mp3" else "m4a")
            if (s.preset.mp3) o += "--audio-quality" to MP3_QUALITY
            if (s.embedMeta) {
                o += "--embed-thumbnail" to null
                o += "--convert-thumbnails" to "jpg"
            }
        } else {
            o += "-f" to (custom ?: selector(s.preset))
            o += "--merge-output-format" to (if (s.preset == Preset.BEST_MKV) "mkv" else "mp4")
        }
        return o
    }

    private fun common(o: MutableList<Pair<String, String?>>, url: String, jsRuntime: Boolean, altClient: Boolean, cookies: String?) {
        if (jsRuntime && UrlExtractor.isYoutube(url)) o += "--js-runtimes" to "quickjs"
        if (altClient && UrlExtractor.isYoutube(url)) o += "--extractor-args" to "youtube:player_client=android_vr,tv"
        if (!cookies.isNullOrBlank()) o += "--cookies" to cookies
    }
}
