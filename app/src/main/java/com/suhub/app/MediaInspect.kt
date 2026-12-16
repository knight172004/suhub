package com.suhub.app

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File

data class MediaInfo(
    val title: String,
    val container: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fps: Float,
    val bitrate: Int,
    val videoCodec: String,
    val audioCodec: String,
    val audioTracks: Int,
    val subtitleTracks: Int,
    val subtitleLangs: List<String>,
    val sizeBytes: Long,
    val tracks: List<String>
)

/** Reads a downloaded file's container, streams, codecs and bitrates from Android's extractors. */
object MediaInspect {
    fun inspect(context: Context, uriStr: String): MediaInfo? {
        val retriever = MediaMetadataRetriever()
        val extractor = MediaExtractor()
        return try {
            val uri = Uri.parse(uriStr)
            if (uriStr.startsWith("/")) {
                retriever.setDataSource(uriStr)
                extractor.setDataSource(uriStr, null)
            } else {
                retriever.setDataSource(context, uri)
                extractor.setDataSource(context, uri, null)
            }
            val duration =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            var width =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            var height =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rotation == 90 || rotation == 270) {
                val swap = width
                width = height
                height = swap
            }
            val container = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
            var fps = 0f
            try {
                val rate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                    ?.toFloatOrNull() ?: 0f
                if (rate > 0f) fps = rate
            } catch (_: Throwable) {
            }
            var totalBitrate =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            var videoCodec = ""
            var audioCodec = ""
            var videoBitrate = 0
            var audioTracks = 0
            var subtitleTracks = 0
            val subLangs = ArrayList<String>()
            val tracks = ArrayList<String>()
            val count = extractor.trackCount
            for (i in 0 until count) {
                val format = try {
                    extractor.getTrackFormat(i)
                } catch (_: Throwable) {
                    continue
                }
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                val lang = if (format.containsKey(MediaFormat.KEY_LANGUAGE)) {
                    format.getString(MediaFormat.KEY_LANGUAGE).orEmpty()
                } else {
                    ""
                }
                val bitrate = if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                    format.getInteger(MediaFormat.KEY_BIT_RATE)
                } else {
                    0
                }
                val w = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
                val h = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
                when {
                    mime.startsWith("video/") -> {
                        videoCodec = codecName(mime)
                        if (bitrate > 0) videoBitrate = bitrate
                        if (width == 0 && w > 0) width = w
                        if (height == 0 && h > 0) height = h
                        tracks.add(
                            "Video: " + videoCodec + " " + w + "x" + h +
                                (if (bitrate > 0) " " + bitrate / 1000 + " kbps" else "")
                        )
                    }
                    mime.startsWith("audio/") -> {
                        audioTracks++
                        if (audioCodec.isEmpty()) audioCodec = codecName(mime)
                        tracks.add(
                            "Audio: " + codecName(mime) +
                                (if (bitrate > 0) " " + bitrate / 1000 + " kbps" else "") +
                                (if (lang.isNotBlank()) " [" + lang + "]" else "")
                        )
                    }
                    mime.startsWith("text/") || mime.contains("subtitle") || mime.contains("cea") ||
                        mime.contains("tx3g") -> {
                        subtitleTracks++
                        if (lang.isNotBlank() && !subLangs.contains(lang)) subLangs.add(lang)
                        tracks.add("Subtitle: " + mime + (if (lang.isNotBlank()) " [" + lang + "]" else ""))
                    }
                    else -> tracks.add(mime)
                }
            }
            if (fps <= 0f && duration > 0L) {
                val frames = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
                    ?.toLongOrNull() ?: 0L
                if (frames > 0L) fps = (frames * 1000f) / duration
            }
            if (totalBitrate <= 0) totalBitrate = videoBitrate
            val size = if (uriStr.startsWith("/")) {
                File(uriStr).length()
            } else {
                try {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
                } catch (_: Throwable) {
                    0L
                }
            }
            MediaInfo(
                title = title,
                container = container,
                durationMs = duration,
                width = width,
                height = height,
                fps = fps,
                bitrate = totalBitrate,
                videoCodec = videoCodec,
                audioCodec = audioCodec,
                audioTracks = audioTracks,
                subtitleTracks = subtitleTracks,
                subtitleLangs = subLangs,
                sizeBytes = size,
                tracks = tracks
            )
        } catch (_: Throwable) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
            try {
                extractor.release()
            } catch (_: Throwable) {
            }
        }
    }

    fun codecName(mime: String): String = when (mime.lowercase()) {
        "video/avc" -> "H.264"
        "video/hevc" -> "H.265"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/x-vnd.on2.vp8" -> "VP8"
        "video/av01" -> "AV1"
        "video/mp4v-es" -> "MPEG-4"
        "audio/mp4a-latm" -> "AAC"
        "audio/mpeg" -> "MP3"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/flac" -> "FLAC"
        "audio/ac3" -> "AC3"
        "audio/eac3" -> "EAC3"
        "audio/raw" -> "PCM"
        else -> mime
    }
}
