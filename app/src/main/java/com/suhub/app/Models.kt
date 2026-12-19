package com.suhub.app

enum class Mode { VIDEO, AUDIO }

/**
 * Which download system a task belongs to. The browser has its own lane: its own queue, its own
 * list and its own state, run by the Suhub engine; the app lane is yt-dlp for Home and pasted
 * links. The two lanes never share a queue and never move a task between them, and both save
 * finished files into the same library.
 */
enum class Lane(val id: String, val parallel: Int) {
    APP("app", 2),
    BROWSER("browser", 2);

    companion object {
        fun of(id: String?): Lane = if (id == BROWSER.id) BROWSER else APP
    }
}

enum class TaskStatus { QUEUED, RUNNING, PAUSED, DONE, FAILED, CANCELLED }

/** One download in the central queue. */
data class Task(
    val id: String,
    val url: String,
    val mode: Mode,
    /** The download system this task lives in: the app lane or the browser lane. */
    val lane: Lane = Lane.APP,
    val formatId: String? = null,
    val title: String = "",
    val playlistIndex: Int = 0,
    val status: TaskStatus = TaskStatus.QUEUED,
    val progress: Float = 0f,
    val speed: String = "",
    val eta: Long = -1L,
    val error: String? = null,
    val fileUri: String? = null,
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val referer: String = "",
    val userAgent: String = "",
    val cookie: String = "",
    val cookieHost: String = "",
    /** Host-scoped authorization headers captured from the browser session, sealed at rest. */
    val authHeaders: String = "",
    val direct: Boolean = false,
    val fallbackUrl: String? = null,
    val audioContainer: String = "mp3",
    val quality: String = "",
    /** The source's own hash for this exact file ("sha256:<hex>" or "md5:<hex>"), empty when none was given. */
    val sourceHash: String = "",
    /** Empty when no check ran, "ok" when the file matched its source hash. */
    val checksum: String = "",
    /** Name of an existing downloaded file with the same name and size, empty when none. */
    val duplicateOf: String = "",
    /** Recent speed samples in bytes per second for the running row chart; not persisted. */
    val speedSamples: List<Long> = emptyList(),
    val createdAt: Long = 0L,
    val finishedAt: Long = 0L
)

/** What a link looks like before anything is downloaded. */
data class Preview(
    val url: String,
    val title: String,
    val channel: String,
    val durationSec: Long,
    val sizeBytes: Long,
    val thumbUrl: String?,
    val bestFormatId: String? = null,
    val formats: List<FormatOption> = emptyList(),
    val subtitleLangs: List<String> = emptyList()
)
