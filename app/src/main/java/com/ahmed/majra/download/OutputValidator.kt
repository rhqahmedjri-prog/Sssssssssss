package com.ahmed.majra.download

import com.ahmed.majra.engine.ErrorCode
import java.io.File

/** Decides whether a finished yt-dlp run really produced a usable media file. */
object OutputValidator {
    val MEDIA_EXT = setOf(
        "mp4", "m4a", "mp3", "mkv", "webm", "opus", "ogg", "oga", "aac", "flac", "wav",
        "mov", "m4v", "3gp", "ts", "mpg", "flv"
    )
    val AUDIO_EXT = setOf("m4a", "mp3", "opus", "ogg", "oga", "aac", "flac", "wav", "webm")
    private const val MIN_BYTES = 1024L

    fun pickOutput(dir: File): File? =
        dir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("dl.") && it.extension.lowercase() in MEDIA_EXT && it.length() > 0 }
            ?.maxByOrNull { it.length() }

    /** null = OK, otherwise the error to report. */
    fun validate(f: File, wantAudio: Boolean): ErrorCode? {
        if (!f.exists() || f.length() < MIN_BYTES) return ErrorCode.OUTPUT_INVALID
        if (wantAudio && f.extension.lowercase() !in AUDIO_EXT) return ErrorCode.OUTPUT_INVALID
        return if (looksLikeText(f)) ErrorCode.OUTPUT_INVALID else null
    }

    /** HTML / JSON error pages saved with a media extension (the old app's bug) start with '<' or '{'. */
    private fun looksLikeText(f: File): Boolean = try {
        val buf = ByteArray(256)
        val n = f.inputStream().use { it.read(buf) }
        if (n <= 0) true else {
            val head = String(buf, 0, n, Charsets.ISO_8859_1).trimStart()
            head.startsWith("<") || head.startsWith("{") || head.startsWith("[")
        }
    } catch (e: Exception) {
        true
    }
}
