package com.ahmed.majra.util

/** Pure helpers for finding links inside shared / pasted text. */
object UrlExtractor {
    private val URL_REGEX = Regex(
        """(?:https?://|www\.)[^\s<>"'\u200E\u200F\u2066-\u2069]+""",
        RegexOption.IGNORE_CASE
    )
    private val HOST_REGEX = Regex("""^https?://(?:[^/?#@]*@)?([^/:?#]+)""", RegexOption.IGNORE_CASE)
    private const val TRAILING = ".,;:!?)]}>»”’›،؛؟…"

    /** All distinct links in the text, in order of appearance. */
    fun extractAll(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        val out = LinkedHashSet<String>()
        for (m in URL_REGEX.findAll(text)) {
            var u = m.value
            while (u.isNotEmpty() && TRAILING.indexOf(u.last()) >= 0) u = u.dropLast(1)
            if (u.startsWith("www.", ignoreCase = true)) u = "https://$u"
            if (isValid(u)) out.add(u)
        }
        return out.toList()
    }

    /** First link found anywhere inside the text (a bare URL is also fine). */
    fun extractFirst(text: String?): String? = extractAll(text).firstOrNull()

    fun isValid(url: String): Boolean {
        val h = hostOrEmpty(url)
        return h.isNotBlank() && h.contains('.')
    }

    private fun hostOrEmpty(url: String): String = HOST_REGEX.find(url)?.groupValues?.get(1) ?: ""

    /** Host without "www." / "m." prefixes, lower case. */
    fun host(url: String): String = hostOrEmpty(url).lowercase().removePrefix("www.").removePrefix("m.")

    fun isYoutube(url: String): Boolean {
        val h = host(url)
        return h == "youtu.be" || h.endsWith("youtube.com") || h.endsWith("youtube-nocookie.com")
    }
}
