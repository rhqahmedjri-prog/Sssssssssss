package com.ahmed.majra.engine

/** One-tap quality presets shown first in the options sheet. */
enum class Preset(val id: String, val maxHeight: Int?, val audio: Boolean, val mp3: Boolean = false) {
    BEST_MP4("best_mp4", null, false),
    P1080("p1080", 1080, false),
    P720("p720", 720, false),
    P480("p480", 480, false),
    P360("p360", 360, false),
    P240("p240", 240, false),
    P144("p144", 144, false),
    AUDIO_M4A("audio_m4a", null, true),
    AUDIO_MP3("audio_mp3", null, true, true),
    BEST_MKV("best_mkv", null, false);

    companion object {
        /** The six presets shown as the first row. BEST_MKV lives under "More formats". */
        val MAIN = listOf(BEST_MP4, P1080, P720, P480, P360, P240, P144, AUDIO_M4A, AUDIO_MP3)
        /** Height-capped presets. Shown only when the video really has that exact quality. */
        val CAPS = listOf(P1080, P720, P480, P360, P240, P144)
        fun fromId(id: String?, default: Preset = P720): Preset = entries.firstOrNull { it.id == id } ?: default
    }
}

data class FormatInfo(
    val id: String,
    val ext: String,
    val width: Int,
    val height: Int,
    val fps: Double,
    val vcodec: String,
    val acodec: String,
    val tbr: Double,
    val abr: Double,
    val sizeBytes: Long,
    val note: String,
    val protocol: String
) {
    /** Missing codec info is treated as "present" (generic sites usually give muxed files). */
    val hasVideo: Boolean get() = vcodec != "none"
    val hasAudio: Boolean get() = acodec != "none"
}

data class MediaInfo(
    val url: String,
    val webUrl: String,
    val title: String,
    val uploader: String?,
    val thumbnail: String?,
    val durationSec: Long,
    val site: String,
    val isLive: Boolean,
    val isPlaylist: Boolean,
    val directHttp: Boolean,
    val formats: List<FormatInfo>,
    /** Raw yt-dlp JSON saved on disk, so the download can start without extracting the link again. */
    val infoFile: String? = null
)

enum class SuggestedAction { NONE, RETRY, UPDATE_ENGINE, COOKIES, FREE_SPACE, OPEN_SETTINGS }

enum class ErrorCode(val action: SuggestedAction, val autoRetry: Boolean = false) {
    UNSUPPORTED_SITE(SuggestedAction.NONE),
    PRIVATE(SuggestedAction.COOKIES),
    LOGIN_REQUIRED(SuggestedAction.COOKIES),
    AGE_RESTRICTED(SuggestedAction.COOKIES),
    GEO_BLOCKED(SuggestedAction.NONE),
    LIVE_NOT_FINISHED(SuggestedAction.NONE),
    BOT_CHECK(SuggestedAction.UPDATE_ENGINE),
    NO_INTERNET(SuggestedAction.RETRY, autoRetry = true),
    TIMEOUT(SuggestedAction.RETRY, autoRetry = true),
    DISK_FULL(SuggestedAction.FREE_SPACE),
    NAME_TOO_LONG(SuggestedAction.RETRY),
    STORAGE_DENIED(SuggestedAction.OPEN_SETTINGS),
    DRM(SuggestedAction.NONE),
    UNAVAILABLE(SuggestedAction.NONE),
    PLAYLIST_NOT_SUPPORTED(SuggestedAction.NONE),
    OUTDATED_ENGINE(SuggestedAction.UPDATE_ENGINE),
    ENGINE_INIT(SuggestedAction.RETRY),
    OUTPUT_INVALID(SuggestedAction.RETRY),
    UNKNOWN(SuggestedAction.RETRY);
}

/** Engine / storage failure with a stable code (for localized UI) and raw text (for "copy details"). */
class EngineException(val code: ErrorCode, val technical: String) : Exception(technical)
