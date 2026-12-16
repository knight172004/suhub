package com.suhub.app

import java.util.Locale

/** A file found in the download folder, used for duplicate detection and the file manager. */
data class FileEntry(
    val uri: String,
    val name: String,
    val sizeBytes: Long,
    val location: String = ""
)

data class DuplicateGroup(
    val name: String,
    val sizeBytes: Long,
    val entries: List<FileEntry>
)

/**
 * The duplicate rule: two files are duplicates when they have the same name (ignoring case)
 * and the same size. Pure JVM code so the rule can be unit tested.
 */
object FileDuplicates {
    fun signature(name: String, sizeBytes: Long): String =
        name.trim().lowercase(Locale.US) + "|" + sizeBytes

    fun matches(a: FileEntry, b: FileEntry): Boolean =
        a.uri != b.uri && matches(a.name, a.sizeBytes, b.name, b.sizeBytes)

    fun matches(aName: String, aSize: Long, bName: String, bSize: Long): Boolean =
        aSize == bSize && aName.trim().equals(bName.trim(), ignoreCase = true)

    /** The first existing file that matches [candidate] by name and size, or null. */
    fun findDuplicate(candidate: FileEntry, existing: List<FileEntry>): FileEntry? =
        existing.firstOrNull { matches(candidate, it) }

    /** Name of the existing file a finished download duplicates, or empty when it is unique. */
    fun duplicateName(name: String, sizeBytes: Long, uri: String, existing: List<FileEntry>): String {
        val candidate = FileEntry(uri, name, sizeBytes)
        return findDuplicate(candidate, existing)?.name.orEmpty()
    }

    /** Groups files with the same name and size into sets of two or more, sorted by name. */
    fun groups(entries: List<FileEntry>): List<DuplicateGroup> = entries
        .filter { it.uri.isNotEmpty() && it.name.isNotBlank() }
        .groupBy { signature(it.name, it.sizeBytes) }
        .filterValues { it.size > 1 }
        .map { (_, list) -> DuplicateGroup(list.first().name, list.first().sizeBytes, list) }
        .sortedWith(compareBy<DuplicateGroup> { it.name.lowercase(Locale.US) }.thenBy { it.sizeBytes })
}
