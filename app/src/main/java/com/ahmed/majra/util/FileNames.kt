package com.ahmed.majra.util

/** File-name safety. Limits are in BYTES (UTF-8), not characters: Arabic = 2 bytes, emoji = 4 bytes. */
object FileNames {
    /** Android/ext4 limit is 255 bytes for the whole name; we stay well below it. */
    const val MAX_NAME_BYTES = 200

    private val ILLEGAL = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F\u200E\u200F\u202A-\u202E\u2066-\u2069]""")
    private val SPACES = Regex("""\s+""")

    fun sanitize(title: String?, fallback: String = "media", maxBytes: Int = MAX_NAME_BYTES): String {
        var s = (title ?: "").replace(ILLEGAL, " ").replace(SPACES, " ").trim().trim('.', ' ')
        if (s.isEmpty()) s = fallback
        s = truncateBytes(s, maxBytes).trim().trim('.', ' ')
        return s.ifEmpty { fallback }
    }

    /** Cuts the string so its UTF-8 size is <= maxBytes, never splitting a character (or emoji pair). */
    fun truncateBytes(s: String, maxBytes: Int): String {
        var bytes = 0
        var end = 0
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val b = when {
                cp < 0x80 -> 1
                cp < 0x800 -> 2
                cp < 0x10000 -> 3
                else -> 4
            }
            if (bytes + b > maxBytes) break
            bytes += b
            i += Character.charCount(cp)
            end = i
        }
        return s.substring(0, end)
    }

    fun utf8Size(s: String): Int = s.toByteArray(Charsets.UTF_8).size

    fun cleanExt(ext: String): String = ext.lowercase().filter { it.isLetterOrDigit() }.take(8).ifEmpty { "bin" }

    /** "<sanitized title>.<ext>" where the whole name is <= MAX_NAME_BYTES bytes. */
    fun withExt(title: String?, ext: String, fallback: String = "media"): String {
        val e = cleanExt(ext)
        return sanitize(title, fallback, MAX_NAME_BYTES - e.length - 1) + "." + e
    }
}
