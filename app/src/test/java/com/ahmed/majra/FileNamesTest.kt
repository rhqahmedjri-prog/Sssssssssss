package com.ahmed.majra

import com.ahmed.majra.util.FileNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileNamesTest {
    @Test fun illegalCharactersAreReplaced() {
        assertEquals("a b c d", FileNames.sanitize("a/b:c*d"))
        assertFalse(FileNames.sanitize("what?<is>|this\"").any { it in "\\/:*?\"<>|" })
    }

    @Test fun emptyFallsBack() {
        assertEquals("media", FileNames.sanitize("   ..  "))
        assertEquals("video", FileNames.sanitize(null, "video"))
    }

    @Test fun longArabicIsCutByBytesNotCharacters() {
        val title = "عنوان طويل جدا ".repeat(40)
        val out = FileNames.sanitize(title)
        assertTrue(FileNames.utf8Size(out) <= FileNames.MAX_NAME_BYTES)
        assertTrue(out.isNotEmpty())
    }

    @Test fun emojiIsNeverSplit() {
        val title = "😀".repeat(100) // 4 bytes each
        val cut = FileNames.truncateBytes(title, 10)
        assertEquals("😀😀", cut)
        assertEquals(8, FileNames.utf8Size(cut))
    }

    @Test fun fullNameWithExtensionFitsTheLimit() {
        val name = FileNames.withExt("ا".repeat(500), "mp4")
        assertTrue(FileNames.utf8Size(name) <= FileNames.MAX_NAME_BYTES)
        assertTrue(name.endsWith(".mp4"))
    }

    @Test fun extensionIsCleaned() {
        assertEquals("x.mp4", FileNames.withExt("x", "MP4"))
        assertEquals("x.bin", FileNames.withExt("x", "../"))
    }
}
