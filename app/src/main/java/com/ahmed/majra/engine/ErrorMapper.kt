package com.ahmed.majra.engine

/** Maps raw yt-dlp / system error text to a stable [ErrorCode]. Pure function, unit tested. */
object ErrorMapper {
    private val DRM = Regex("""\bdrm\b""")

    fun map(raw: String?): ErrorCode {
        if (raw.isNullOrBlank()) return ErrorCode.UNKNOWN
        val t = raw.lowercase().replace('’', '\'').replace('‘', '\'')

        fun has(vararg keys: String) = keys.any { t.contains(it) }

        return when {
            DRM.containsMatchIn(t) || has("widevine") -> ErrorCode.DRM
            has("not a bot") -> ErrorCode.BOT_CHECK
            has("http error 429", "too many requests") -> ErrorCode.BOT_CHECK
            has("private video", "this video is private", "video is private") -> ErrorCode.PRIVATE
            has("age-restricted", "age restricted", "confirm your age", "inappropriate for some users") -> ErrorCode.AGE_RESTRICTED
            has(
                "not available in your country", "geo restrict", "geo-restrict",
                "blocked it in your country", "unavailable in your country", "not made this video available in your country"
            ) -> ErrorCode.GEO_BLOCKED
            has("live event will begin", "premieres in", "this live event", "live stream recording is not available") -> ErrorCode.LIVE_NOT_FINISHED
            has("no space left", "errno 28", "disk full", "enospc", "disk quota") -> ErrorCode.DISK_FULL
            has("file name too long", "errno 36", "filename too long") -> ErrorCode.NAME_TOO_LONG
            has("permission denied", "eacces", "errno 13", "read-only file system") -> ErrorCode.STORAGE_DENIED
            has("unsupported url", "no suitable extractor") -> ErrorCode.UNSUPPORTED_SITE
            has("http error 404", "http error 410", "video unavailable", "this video is not available", "has been removed",
                "no longer available", "has been terminated", "been deleted", "does not exist", "video is unavailable") -> ErrorCode.UNAVAILABLE
            has("login required", "log in", "sign in", "authentication required", "requires login", "use --cookies",
                "rate-limit reached", "empty media response", "checkpoint required", "this content is only available for registered") -> ErrorCode.LOGIN_REQUIRED
            has("timed out", "timeout") -> ErrorCode.TIMEOUT
            has(
                "unable to resolve host", "name or service not known", "temporary failure in name resolution",
                "network is unreachable", "no address associated", "failed to establish a new connection",
                "connection refused", "connection reset", "connection aborted", "urlopen error", "unknownhostexception",
                "no route to host", "broken pipe", "remote end closed connection", "incompleteread", "software caused connection abort"
            ) -> ErrorCode.NO_INTERNET
            has(
                "unable to extract", "signature", "nsig", "http error 403", "requested format is not available",
                "challenge solving failed", "javascript runtime", "js runtime", "player response", "sabr",
                "please report this issue", "make sure you are using the latest version", "unable to download video data"
            ) -> ErrorCode.OUTDATED_ENGINE
            else -> ErrorCode.UNKNOWN
        }
    }
}
