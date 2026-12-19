package com.suhub.app

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Remuxes joined HLS streams into one MP4 with the platform muxer: takes one video track and
 * one audio track across the inputs (video segments plus an optional separate audio playlist),
 * interleaves samples by presentation time and writes them in order. Returns false when the
 * platform muxer cannot take the stream, so the caller can fall back to the joined TS file.
 */
object MediaRemux {
    private const val BUFFER_BYTES = 4 * 1024 * 1024

    private class TrackFeed(
        val extractor: MediaExtractor,
        val outTrack: Int,
        val buffer: ByteBuffer,
        val info: MediaCodec.BufferInfo
    ) {
        var done: Boolean = false
    }

    fun toMp4(inputs: List<File>, outFile: File): Boolean {
        if (inputs.isEmpty()) return false
        val feeds = ArrayList<TrackFeed>()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            if (outFile.exists()) outFile.delete()
            val m = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            var hasVideo = false
            var hasAudio = false
            for (file in inputs) {
                val probe = MediaExtractor()
                val mimes = ArrayList<String>()
                try {
                    probe.setDataSource(file.absolutePath)
                    for (i in 0 until probe.trackCount) {
                        mimes.add(probe.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty())
                    }
                } finally {
                    try {
                        probe.release()
                    } catch (_: Throwable) {
                    }
                }
                for (i in mimes.indices) {
                    val mime = mimes[i]
                    val isVideo = mime.startsWith("video/")
                    val isAudio = mime.startsWith("audio/")
                    if (!isVideo && !isAudio) continue
                    if (isVideo && hasVideo) continue
                    if (isAudio && hasAudio) continue
                    val ex = MediaExtractor()
                    ex.setDataSource(file.absolutePath)
                    ex.selectTrack(i)
                    val format = ex.getTrackFormat(i)
                    val outTrack = m.addTrack(format)
                    feeds.add(TrackFeed(ex, outTrack, ByteBuffer.allocate(BUFFER_BYTES), MediaCodec.BufferInfo()))
                    if (isVideo) hasVideo = true else hasAudio = true
                }
            }
            if (feeds.isEmpty()) return false
            m.start()
            started = true
            while (true) {
                var next: TrackFeed? = null
                var bestTime = Long.MAX_VALUE
                for (feed in feeds) {
                    if (feed.done) continue
                    val t = feed.extractor.sampleTime
                    if (t < 0L) {
                        feed.done = true
                        continue
                    }
                    if (t < bestTime) {
                        bestTime = t
                        next = feed
                    }
                }
                val active = next ?: break
                val buffer = active.buffer
                buffer.clear()
                val size = active.extractor.readSampleData(buffer, 0)
                if (size < 0) {
                    active.done = true
                    continue
                }
                val flags = if ((active.extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }
                active.info.set(0, size, active.extractor.sampleTime, flags)
                m.writeSampleData(active.outTrack, buffer, active.info)
                active.extractor.advance()
            }
            m.stop()
            started = false
            return outFile.length() > 0L
        } catch (_: Throwable) {
            try {
                if (started) muxer?.stop()
            } catch (_: Throwable) {
            }
            try {
                if (outFile.exists()) outFile.delete()
            } catch (_: Throwable) {
            }
            return false
        } finally {
            for (feed in feeds) {
                try {
                    feed.extractor.release()
                } catch (_: Throwable) {
                }
            }
            try {
                muxer?.release()
            } catch (_: Throwable) {
            }
        }
    }
}
