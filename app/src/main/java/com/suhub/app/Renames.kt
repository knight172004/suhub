package com.suhub.app

import android.content.Context

/** Renames a saved download in place, in MediaStore, the chosen SAF folder, the private folder or on disk. */
object Renames {
    data class Result(val name: String, val uri: String)

    fun rename(context: Context, task: Task, raw: String): Result? {
        val uri = task.fileUri ?: return null
        val current = task.fileName.ifBlank { task.title }
        val ref = FileOps.FileRef(uri, current, task.sizeBytes, "")
        val renamed = FileOps.rename(context, ref, raw) ?: return null
        return Result(renamed.name, renamed.uri)
    }
}
