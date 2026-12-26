package com.ahmed.majra

import com.ahmed.majra.engine.ArgsBuilder
import com.ahmed.majra.engine.DownloadSpec
import com.ahmed.majra.engine.Preset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArgsBuilderTest {
    private fun spec(
        preset: Preset = Preset.P720,
        url: String = "https://vimeo.com/1",
        speed: Int = 0,
        aria: Boolean = false,
        embed: Boolean = true,
        custom: String? = null
    ) = DownloadSpec(url, "/tmp/1", preset, custom, false, embed, speed, 4, aria, true, false, null)

    private fun Map<String, String?>.has(k: String) = containsKey(k)

    private fun opts(s: DownloadSpec) = ArgsBuilder.download(s).toMap()

    @Test fun videoPresetUsesHeightCapAndMp4() {
        val o = opts(spec(Preset.P720))
        assertTrue(o.getValue("-f")!!.contains("height<=720"))
        assertEquals("mp4", o["--merge-output-format"])
        assertTrue(o.has("--no-playlist"))
        assertEquals("/tmp/1/dl.%(ext)s", o["-o"])
    }

    @Test fun audioPresetExtractsAndEmbedsCover() {
        val o = opts(spec(Preset.AUDIO_MP3))
        assertTrue(o.has("-x"))
        assertEquals("mp3", o["--audio-format"])
        assertTrue(o.has("--embed-thumbnail"))
        assertFalse(o.has("--merge-output-format"))
    }

    @Test fun embedCanBeTurnedOff() {
        val o = opts(spec(Preset.AUDIO_M4A, embed = false))
        assertFalse(o.has("--embed-thumbnail"))
        assertFalse(o.has("--embed-metadata"))
    }

    @Test fun speedLimitIsReallyPassed() {
        assertEquals("512K", opts(spec(speed = 512))["--limit-rate"])
        assertNull(opts(spec(speed = 0))["--limit-rate"])
    }

    @Test fun aria2OnlyWhenRequested() {
        assertEquals("libaria2c.so", opts(spec(aria = true))["--downloader"])
        assertFalse(opts(spec(aria = false)).has("--downloader"))
    }

    @Test fun youtubeGetsChunkSizeAndJsRuntime() {
        val o = opts(spec(url = "https://www.youtube.com/watch?v=1"))
        assertEquals("10M", o["--http-chunk-size"])
        assertEquals("quickjs", o["--js-runtimes"])
        assertFalse(opts(spec(url = "https://vimeo.com/1")).has("--js-runtimes"))
    }

    @Test fun customSelectorWins() {
        val o = opts(spec(custom = "137+140"))
        assertEquals("137+140", o["-f"])
        assertFalse(o.has("--merge-output-format"))
    }

    @Test fun infoRequestIsLightweight() {
        val o = ArgsBuilder.info("https://youtu.be/1", true, false, null).toMap()
        assertTrue(o.has("--dump-single-json"))
        assertTrue(o.has("--no-playlist"))
        assertTrue(o.has("--flat-playlist"))
        assertTrue(o.has("--skip-download"))
    }

    @Test fun resolvedVideoPresetKeepsMergeRules() {
        val o = opts(spec(Preset.P720, custom = "136+140/x").copy(fromPreset = true))
        assertEquals("136+140/x", o["-f"])
        assertEquals("mp4", o["--merge-output-format"])
    }

    @Test fun resolvedAudioPresetStillExtracts() {
        val o = opts(spec(Preset.AUDIO_MP3, custom = "140/ba").copy(fromPreset = true))
        assertEquals("140/ba", o["-f"])
        assertTrue(o.has("-x"))
        assertEquals("mp3", o["--audio-format"])
        assertEquals("192K", o["--audio-quality"])
    }

    @Test fun savedInfoJsonAndCacheDirArePassed() {
        val o = opts(spec().copy(loadInfoJson = "/tmp/1/info.json", cacheDir = "/c"))
        assertEquals("/tmp/1/info.json", o["--load-info-json"])
        assertEquals("/c", o["--cache-dir"])
        assertFalse(opts(spec()).has("--load-info-json"))
    }

    @Test fun newHeightPresetsHaveSelectors() {
        assertTrue(ArgsBuilder.selector(Preset.P144).contains("height<=144"))
        assertTrue(ArgsBuilder.selector(Preset.P360).contains("height<=360"))
    }
}
