package com.suhub.app

import java.util.Locale

enum class LibraryKind { VIDEO, AUDIO }

enum class LibrarySort(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    LARGEST("Largest"),
    NAME("Name")
}

data class LibraryFile(val task: Task, val kind: LibraryKind)

/** Groups downloaded files into video and audio by extension and orders them. Pure JVM code. */
object Library {
    private val VIDEO_EXT = setOf("mp4", "m4v", "mkv", "webm", "mov", "3gp", "ts")
    private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "opus", "ogg", "wav", "flac")

    fun kindOf(name: String): LibraryKind? {
        val ext = name.substringAfterLast('.', "").trim().lowercase(Locale.US)
        return when (ext) {
            in VIDEO_EXT -> LibraryKind.VIDEO
            in AUDIO_EXT -> LibraryKind.AUDIO
            else -> null
        }
    }

    /** Finished downloads that point at a media file, in queue order. */
    fun files(tasks: List<Task>): List<LibraryFile> = tasks.mapNotNull { task ->
        if (task.status != TaskStatus.DONE || task.fileUri.isNullOrBlank()) return@mapNotNull null
        val name = task.fileName.ifBlank { task.title }
        val kind = kindOf(name) ?: kindOf(task.title) ?: return@mapNotNull null
        LibraryFile(task, kind)
    }

    fun group(files: List<LibraryFile>, query: String, sort: LibrarySort): Map<LibraryKind, List<LibraryFile>> {
        val needle = query.trim().lowercase(Locale.US)
        val filtered = if (needle.isEmpty()) files else files.filter { f ->
            f.task.fileName.lowercase(Locale.US).contains(needle) ||
                f.task.title.lowercase(Locale.US).contains(needle)
        }
        val sorted = sortFiles(filtered, sort)
        return linkedMapOf(
            LibraryKind.VIDEO to sorted.filter { it.kind == LibraryKind.VIDEO },
            LibraryKind.AUDIO to sorted.filter { it.kind == LibraryKind.AUDIO }
        ).filterValues { it.isNotEmpty() }
    }

    fun sortFiles(files: List<LibraryFile>, order: LibrarySort): List<LibraryFile> = when (order) {
        LibrarySort.NEWEST -> files.sortedWith(
            compareByDescending<LibraryFile> { stamp(it) }.thenBy { it.task.fileName.lowercase(Locale.US) }
        )
        LibrarySort.OLDEST -> files.sortedWith(
            compareBy<LibraryFile> { stamp(it) }.thenBy { it.task.fileName.lowercase(Locale.US) }
        )
        LibrarySort.LARGEST -> files.sortedWith(
            compareByDescending<LibraryFile> { it.task.sizeBytes }.thenBy { it.task.fileName.lowercase(Locale.US) }
        )
        LibrarySort.NAME -> files.sortedBy { it.task.fileName.lowercase(Locale.US) }
    }

    private fun stamp(file: LibraryFile): Long =
        if (file.task.finishedAt > 0L) file.task.finishedAt else file.task.createdAt
}
