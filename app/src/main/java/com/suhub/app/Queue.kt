package com.suhub.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The app's one central queue. Every screen and the download service talk to this. */
object Queue {
    /** Two downloads run at once at most. */
    const val PARALLEL = 2
    const val MAX = 500

    private val _state = MutableStateFlow(QueueState())
    val state: StateFlow<QueueState> = _state

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        val loaded = QueueStore.load(app)
        _state.value = loaded.requeueRunning().dedupeFailed()
        // An empty load after a crypto/DB failure must not overwrite the sealed rows with nothing.
        if (loaded.tasks.isNotEmpty() || loaded.paused) persist()
    }

    private fun persist() {
        appContext?.let { QueueStore.save(it, _state.value) }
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

    /** The waiting, running or finished task with the same link and format, if any. */
    fun findDuplicate(url: String, mode: Mode, formatId: String?, direct: Boolean): Task? {
        val wanted = Duplicates.key(url, mode, formatId, direct)
        return _state.value.tasks.firstOrNull { Duplicates.isBlocked(it.status) && Duplicates.key(it) == wanted }
    }

    /** Any row with the same link and format, whatever its status; a failed row is reused on add. */
    fun findAnyRow(url: String, mode: Mode, formatId: String?, direct: Boolean): Task? {
        val wanted = Duplicates.key(url, mode, formatId, direct)
        return _state.value.tasks.firstOrNull { Duplicates.key(it) == wanted }
    }
}
