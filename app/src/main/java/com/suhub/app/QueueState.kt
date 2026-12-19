package com.suhub.app

/**
 * The queue's state machine, kept free of Android types so it can be unit tested on the JVM.
 * Every transition returns a new state; nothing mutates in place.
 */
data class QueueState(
    val tasks: List<Task> = emptyList(),
    val paused: Boolean = false
) {
    /**
     * Adds a task, or reuses the row that already holds the same link and format. A waiting,
     * running or finished row wins and nothing is added; a failed or cancelled row is revived in
     * place as the same row so Retry and a second tap never leave two identical rows behind.
     */
    fun add(task: Task): QueueState {
        val key = Duplicates.key(task)
        val existing = tasks.firstOrNull { Duplicates.key(it) == key }
        if (existing == null) return copy(tasks = tasks + task)
        if (existing.status != TaskStatus.FAILED && existing.status != TaskStatus.CANCELLED) return this
        val revived = mergeRevived(existing, task)
        return copy(tasks = tasks.map { if (it.id == existing.id) revived else it })
    }

    /** Adds a batch in order under the same room and one-row-per-link rules. */
    fun addAll(incoming: List<Task>, max: Int): QueueState {
        var state = this
        for (task in incoming) {
            val existing = state.tasks.firstOrNull { Duplicates.key(it) == Duplicates.key(task) }
            val revivable = existing != null &&
                (existing.status == TaskStatus.FAILED || existing.status == TaskStatus.CANCELLED)
            if (existing == null && state.tasks.size >= max) continue
            if (existing != null && !revivable) continue
            state = state.add(task)
        }
        return state
    }

    private fun mergeRevived(existing: Task, fresh: Task): Task = existing.copy(
        url = fresh.url,
        mode = fresh.mode,
        formatId = fresh.formatId,
        title = fresh.title.ifBlank { existing.title },
        fileName = fresh.fileName.ifBlank { existing.fileName },
        sizeBytes = if (fresh.sizeBytes > 0L) fresh.sizeBytes else existing.sizeBytes,
        referer = fresh.referer.ifBlank { existing.referer },
        userAgent = fresh.userAgent.ifBlank { existing.userAgent },
        cookie = fresh.cookie.ifBlank { existing.cookie },
        cookieHost = fresh.cookieHost.ifBlank { existing.cookieHost },
        authHeaders = fresh.authHeaders.ifBlank { existing.authHeaders },
        direct = fresh.direct,
        fallbackUrl = fresh.fallbackUrl ?: existing.fallbackUrl,
        audioContainer = fresh.audioContainer,
        quality = fresh.quality.ifBlank { existing.quality },
        status = TaskStatus.QUEUED,
        progress = 0f,
        speed = "",
        eta = -1L,
        error = null,
        speedSamples = emptyList(),
        createdAt = if (fresh.createdAt > 0L) fresh.createdAt else existing.createdAt
    )

    /** Keeps the newest row for each link and format among failed and cancelled rows only. */
    fun dedupeFailed(): QueueState {
        val keep = HashMap<String, Int>()
        tasks.forEachIndexed { index, task ->
            if (task.status == TaskStatus.FAILED || task.status == TaskStatus.CANCELLED) {
                keep[Duplicates.key(task)] = index
            }
        }
        val out = tasks.filterIndexed { index, task ->
            if (task.status == TaskStatus.FAILED || task.status == TaskStatus.CANCELLED) {
                keep[Duplicates.key(task)] == index
            } else {
                true
            }
        }
        return if (out.size == tasks.size) this else copy(tasks = out)
    }

    /** Takes the first waiting task and marks it running, or returns null when nothing can start. */
    fun claimNext(): Pair<QueueState, Task?> {
        if (paused) return this to null
        val next = tasks.firstOrNull { it.status == TaskStatus.QUEUED } ?: return this to null
        val claimed = next.copy(
            status = TaskStatus.RUNNING,
            progress = 0f,
            speed = "",
            eta = -1L,
            error = null
        )
        val updated = copy(tasks = tasks.map { if (it.id == next.id) claimed else it })
        return updated to claimed
    }

    fun update(id: String, block: (Task) -> Task): QueueState =
        copy(tasks = tasks.map { if (it.id == id) block(it) else it })

    fun cancel(id: String): QueueState = update(id) { task ->
        if (task.status == TaskStatus.QUEUED || task.status == TaskStatus.RUNNING || task.status == TaskStatus.PAUSED) {
            task.copy(status = TaskStatus.CANCELLED, speed = "", eta = -1L)
        } else {
            task
        }
    }

    /** Pauses one waiting or running task; a paused task keeps its progress for a resume. */
    fun pause(id: String): QueueState = update(id) { task ->
        if (task.status == TaskStatus.QUEUED || task.status == TaskStatus.RUNNING) {
            task.copy(status = TaskStatus.PAUSED, speed = "", eta = -1L)
        } else {
            task
        }
    }

    /** Resumes one paused task; it rejoins the waiting lane with its progress kept. */
    fun resume(id: String): QueueState = update(id) { task ->
        if (task.status == TaskStatus.PAUSED) {
            task.copy(status = TaskStatus.QUEUED, speed = "", eta = -1L, error = null)
        } else {
            task
        }
    }

    fun retry(id: String): QueueState = update(id) { task ->
        if (task.status == TaskStatus.FAILED || task.status == TaskStatus.CANCELLED) {
            task.copy(status = TaskStatus.QUEUED, progress = 0f, speed = "", eta = -1L, error = null)
        } else {
            task
        }
    }

    /** Tasks left running when the process died go back to waiting. */
    fun requeueRunning(): QueueState = copy(tasks = tasks.map { task ->
        if (task.status == TaskStatus.RUNNING) {
            task.copy(status = TaskStatus.QUEUED, progress = 0f, speed = "", eta = -1L)
        } else {
            task
        }
    })

    fun setPaused(value: Boolean): QueueState = copy(paused = value)

    fun remove(id: String): QueueState = copy(tasks = tasks.filterNot { it.id == id })

    fun clearFinished(): QueueState = copy(
        tasks = tasks.filter {
            it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING || it.status == TaskStatus.PAUSED
        }
    )

    fun hasActive(): Boolean =
        tasks.any {
            it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING || it.status == TaskStatus.PAUSED
        }

    fun runningCount(): Int = tasks.count { it.status == TaskStatus.RUNNING }

    fun statusOf(id: String): TaskStatus? = tasks.firstOrNull { it.id == id }?.status

    /** Moves a waiting task one step earlier among the waiting tasks. */
    fun moveUp(id: String): QueueState = moveQueued(id, -1)

    /** Moves a waiting task one step later among the waiting tasks. */
    fun moveDown(id: String): QueueState = moveQueued(id, 1)

    private fun moveQueued(id: String, step: Int): QueueState {
        val queued = tasks.indices.filter { tasks[it].status == TaskStatus.QUEUED }
        val pos = queued.indexOfFirst { tasks[it].id == id }
        if (pos < 0) return this
        val otherPos = pos + step
        if (otherPos !in queued.indices) return this
        val a = queued[pos]
        val b = queued[otherPos]
        val list = tasks.toMutableList()
        val held = list[a]
        list[a] = list[b]
        list[b] = held
        return copy(tasks = list)
    }
}
