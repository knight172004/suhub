package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferTest {

    @Test
    fun speedIsMeasuredOverTheTrailingWindow() {
        val points = listOf(
            Transfer.Point(0L, 0L),
            Transfer.Point(1000L, 1000L),
            Transfer.Point(2000L, 3000L)
        )
        assertEquals(1500L, Transfer.speedBps(points))
    }

    @Test
    fun oldPointsFallOutOfTheWindow() {
        val points = listOf(
            Transfer.Point(0L, 0L),
            Transfer.Point(10_000L, 1000L),
            Transfer.Point(11_000L, 3000L)
        )
        assertEquals(2000L, Transfer.speedBps(points))
    }

    @Test
    fun speedIsZeroWithOnePointOrNoProgress() {
        assertEquals(0L, Transfer.speedBps(emptyList()))
        assertEquals(0L, Transfer.speedBps(listOf(Transfer.Point(0L, 100L))))
        assertEquals(
            0L,
            Transfer.speedBps(listOf(Transfer.Point(0L, 100L), Transfer.Point(1000L, 100L)))
        )
    }

    @Test
    fun etaNeedsTotalDoneAndSpeed() {
        assertEquals(6L, Transfer.etaSeconds(1000L, 400L, 100L))
        assertEquals(-1L, Transfer.etaSeconds(0L, 400L, 100L))
        assertEquals(-1L, Transfer.etaSeconds(1000L, 0L, 100L))
        assertEquals(-1L, Transfer.etaSeconds(1000L, 400L, 0L))
        assertEquals(0L, Transfer.etaSeconds(1000L, 1000L, 100L))
    }

    @Test
    fun meterReportsRollingSpeedAndEta() {
        val meter = ProgressMeter(5000L)
        val first = meter.snapshot(0L, 0L)
        assertEquals(0L, first.bps)
        val second = meter.snapshot(1000L, 1000L)
        assertEquals(1000L, second.bps)
        assertEquals(4L, second.etaSeconds)
    }

    @Test
    fun rollingBpsAveragesTheLastFewSamples() {
        assertEquals(0L, Transfer.rollingBps(emptyList()))
        assertEquals(200L, Transfer.rollingBps(listOf(100L, 200L, 300L)))
        assertEquals(400L, Transfer.rollingBps(listOf(100L, 200L, 300L, 400L, 500L, 600L)))
    }

    @Test
    fun samplesStayCapped() {
        var samples = emptyList<Long>()
        repeat(Transfer.MAX_SAMPLES + 5) { index ->
            samples = Transfer.pushSample(samples, (index + 1).toLong())
        }
        assertEquals(Transfer.MAX_SAMPLES, samples.size)
        assertEquals((Transfer.MAX_SAMPLES + 5).toLong(), samples.last())
    }

    @Test
    fun speedLabelsParseIntoBytesPerSecond() {
        assertEquals(1_258_291L, Transfer.bpsFromLabel("1.2MiB/s"))
        assertEquals(870_400L, Transfer.bpsFromLabel("850KiB/s"))
        assertEquals(2_097_152L, Transfer.bpsFromLabel("2.00MB/s"))
        assertEquals(0L, Transfer.bpsFromLabel(""))
        assertEquals(0L, Transfer.bpsFromLabel("fast"))
    }

    @Test
    fun rateFormatsHumanReadableSpeeds() {
        assertEquals("", Transfer.rate(0L))
        assertEquals("1.0 MB/s", Transfer.rate(1024L * 1024L))
        assertEquals("500 KB/s", Transfer.rate(500L * 1024L))
    }
}
