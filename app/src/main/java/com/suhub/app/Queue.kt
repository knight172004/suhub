package com.suhub.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * One download lane's queue: its own state, its own persistence and its own row limit. The app
 * lane (yt-dlp for Home and pasted links) and the browser lane (the Suhub engine) each own one,
 * and neither reads or writes the other's rows.
 */
open class LaneQueue(val lane: Lane) {
    private val _state = MutableStateFlow(QueueState())
    val state: StateFlow<QueueState> = _state

    @Volatile
    private var appContext: Context? = null

    val parallel: Int get() = lane.parallel

    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        val loaded = QueueStore.load(app, lane)
        _state.value = loaded.requeueRunning().dedupeFailed()
        // An empty load after a crypto/DB failure must not overwrite the sealed rows with nothing.
        if (loaded.tasks.isNotEmpty() || loaded.paused) persist()
    }

    private fun persist() {
        appContext?.let { QueueStore.save(it, _state.value, lane) }
    }

    @Synchronized
    private fun set(block: (QueueState) -> QueueState) {
        _state.value = block(_state.value)
        persist()
    }

    fun add(task: Task) = set { state ->
        val existing = state.tasks.firstOrNull { Duplicates.key(it) == Duplicates.key(task) }
        if (existing == null && state.tasks.size >= MAX) state else state.add(task)
    }

    fun addAll(tasks: List<Task>) = if (tasks.isEmpty()) Unit else set { state ->
        state.addAll(tasks, MAX)
    }

    @Synchronized
    fun claimNext(): Task? {
        val (next, claimed) = _state.value.claimNext()
        if (claimed != null) {
            _state.value = next
            persist()
        }
        return claimed
    }

    /** Saving is skipped on progress ticks so the queue file is not rewritten 4 times a second. */
    fun update(id: String, save: Boolean = true, block: (Task) -> Task) {
        synchronized(this) {
            _state.value = _state.value.update(id, block)
            if (save) persist()
        }
    }

    fun cancel(id: String) = set { it.cancel(id) }
    fun pause(id: String) = set { it.pause(id) }
    fun resume(id: String) = set { it.resume(id) }
    fun retry(id: String) = set { it.retry(id) }
    fun remove(id: String) = set { it.remove(id) }
    fun clearFinished() = set { it.clearFinished() }
    fun moveUp(id: String) = set { it.moveUp(id) }
    fun moveDown(id: String) = set { it.moveDown(id) }
    fun setPaused(value: Boolean) = set { it.setPaused(value) }
    fun requeueRunning() = set { it.requeueRunning() }

    fun isPaused(): Boolean = _state.value.paused
    fun snapshot(): QueueState = _state.value
    fun hasActive(): Boolean = _state.value.hasActive()
    fun statusOf(id: String): TaskStatus? = _state.value.statusOf(id)

    /** The waiting, paused, running or finished task with the same link and format, if any. */
    fun findDuplicate(url: String, mode: Mode, formatId: String?, direct: Boolean): Task? {
        val wanted = Duplicates.key(url, mode, formatId, direct)
        return _state.value.tasks.firstOrNull { Duplicates.isBlocked(it.status) && Duplicates.key(it) == wanted }
    }

    companion object {
        const val MAX = 500
    }
}

/** The app download lane: yt-dlp, for a pasted link or Home. */
object Queue : LaneQueue(Lane.APP)

/** The browser download lane: the Suhub engine, for everything the browser finds. */
object BrowserQueue : LaneQueue(Lane.BROWSER)

/** Both lanes side by side; a screen that shows every download reads through here. */
object Queues {
    fun of(lane: Lane): LaneQueue = if (lane == Lane.BROWSER) BrowserQueue else Queue

    fun all(): List<LaneQueue> = listOf(Queue, BrowserQueue)

    fun initAll(context: Context) {
        Queue.init(context)
        BrowserQueue.init(context)
    }

    /** Every task of both lanes, the app lane first. */
    fun tasks(): List<Task> = Queue.snapshot().tasks + BrowserQueue.snapshot().tasks

    fun activeCount(): Int = all().sumOf { q ->
        q.snapshot().tasks.count { it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING }
    }
}
