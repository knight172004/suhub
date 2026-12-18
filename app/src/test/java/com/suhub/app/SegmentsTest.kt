package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentsTest {

    @Test
    fun splitNeedsRangesCountAndSize() {
        val big = 8L * 1024L * 1024L
        assertTrue(Segments.shouldSplit(big, true, 4))
        assertFalse(Segments.shouldSplit(big, false, 4))
        assertFalse(Segments.shouldSplit(big, true, 1))
        assertFalse(Segments.shouldSplit(1024L, true, 4))
    }

    @Test
    fun planCoversEveryByteExactlyOnce() {
        val total = 10L * 1024L * 1024L
        val segments = Segments.plan(total, 4)
        assertEquals(4, segments.size)
        assertEquals(0L, segments.first().start)
        assertEquals(total - 1L, segments.last().end)
        assertEquals(total, segments.sumOf { it.length })
        segments.zipWithNext().forEach { (a, b) ->
            assertEquals(a.end + 1L, b.start)
        }
        segments.forEachIndexed { index, segment -> assertEquals(index, segment.index) }
    }

    @Test
    fun planShrinksPartsForSmallFiles() {
        val segments = Segments.plan(1024L * 1024L, 8)
        assertEquals(2, segments.size)
        assertEquals(1024L * 1024L, segments.sumOf { it.length })
    }

    @Test
    fun planKeepsOneSegmentBelowTheMinimum() {
        val segments = Segments.plan(100_000L, 4)
        assertEquals(1, segments.size)
        assertEquals(100_000L, segments.first().length)
        assertTrue(Segments.plan(0L, 4).isEmpty())
    }

    @Test
    fun planCapsAtThirtySegments() {
        val total = 64L * 1024L * 1024L
        assertEquals(30, Segments.MAX_SEGMENTS)
        assertEquals(Segments.MAX_SEGMENTS, Segments.plan(total, 64).size)
    }

    @Test
    fun planUsesTheFullRangeUpToThirty() {
        val total = 64L * 1024L * 1024L
        assertEquals(12, Segments.plan(total, 12).size)
        assertEquals(total, Segments.plan(total, 30).sumOf { it.length })
    }

    @Test
    fun resumeOffsetMovesPastDownloadedBytes() {
        val segment = Segment(0, 1000L, 1999L)
        assertEquals(1000L, Segments.nextOffset(segment, 0L))
        assertEquals(1500L, Segments.nextOffset(segment, 500L))
        assertEquals(2000L, Segments.nextOffset(segment, 1000L))
        assertEquals(2000L, Segments.nextOffset(segment, 5000L))
    }

    @Test
    fun rangeHeaderIsInclusive() {
        assertEquals("bytes=0-1023", Segments.rangeHeader(0L, 1023L))
    }

    @Test
    fun contentRangeValuesParse() {
        assertEquals(100L, Segments.totalFromContentRange("bytes 0-99/100"))
        assertEquals(-1L, Segments.totalFromContentRange(null))
        assertEquals(-1L, Segments.totalFromContentRange("bytes 0-99/*"))
        assertEquals(524_288L, Segments.startFromContentRange("bytes 524288-1048575/1048576"))
        assertEquals(-1L, Segments.startFromContentRange("bytes */1048576"))
    }
}
