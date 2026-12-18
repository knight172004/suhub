package com.suhub.app.browser

import com.suhub.app.Task
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The browser's in-app download bar: which task to show right after a page starts a download. */
data class DownloadBanner(
    val taskId: String,
    val title: String,
    val startedAt: Long
)

object DownloadFeed {
    private val _banner = MutableStateFlow<DownloadBanner?>(null)
    val banner: StateFlow<DownloadBanner?> = _banner

    fun started(task: Task) {
        _banner.value = DownloadBanner(
            taskId = task.id,
            title = task.fileName.ifBlank { task.title.ifBlank { task.url } },
            startedAt = System.currentTimeMillis()
        )
    }

    fun dismiss(taskId: String) {
        if (_banner.value?.taskId == taskId) _banner.value = null
    }

    fun clear() {
        _banner.value = null
    }
}
