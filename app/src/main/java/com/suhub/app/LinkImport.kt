package com.suhub.app

/** Export and import of plain-text link lists, pure JVM code. */
object LinkImport {
    /** One link per line; blank lines and lines starting with # are ignored, duplicates drop. */
    fun parse(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = LinkedHashSet<String>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val found = Urls.all(trimmed)
            if (found.isNotEmpty()) {
                found.forEach { out.add(it) }
            } else if (Urls.isUrl(trimmed)) {
                out.add(trimmed)
            }
        }
        return out.toList()
    }

    /** The active queue links, one per line. */
    fun export(state: QueueState): String =
        state.tasks
            .filter {
                it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING || it.status == TaskStatus.PAUSED
            }
            .map { it.url }
            .distinct()
            .joinToString("\n")
}
