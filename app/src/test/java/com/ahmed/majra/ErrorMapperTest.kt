package com.ahmed.majra

import com.ahmed.majra.engine.ErrorCode
import com.ahmed.majra.engine.ErrorMapper
import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorMapperTest {
    private fun m(s: String) = ErrorMapper.map(s)

    @Test fun botCheck() {
        assertEquals(ErrorCode.BOT_CHECK, m("ERROR: [youtube] abc: Sign in to confirm you’re not a bot"))
        assertEquals(ErrorCode.BOT_CHECK, m("HTTP Error 429: Too Many Requests"))
    }

    @Test fun privateAndLogin() {
        assertEquals(ErrorCode.PRIVATE, m("ERROR: Private video. Sign in if you've been granted access"))
        assertEquals(ErrorCode.LOGIN_REQUIRED, m("ERROR: [Instagram] x: Login required"))
        assertEquals(ErrorCode.LOGIN_REQUIRED, m("ERROR: rate-limit reached or login required"))
    }

    @Test fun ageGeoLive() {
        assertEquals(ErrorCode.AGE_RESTRICTED, m("Sign in to confirm your age. This video may be inappropriate for some users."))
        assertEquals(ErrorCode.GEO_BLOCKED, m("The uploader has not made this video available in your country"))
        assertEquals(ErrorCode.LIVE_NOT_FINISHED, m("ERROR: This live event will begin in 2 hours."))
    }

    @Test fun drm() {
        assertEquals(ErrorCode.DRM, m("ERROR: The video is DRM protected"))
    }

    @Test fun unsupportedAndUnavailable() {
        assertEquals(ErrorCode.UNSUPPORTED_SITE, m("ERROR: Unsupported URL: https://example.com/x"))
        assertEquals(ErrorCode.UNAVAILABLE, m("ERROR: Video unavailable"))
        assertEquals(ErrorCode.UNAVAILABLE, m("HTTP Error 404: Not Found"))
    }

    @Test fun networkAndTimeout() {
        assertEquals(ErrorCode.NO_INTERNET, m("<urlopen error [Errno -2] Name or service not known>"))
        assertEquals(ErrorCode.NO_INTERNET, m("java.net.UnknownHostException: Unable to resolve host"))
        assertEquals(ErrorCode.TIMEOUT, m("The read operation timed out"))
    }

    @Test fun storage() {
        assertEquals(ErrorCode.DISK_FULL, m("OSError: [Errno 28] No space left on device"))
        assertEquals(ErrorCode.NAME_TOO_LONG, m("OSError: [Errno 36] File name too long"))
        assertEquals(ErrorCode.STORAGE_DENIED, m("PermissionError: [Errno 13] Permission denied"))
    }

    @Test fun outdatedEngine() {
        assertEquals(ErrorCode.OUTDATED_ENGINE, m("ERROR: Unable to extract uploader id; please report this issue"))
        assertEquals(ErrorCode.OUTDATED_ENGINE, m("ERROR: Requested format is not available"))
        assertEquals(ErrorCode.OUTDATED_ENGINE, m("HTTP Error 403: Forbidden"))
    }

    @Test fun unknownAndEmpty() {
        assertEquals(ErrorCode.UNKNOWN, m("something weird"))
        assertEquals(ErrorCode.UNKNOWN, ErrorMapper.map(null))
        assertEquals(ErrorCode.UNKNOWN, ErrorMapper.map(""))
    }
}
