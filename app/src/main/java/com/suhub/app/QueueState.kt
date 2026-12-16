package com.suhub.app

/**
 * The queue's state machine, kept free of Android types so it can be unit tested on the JVM.
 * Every transition returns a new state; nothing mutates in place.
 */
data class QueueState(
    val tasks: List<Task> = emptyList(),
    val paused: Boolean = false
) {
    fun add(task: Task): QueueState = copy(tasks = tasks + task)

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
        if (task.status == TaskStatus.QUEUED || task.status == TaskStatus.RUNNING) {
            task.copy(status = TaskStatus.CANCELLED, speed = "", eta = -1L)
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
        tasks = tasks.filter { it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING }
    )

    fun hasActive(): Boolean =
        tasks.any { it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING }

    fun runningCount(): Int = tasks.count { it.status == TaskStatus.RUNNING }

    fun statusOf(id: String): TaskStatus? = tasks.firstOrNull { it.id == id }?.status
}
