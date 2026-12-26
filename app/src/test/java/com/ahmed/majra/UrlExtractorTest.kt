package com.ahmed.majra

import com.ahmed.majra.util.UrlExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlExtractorTest {
    @Test fun bareUrl() {
        assertEquals("https://youtu.be/abc123", UrlExtractor.extractFirst("https://youtu.be/abc123"))
    }

    @Test fun urlInsideSharedText() {
        val text = "شوف الفيديو ده 😍 https://www.tiktok.com/@user/video/123?is_from_webapp=1 جامد جدا"
        assertEquals("https://www.tiktok.com/@user/video/123?is_from_webapp=1", UrlExtractor.extractFirst(text))
    }

    @Test fun trailingPunctuationIsRemoved() {
        assertEquals("https://youtu.be/abc", UrlExtractor.extractFirst("look: (https://youtu.be/abc)."))
        assertEquals("https://youtu.be/abc", UrlExtractor.extractFirst("https://youtu.be/abc،"))
    }

    @Test fun wwwWithoutSchemeGetsHttps() {
        assertEquals("https://www.youtube.com/watch?v=1", UrlExtractor.extractFirst("www.youtube.com/watch?v=1"))
    }

    @Test fun multipleLinesAreAllFoundAndDeduplicated() {
        val text = "https://a.com/1\nhttps://b.com/2\nhttps://a.com/1"
        assertEquals(listOf("https://a.com/1", "https://b.com/2"), UrlExtractor.extractAll(text))
    }

    @Test fun noUrl() {
        assertNull(UrlExtractor.extractFirst("hello world"))
        assertNull(UrlExtractor.extractFirst(null))
        assertTrue(UrlExtractor.extractAll("   ").isEmpty())
    }

    @Test fun hostAndYoutubeDetection() {
        assertEquals("youtube.com", UrlExtractor.host("https://m.youtube.com/watch?v=1"))
        assertTrue(UrlExtractor.isYoutube("https://music.youtube.com/watch?v=1"))
        assertTrue(UrlExtractor.isYoutube("https://youtu.be/x"))
        assertFalse(UrlExtractor.isYoutube("https://vimeo.com/1"))
    }
}
