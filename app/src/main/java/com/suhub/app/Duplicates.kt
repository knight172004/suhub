package com.suhub.app

/** Finds a download that is already waiting, running or finished for the same link and format. */
object Duplicates {
    fun key(task: Task): String = key(task.url, task.mode, task.formatId, task.direct)

    fun key(url: String, mode: Mode, formatId: String?, direct: Boolean): String =
        listOf(url.trim(), mode.name, formatId.orEmpty(), if (direct) "direct" else "engine").joinToString("|")

    fun isBlocked(status: TaskStatus): Boolean =
        status == TaskStatus.QUEUED || status == TaskStatus.RUNNING ||
            status == TaskStatus.PAUSED || status == TaskStatus.DONE

    fun find(existing: List<Task>, candidate: Task): Task? {
        val wanted = key(candidate)
        return existing.firstOrNull { isBlocked(it.status) && key(it) == wanted }
    }

    /** Any row with the same link and format, failed and cancelled rows included. */
    fun findAny(existing: List<Task>, candidate: Task): Task? {
        val wanted = key(candidate)
        return existing.firstOrNull { key(it) == wanted }
    }

    /** Drops candidates whose link and format are already in [existing] or earlier in the same batch. */
    fun filterNew(existing: List<Task>, incoming: List<Task>): List<Task> {
        val kept = ArrayList<Task>()
        val seen = HashSet<String>()
        for (candidate in incoming) {
            val k = key(candidate)
            if (k in seen) continue
            if (find(existing, candidate) != null) continue
            seen.add(k)
            kept.add(candidate)
        }
        return kept
    }

    fun message(duplicate: Task): String = when (duplicate.status) {
        TaskStatus.DONE -> "Already downloaded"
        TaskStatus.RUNNING -> "Already downloading"
        TaskStatus.PAUSED -> "Already paused in downloads"
        else -> "Already in downloads"
    }
}
