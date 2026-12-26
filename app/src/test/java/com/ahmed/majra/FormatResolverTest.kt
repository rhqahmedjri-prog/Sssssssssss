package com.ahmed.majra

import com.ahmed.majra.engine.FormatInfo
import com.ahmed.majra.engine.FormatResolver
import com.ahmed.majra.engine.MediaInfo
import com.ahmed.majra.engine.Preset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatResolverTest {
    private fun f(
        id: String, ext: String, w: Int, h: Int, v: String, a: String,
        tbr: Double = 0.0, abr: Double = 0.0, size: Long = 0L
    ) = FormatInfo(id, ext, w, h, 0.0, v, a, tbr, abr, size, "", "https")

    private fun info(vararg fs: FormatInfo, dur: Long = 100) =
        MediaInfo("https://x/1", "https://x/1", "t", null, null, dur, "x", false, false, true, fs.toList())

    /** Like the TikTok video from the field test: one real video quality, one audio file. */
    private val tiktok = info(
        f("h264_a", "mp4", 576, 1024, "h264", "aac", tbr = 1000.0),
        f("watermarked", "mp4", 576, 1024, "h264", "aac", tbr = 900.0),
        f("audio", "mp3", 0, 0, "none", "mp3", abr = 128.0)
    )

    private val youtube = info(
        f("137", "mp4", 1920, 1080, "avc1.640028", "none", tbr = 4000.0),
        f("136", "mp4", 1280, 720, "avc1.4d401f", "none", tbr = 2000.0),
        f("135", "mp4", 854, 480, "avc1.4d401e", "none", tbr = 1000.0),
        f("134", "mp4", 640, 360, "avc1.4d401e", "none", tbr = 500.0),
        f("248", "webm", 1920, 1080, "vp9", "none", tbr = 2500.0),
        f("401", "mp4", 3840, 2160, "av01.0.12M.08", "none", tbr = 9000.0),
        f("140", "m4a", 0, 0, "none", "mp4a.40.2", abr = 128.0),
        f("251", "webm", 0, 0, "none", "opus", abr = 130.0)
    )

    @Test fun qualityIsTheShortSide() {
        assertEquals(1080, FormatResolver.quality(f("x", "mp4", 1080, 1920, "avc1", "aac")))
        assertEquals(576, FormatResolver.quality(f("x", "mp4", 576, 1024, "avc1", "aac")))
        assertEquals(720, FormatResolver.quality(f("x", "mp4", 0, 720, "avc1", "aac")))
    }

    @Test fun onlyRealQualitiesAreOffered() {
        val presets = FormatResolver.visible(tiktok).map { it.preset }
        assertEquals(listOf(Preset.BEST_MP4, Preset.AUDIO_M4A, Preset.AUDIO_MP3), presets)
        val best = FormatResolver.resolve(tiktok, Preset.BEST_MP4)!!
        assertEquals(576, best.quality)
        assertTrue(best.selector.startsWith("h264_a/"))
    }

    @Test fun youtubeStyleListHidesDuplicatesAndMissingHeights() {
        val presets = FormatResolver.visible(youtube).map { it.preset }
        assertEquals(
            listOf(Preset.BEST_MP4, Preset.P720, Preset.P480, Preset.P360, Preset.AUDIO_M4A, Preset.AUDIO_MP3),
            presets
        )
    }

    @Test fun bestMp4PrefersH264AndAac() {
        val best = FormatResolver.resolve(youtube, Preset.BEST_MP4)!!
        assertEquals(1080, best.quality)
        assertTrue(best.selector.startsWith("137+140/137+ba/137/"))
    }

    @Test fun bestMkvTakesTheHighestQuality() {
        val r = FormatResolver.resolve(youtube, Preset.BEST_MKV)!!
        assertEquals(2160, r.quality)
        assertTrue(r.selector.startsWith("401+251/"))
    }

    @Test fun savedPresetMapsToWhatTheVideoReallyHas() {
        assertEquals(Preset.BEST_MP4, FormatResolver.effective(tiktok, Preset.P720))
        assertEquals(Preset.BEST_MP4, FormatResolver.effective(youtube, Preset.P1080))
        assertEquals(Preset.P720, FormatResolver.effective(youtube, Preset.P720))
        assertEquals(Preset.BEST_MP4, FormatResolver.effective(youtube, Preset.P240))
        assertEquals(Preset.AUDIO_MP3, FormatResolver.effective(youtube, Preset.AUDIO_MP3))
    }

    @Test fun audioSizesFollowTheRealSource() {
        // m4a source: no conversion, real size (128 kbit/s * 100 s)
        assertEquals(1_600_000L, FormatResolver.resolve(youtube, Preset.AUDIO_M4A)!!.estimatedBytes)
        // opus source -> mp3 at 192k
        assertEquals(2_400_000L, FormatResolver.resolve(youtube, Preset.AUDIO_MP3)!!.estimatedBytes)
        // mp3 source -> kept as is
        assertEquals(1_600_000L, FormatResolver.resolve(tiktok, Preset.AUDIO_MP3)!!.estimatedBytes)
    }

    @Test fun siteWithoutFormatListFallsBackToGenericSelectors() {
        val bare = info()
        assertEquals(null, FormatResolver.resolve(bare, Preset.BEST_MP4))
        val chips = FormatResolver.visible(bare)
        assertNotNull(chips.firstOrNull { it.preset == Preset.BEST_MP4 })
        assertEquals(Preset.BEST_MP4, FormatResolver.effective(bare, Preset.P720))
    }
}
