package com.ahmed.majra

import com.ahmed.majra.engine.Phase
import com.ahmed.majra.engine.ProgressParser
import com.ahmed.majra.engine.ProgressTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProgressParserTest {
    @Test fun parsesNormalLine() {
        val p = ProgressParser.parse("[download]  42.3% of   10.00MiB at    1.50MiB/s ETA 00:03")!!
        assertEquals(42.3f, p.percent, 0.01f)
        assertEquals(1_572_864L, p.speedBps)
        assertEquals(3L, p.etaSec)
    }

    @Test fun parsesApproxSizeAndUnknownSpeed() {
        val p = ProgressParser.parse("[download]   5.0% of ~ 100.00MiB at  Unknown B/s ETA Unknown")
        assertNotNull(p)
        assertEquals(5.0f, p!!.percent, 0.01f)
        assertEquals(-1L, p.etaSec)
    }

    @Test fun parsesHourEta() {
        assertEquals(3723L, ProgressParser.parseEta("1:02:03"))
    }

    @Test fun ignoresOtherLines() {
        assertNull(ProgressParser.parse("[download] Destination: /x/dl.f137.mp4"))
        assertNull(ProgressParser.parse("[info] something"))
    }

    @Test fun parsesAriaLine() {
        val p = ProgressParser.parse("[#a1b2c3 1.0MiB/10MiB(10%) CN:8 DL:2.0MiB ETA:4s]")!!
        assertEquals(10f, p.percent, 0.01f)
        assertEquals(2_097_152L, p.speedBps)
        assertEquals(4L, p.etaSec)
    }

    @Test fun twoStreamsGiveOneMonotonicBar() {
        val t = ProgressTracker()
        t.onLine("[info] abc: Downloading 1 format(s): 299+140")
        t.onLine("[download] Destination: /x/dl.f299.mp4")
        val a = t.onLine("[download]  50.0% of 10.00MiB at 1.00MiB/s ETA 00:05")
        assertEquals(25, a.percent)
        t.onLine("[download] 100% of 10.00MiB in 00:10")
        t.onLine("[download] Destination: /x/dl.f140.m4a")
        val b = t.onLine("[download]  50.0% of 2.00MiB at 1.00MiB/s ETA 00:01")
        assertEquals(75, b.percent)
    }

    @Test fun mergingAndConvertingPhases() {
        val t = ProgressTracker()
        val m = t.onLine("[Merger] Merging formats into \"/x/dl.mp4\"")
        assertEquals(Phase.MERGING, m.phase)
        assertEquals(-1, m.percent)
        val c = ProgressTracker().onLine("[ExtractAudio] Destination: /x/dl.mp3")
        assertEquals(Phase.CONVERTING, c.phase)
    }

    @Test fun fallsBackToLibraryPercent() {
        val s = ProgressTracker().onLine("some other output", 33f)
        assertEquals(33, s.percent)
    }

    @Test fun startsInPreparingUntilTheFirstByte() {
        val t = ProgressTracker()
        assertEquals(Phase.PREPARING, t.onLine("[youtube] Extracting URL: https://youtu.be/x").phase)
        assertEquals(-1, t.onLine("[info] Downloading 1 format(s): 18").percent)
        assertEquals(Phase.DOWNLOADING, t.onLine("[download] Destination: /x/dl.mp4").phase)
    }
}
